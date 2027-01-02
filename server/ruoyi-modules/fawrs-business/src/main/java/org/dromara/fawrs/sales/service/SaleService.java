package org.dromara.fawrs.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.billing.domain.BillingFlow;
import org.dromara.fawrs.billing.service.BillingNotifyService;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.billing.service.BillingService;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.erp.service.ErpGateway;
import org.dromara.fawrs.integration.erp.ErpClient;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.notify.event.SaleReportedEvent;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.service.QrcodeReportService;
import org.dromara.fawrs.qrcode.service.ClaimOwnerAssignment;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.domain.SaleOrderSalesperson;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderSalespersonMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 销售单据服务：报销售提交（即扫即报、同码合并、明细快照、幂等）、查询
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SaleService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter ORDER_NO_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final SaleOrderSalespersonMapper saleOrderSalespersonMapper;
    private final UserScopeService userScopeService;
    private final SalespersonMapper salespersonMapper;
    private final StoreMapper storeMapper;
    private final MerchantMapper merchantMapper;
    private final WarehouseAccessService warehouseAccess;
    private final ProductService productService;
    private final ErpGateway erpGateway;
    private final BillingService billingService;
    private final BillingParamService billingParamService;
    private final BillingNotifyService billingNotifyService;
    private final ErpPushService erpPushService;
    private final QrcodeReportService qrcodeReportService;
    private final SaleReportContextResolver reportContextResolver;
    private final SaleOrderQrcodeMapper orderQrcodeMapper;
    private final QrcodeCodeCycleMapper codeCycleMapper;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 报销售提交（幂等：同 requestId 返回原单）
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submit(StoreLoginUser user, SaleSubmitBody body) {
        return submit(user, body, SaleSubmitOptions.normal());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submit(StoreLoginUser user, SaleSubmitBody body, SaleSubmitOptions options) {
        // 1) 幂等：先查（重复提交/网络重试直接返回原单）
        SaleOrder exist = saleOrderMapper.selectOne(new LambdaQueryWrapper<SaleOrder>()
            .eq(SaleOrder::getTenantId, user.getTenantId())
            .eq(SaleOrder::getRequestId, body.getRequestId()));
        if (exist != null) {
            return buildResult(exist, true);
        }

        // 1.5) 欠费拦截（默认只提醒不中断；开关打开且低于 -欠费额度 时暂停上报）
        billingParamService.assertSubmittable(user.getTenantId());

        SaleReportContext reportContext = reportContextResolver.resolve(
            user, body.getStoreId(), body.getClaimSalespersonId());
        if (options.attributionStoreId() != null) {
            Store attributionStore = storeMapper.selectById(options.attributionStoreId());
            if (attributionStore == null
                || !user.getTenantId().equals(attributionStore.getTenantId())) {
                throw new ServiceException("商城订单归属门店不存在", 404);
            }
            Salesperson attributionOwner = null;
            if (options.attributionSalespersonId() != null) {
                attributionOwner = salespersonMapper.selectById(options.attributionSalespersonId());
                if (attributionOwner == null
                    || !user.getTenantId().equals(attributionOwner.getTenantId())
                    || !attributionStore.getId().equals(attributionOwner.getStoreId())
                    || !"0".equals(attributionOwner.getStatus())) {
                    throw new ServiceException("商城订单归属店员不存在、已停用或不属于归属门店");
                }
            }
            reportContext = new SaleReportContext(attributionStore, attributionOwner, "MALL_ORDER");
        }

        // 2) 同 SKU/条码合并
        List<SaleSubmitBody.ItemInput> merged = SaleAssembler.mergeItems(body.getItems());

        // 3) 解析条码 → SKU + 商品（快照来源）
        List<SaleOrderItem> orderItems = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        int totalQty = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (SaleSubmitBody.ItemInput item : merged) {
            Map<String, Object> hit = item.getSkuId() != null
                ? productService.findBySkuId(item.getSkuId())
                : productService.findByBarcode(item.getBarcode());
            if (hit == null && item.getSkuId() == null) {
                // 未知条码兜底：① 已对接 ERP → 商品查询建档；② OCR 草稿字段建档（PRD 4.2）
                hit = tryCreateFromErpOrDraft(user.getTenantId(), item);
            }
            if (hit == null) {
                missing.add(item.getSkuId() != null ? "SKU:" + item.getSkuId() : item.getBarcode());
                continue;
            }
            Product product = (Product) hit.get("product");
            ProductSku sku = (ProductSku) hit.get("sku");
            BigDecimal unitPrice = product.getRetailPrice() == null ? BigDecimal.ZERO : product.getRetailPrice();
            unitPrice = unitPrice.setScale(2, RoundingMode.HALF_UP);
            BigDecimal amount = unitPrice.multiply(BigDecimal.valueOf(item.getQty())).setScale(2, RoundingMode.HALF_UP);

            SaleOrderItem orderItem = new SaleOrderItem();
            orderItem.setSkuId(sku.getId());
            orderItem.setBarcode((String) hit.get("barcode"));
            orderItem.setProductCode(product.getCode());
            orderItem.setProductName(product.getName());
            orderItem.setColorName(sku.getColorName());
            orderItem.setSizeName(sku.getSizeName());
            orderItem.setQty(item.getQty());
            orderItem.setReturnedQty(0);
            orderItem.setUnitPrice(unitPrice);
            orderItem.setAmount(amount);
            orderItems.add(orderItem);
            totalQty += item.getQty();
            totalAmount = totalAmount.add(amount);
        }
        if (!missing.isEmpty()) {
            throw new ServiceException("以下条码未建档：" + String.join("、", missing) + "，请用 OCR 报销售或联系批发商补录");
        }

        // 4) 营业员归属（店员身份强制含本人）
        List<Long> salespersonIds = body.getSalespersonIds();
        if (options.allowEmptySalespersons() && salespersonIds == null
            && reportContext.claimOwner() != null) {
            salespersonIds = List.of(reportContext.claimOwner().getId());
        }
        List<Salesperson> salespersons = resolveSalespersons(
            user, salespersonIds, reportContext.store().getId(), options.allowEmptySalespersons());

        // 5) 生成销售单
        SaleOrder order = new SaleOrder();
        order.setTenantId(user.getTenantId());
        order.setStoreId(reportContext.store().getId());
        order.setMerchantId(reportContext.store().getMerchantId());
        order.setWarehouseId(options.warehouseId());
        order.setMallOrderId(options.mallOrderId());
        order.setOrderNo(nextOrderNo());
        order.setRequestId(body.getRequestId());
        order.setExternalOrderNo(options.externalOrderNo());
        order.setExternalMchId(options.externalMchId());
        order.setExternalPayloadHash(options.externalPayloadHash());
        order.setImportBatchId(options.importBatchId());
        order.setStatus("submitted");
        order.setSource(StringUtils.isBlank(body.getSource()) ? "scan" : body.getSource());
        order.setBusinessChannel(StringUtils.isBlank(options.businessChannel())
            ? SaleSubmitOptions.CHANNEL_STORE : options.businessChannel());
        order.setReportChannel(options.externalOrderNo() == null ? null : "MANUAL");
        order.setReportOperatorType(user.getIdentity());
        order.setReportOperatorId(StoreIdentities.STAFF.equals(user.getIdentity())
            ? user.getSalespersonId() : user.getUserId());
        order.setReportOperatorName(user.getDisplayName());
        order.setTotalQty(totalQty);
        order.setTotalAmount(totalAmount.setScale(2, RoundingMode.HALF_UP));
        order.setBizDate(options.externalSaleTime() == null
            ? LocalDate.now() : options.externalSaleTime().toLocalDate());
        order.setExternalSaleTime(options.externalSaleTime());
        order.setErpSyncStatus("none");
        order.setCreateTime(LocalDateTime.now());
        saleOrderMapper.insert(order);

        for (SaleOrderItem item : orderItems) {
            item.setOrderId(order.getId());
            item.setTenantId(user.getTenantId());
            saleOrderItemMapper.insert(item);
        }
        for (Salesperson staff : salespersons) {
            SaleOrderSalesperson sos = new SaleOrderSalesperson();
            sos.setOrderId(order.getId());
            sos.setTenantId(user.getTenantId());
            sos.setSalespersonId(staff.getId());
            sos.setSalespersonName(staff.getName());
            saleOrderSalespersonMapper.insert(sos);
        }

        // 5.5) 活码关联：整单唯一码翻「已上报」（同事务；码非法/并发即整单回滚）
        ClaimOwnerAssignment ownerAssignment = new ClaimOwnerAssignment(
            reportContext.claimOwner() == null ? null : reportContext.claimOwner().getId(),
            reportContext.ownerSource(),
            reportContext.claimOwner() == null ? null : user.getUserId(),
            reportContext.claimOwner() == null ? null : LocalDateTime.now());
        qrcodeReportService.bindAndFlip(user, order, orderItems, merged, ownerAssignment);

        if (eventPublisher != null && reportContext.claimOwner() != null) {
            eventPublisher.publishEvent(new SaleReportedEvent(user.getTenantId(), order.getId(),
                order.getOrderNo(), reportContext.claimOwner().getId(),
                reportContext.claimOwner().getName(), totalQty));
        }

        // 6) 按件扣费（幂等：sale:{orderId}；同事务，扣费失败整单回滚）+ 余额不足提醒
        if (billingParamService.isItemBilling(user.getTenantId())) {
            billingService.charge(user.getTenantId(), "sale:" + order.getId(), BillingFlow.BIZ_SALE,
                order.getOrderNo(), -totalQty, null, "销售扣费");
            billingNotifyService.notifyLowBalanceAfterCommit(user.getTenantId());
        }

        // ERP 异步推送销售单（事务提交后执行，不阻塞门店业务）
        if (!SaleSubmitOptions.CHANNEL_WAREHOUSE.equals(order.getBusinessChannel())) {
            erpPushService.pushSaleOrderAfterCommit(order.getId());
        }
        return buildResult(order, false);
    }

    /**
     * 未知条码兜底建档：① 已对接 ERP → 商品查询拉取建档（含图片）；② OCR 草稿字段建档
     * 建档失败/无草稿返回 null（汇总进 missing 报"条码未建档"）
     */
    private Map<String, Object> tryCreateFromErpOrDraft(String tenantId, SaleSubmitBody.ItemInput item) {
        ErpClient erpClient = erpGateway.clientFor(tenantId);
        if (erpClient != null) {
            try {
                ErpClient.ErpProduct erpProduct = erpClient.fetchProductByBarcode(item.getBarcode());
                if (erpProduct != null) {
                    log.info("[OCR-建档] ERP 命中 barcode={} code={}", item.getBarcode(), erpProduct.productCode());
                    return productService.createMinimal(tenantId, erpProduct.barcode(), erpProduct.productCode(),
                        erpProduct.productName(), erpProduct.colorName(), erpProduct.sizeName(),
                        erpProduct.retailPrice(), "erp");
                }
            } catch (Exception e) {
                log.warn("[OCR-建档] ERP 商品查询失败 barcode={} err={}", item.getBarcode(), e.getMessage());
            }
        }
        if (item.hasDraft()) {
            BigDecimal price;
            try {
                price = new BigDecimal(item.getRetailPrice().trim());
            } catch (NumberFormatException e) {
                throw new ServiceException("OCR 草稿吊牌价格式不正确：" + item.getRetailPrice());
            }
            log.info("[OCR-建档] 草稿字段建档 barcode={} name={}", item.getBarcode(), item.getProductName());
            return productService.createMinimal(tenantId, item.getBarcode().trim(), item.getProductCode(),
                item.getProductName(), item.getColorName(), item.getSizeName(), price, "ocr");
        }
        return null;
    }

    private List<Salesperson> resolveSalespersons(StoreLoginUser user, List<Long> ids, Long storeId,
                                                   boolean allowEmpty) {
        List<Salesperson> actives = salespersonMapper.selectList(new LambdaQueryWrapper<Salesperson>()
            .eq(Salesperson::getStoreId, storeId)
            .eq(Salesperson::getStatus, "0"));
        Map<Long, Salesperson> activeMap = actives.stream()
            .collect(Collectors.toMap(Salesperson::getId, Function.identity()));

        Map<Long, Salesperson> chosen = new LinkedHashMap<>();
        if (StoreIdentities.STAFF.equals(user.getIdentity())) {
            Salesperson me = activeMap.get(user.getSalespersonId());
            if (me == null) {
                throw new ServiceException("当前店员已停用，无法报销售");
            }
            chosen.put(me.getId(), me);
        }
        if (ids != null) {
            for (Long id : ids) {
                Salesperson staff = activeMap.get(id);
                if (staff == null) {
                    throw new ServiceException("店员不存在或已停用：id=" + id);
                }
                chosen.putIfAbsent(staff.getId(), staff);
            }
        }
        if (chosen.isEmpty()) {
            if (allowEmpty) {
                return new ArrayList<>(chosen.values());
            }
            Salesperson defaultStaff = actives.stream().filter(s -> "1".equals(s.getIsDefault())).findFirst()
                .orElse(actives.isEmpty() ? null : actives.get(0));
            if (defaultStaff == null) {
                throw new ServiceException("本店暂无可用店员，请先在「营业员管理」中添加");
            }
            chosen.put(defaultStaff.getId(), defaultStaff);
        }
        return new ArrayList<>(chosen.values());
    }

    private String nextOrderNo() {
        return "SO" + LocalDateTime.now().format(ORDER_NO_TIME) + String.format("%04d", RANDOM.nextInt(10000));
    }

    private Map<String, Object> buildResult(SaleOrder order, boolean duplicated) {
        Map<String, Object> result = new HashMap<>();
        result.put("orderId", order.getId());
        result.put("orderNo", order.getOrderNo());
        result.put("totalQty", order.getTotalQty());
        result.put("totalAmount", order.getTotalAmount());
        result.put("status", order.getStatus());
        result.put("source", order.getSource());
        result.put("duplicated", duplicated);
        return result;
    }

    /**
     * 门店端分页（store/staff 看本店，merchant 看名下）
     */
    public TableDataInfo<SaleOrder> pageForStoreEnd(StoreLoginUser user, LocalDate startDate, LocalDate endDate,
                                                    String status, PageQuery pageQuery) {
        if (StoreIdentities.EMPLOYEE.equals(user.getIdentity())) {
            throw new ServiceException("企业员工请使用仓库发货记录", 403);
        }
        LambdaQueryWrapper<SaleOrder> wrapper = new LambdaQueryWrapper<SaleOrder>()
            .eq(StoreIdentities.MERCHANT.equals(user.getIdentity()), SaleOrder::getMerchantId, user.getMerchantId())
            .eq(!StoreIdentities.MERCHANT.equals(user.getIdentity()), SaleOrder::getStoreId, user.getStoreId())
            .ge(startDate != null, SaleOrder::getBizDate, startDate)
            .le(endDate != null, SaleOrder::getBizDate, endDate)
            .eq(StringUtils.isNotBlank(status), SaleOrder::getStatus, status)
            .orderByDesc(SaleOrder::getId);
            Page<SaleOrder> page = saleOrderMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    /**
     * 后台分页
     */
    public TableDataInfo<SaleOrder> pageForAdmin(Long storeId, Long merchantId, LocalDate startDate, LocalDate endDate,
                                                 String status, String keyword, PageQuery pageQuery) {
        return pageForAdmin(storeId, merchantId, startDate, endDate, status, keyword, null, pageQuery);
    }

    public TableDataInfo<SaleOrder> pageForAdmin(Long storeId, Long merchantId, LocalDate startDate,
                                                 LocalDate endDate, String status, String keyword,
                                                 String businessChannel, PageQuery pageQuery) {
        UserScope scope = userScopeService.current();
        LambdaQueryWrapper<SaleOrder> wrapper = new LambdaQueryWrapper<SaleOrder>()
            .eq(storeId != null, SaleOrder::getStoreId, storeId)
            .eq(merchantId != null, SaleOrder::getMerchantId, merchantId)
            .eq(StringUtils.isNotBlank(businessChannel), SaleOrder::getBusinessChannel, businessChannel)
            .ge(startDate != null, SaleOrder::getBizDate, startDate)
            .le(endDate != null, SaleOrder::getBizDate, endDate)
            .eq(StringUtils.isNotBlank(status), SaleOrder::getStatus, status)
            .and(StringUtils.isNotBlank(keyword), query -> query
                .like(SaleOrder::getOrderNo, keyword)
                .or()
                .like(SaleOrder::getExternalOrderNo, keyword))
            .orderByDesc(SaleOrder::getId);
        userScopeService.applyStoreQuery(wrapper, SaleOrder::getMerchantId, SaleOrder::getStoreId, scope);
        Page<SaleOrder> page = saleOrderMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    /**
     * 单据详情（含明细与营业员；门店端强制本店/名下范围）
     */
    public Map<String, Object> detail(Long orderId, StoreLoginUser user) {
        SaleOrder order = saleOrderMapper.selectById(orderId);
        if (order == null) {
            throw new ServiceException("单据不存在", 404);
        }
        if (user != null) {
            boolean merchantOk = StoreIdentities.MERCHANT.equals(user.getIdentity())
                && java.util.Objects.equals(order.getMerchantId(), user.getMerchantId());
            boolean storeOk = !StoreIdentities.MERCHANT.equals(user.getIdentity())
                && !StoreIdentities.EMPLOYEE.equals(user.getIdentity())
                && java.util.Objects.equals(order.getStoreId(), user.getStoreId());
            boolean employeeOk = StoreIdentities.EMPLOYEE.equals(user.getIdentity())
                && warehouseAccess.canViewOrder(user, order);
            if (!merchantOk && !storeOk && !employeeOk) {
                throw new ServiceException("无权查看该单据", 403);
            }
        } else {
            userScopeService.checkStoreVisible(userScopeService.current(), order.getMerchantId(), order.getStoreId());
        }
        List<SaleOrderItem> items = saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
            .eq(SaleOrderItem::getOrderId, orderId).orderByAsc(SaleOrderItem::getId));
        List<SaleOrderSalesperson> salespersons = saleOrderSalespersonMapper.selectList(
            new LambdaQueryWrapper<SaleOrderSalesperson>().eq(SaleOrderSalesperson::getOrderId, orderId));
        Store store = storeMapper.selectById(order.getStoreId());
        Merchant merchant = order.getMerchantId() == null ? null
            : merchantMapper.selectById(order.getMerchantId());
        List<SaleOrderQrcode> qrcodeLinks = orderQrcodeMapper.selectList(new LambdaQueryWrapper<SaleOrderQrcode>()
            .eq(SaleOrderQrcode::getOrderId, orderId)
            .orderByAsc(SaleOrderQrcode::getId));
        List<QrcodeCodeCycle> cycles = codeCycleMapper.selectList(new LambdaQueryWrapper<QrcodeCodeCycle>()
            .eq(QrcodeCodeCycle::getOrderId, orderId));
        Map<Long, QrcodeCodeCycle> cycleByLink = cycles.stream()
            .collect(Collectors.toMap(QrcodeCodeCycle::getOrderQrcodeId, cycle -> cycle, (left, right) -> left));
        List<Map<String, Object>> qrcodes = new ArrayList<>();
        for (SaleOrderQrcode link : qrcodeLinks) {
            QrcodeCodeCycle cycle = cycleByLink.get(link.getId());
            Map<String, Object> code = new HashMap<>();
            code.put("linkId", link.getId());
            code.put("orderItemId", link.getItemId());
            code.put("codeId", link.getCodeId());
            code.put("uniqueValue", link.getUniqueValue());
            code.put("cycleId", cycle == null ? null : cycle.getId());
            code.put("cycleNo", cycle == null ? null : cycle.getCycleNo());
            code.put("cycleStatus", cycle == null ? null : cycle.getStatus());
            code.put("rewardOutcome", cycle == null ? null : cycle.getRewardOutcome());
            code.put("returned", cycle != null && QrcodeCodeCycle.STATUS_RETURNED.equals(cycle.getStatus()));
            qrcodes.add(code);
        }
        Map<String, Object> result = new HashMap<>();
        result.put("order", order);
        result.put("items", items);
        result.put("salespersons", salespersons);
        result.put("storeName", store == null ? "" : store.getName());
        result.put("merchantName", order.getMerchantId() == null ? "企业直营"
            : merchant == null ? null : merchant.getName());
        result.put("warehouseName", SaleSubmitOptions.CHANNEL_WAREHOUSE.equals(order.getBusinessChannel())
            && store != null ? store.getName() : null);
        result.put("operatorName", order.getReportOperatorName());
        result.put("qrcodes", qrcodes);
        return result;
    }
}

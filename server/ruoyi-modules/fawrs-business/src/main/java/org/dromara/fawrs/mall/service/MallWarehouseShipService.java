package org.dromara.fawrs.mall.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.mall.domain.MallOrder;
import org.dromara.fawrs.mall.domain.MallOrderItem;
import org.dromara.fawrs.mall.domain.WarehouseOrderException;
import org.dromara.fawrs.mall.domain.WarehouseShipment;
import org.dromara.fawrs.mall.domain.WarehouseShipmentCode;
import org.dromara.fawrs.mall.domain.WarehouseShipmentItem;
import org.dromara.fawrs.mall.dto.MallShipBody;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.mall.mapper.WarehouseOrderExceptionMapper;
import org.dromara.fawrs.mall.mapper.WarehouseShipmentCodeMapper;
import org.dromara.fawrs.mall.mapper.WarehouseShipmentItemMapper;
import org.dromara.fawrs.mall.mapper.WarehouseShipmentMapper;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeScanService;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.notify.event.WarehouseShipExceptionEvent;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.sales.service.SaleService;
import org.dromara.fawrs.sales.service.SaleSubmitOptions;
import org.dromara.fawrs.sales.service.WarehouseCodeInputParser;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MallWarehouseShipService {

    private static final String OVERRIDE_PERMISSION = "fawrs:warehouse:shipOverride";
    private static final DateTimeFormatter SHIPMENT_NO_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final MallOrderMapper orderMapper;
    private final MallOrderItemMapper orderItemMapper;
    private final WarehouseShipmentMapper shipmentMapper;
    private final WarehouseShipmentItemMapper shipmentItemMapper;
    private final WarehouseShipmentCodeMapper shipmentCodeMapper;
    private final WarehouseOrderExceptionMapper exceptionMapper;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeCodeCycleMapper cycleMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final SaleOrderQrcodeMapper orderQrcodeMapper;
    private final ProductService productService;
    private final WarehouseCodeInputParser parser;
    private final QrcodeSignService signService;
    private final WarehouseAccessService warehouseAccess;
    private final MallShipmentPlanner planner;
    private final SaleService saleService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> ship(StoreLoginUser user, Long orderId, MallShipBody body) {
        warehouseAccess.requireWarehouse(user, body.getWarehouseId());
        String requestId = StringUtils.trim(body.getRequestId());
        WarehouseShipment existing = shipmentMapper.selectOne(new LambdaQueryWrapper<WarehouseShipment>()
            .eq(WarehouseShipment::getTenantId, user.getTenantId())
            .eq(WarehouseShipment::getRequestId, requestId)
            .last("limit 1"));
        if (existing != null) {
            if (!orderId.equals(existing.getMallOrderId())) {
                throw new ServiceException("请求编号已用于其他履约单", 409);
            }
            return result(existing, true);
        }

        MallOrder order = orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>()
            .eq(MallOrder::getId, orderId)
            .eq(MallOrder::getTenantId, user.getTenantId())
            .last("for update"));
        if (order == null) {
            throw new ServiceException("商城履约单不存在", 404);
        }
        if (MallOrder.STATUS_CANCELLED.equals(order.getStatus())
            || MallOrder.STATUS_CLOSED.equals(order.getStatus())) {
            throw new ServiceException("已取消或关闭的履约单不能发货");
        }
        List<MallOrderItem> orderItems = orderItemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
            .eq(MallOrderItem::getOrderId, orderId)
            .orderByAsc(MallOrderItem::getId));
        if (orderItems.isEmpty()) {
            throw new ServiceException("履约单没有可发货商品");
        }

        List<ResolvedCode> resolvedCodes = resolveCodes(user, body.getContents());
        List<MallShipmentPlanner.OrderItem> planOrderItems = orderItems.stream()
            .map(item -> new MallShipmentPlanner.OrderItem(item.getId(), item.getSkuId(),
                item.getOrderedQty(), item.getShippedQty()))
            .toList();
        Map<Long, Integer> scannedQtyBySku = resolvedCodes.stream()
            .collect(Collectors.groupingBy(code -> code.skuId(), LinkedHashMap::new,
                Collectors.summingInt(code -> 1)));
        List<MallShipmentPlanner.ScanSku> scans = scannedQtyBySku.entrySet().stream()
            .map(entry -> new MallShipmentPlanner.ScanSku(entry.getKey(), entry.getValue()))
            .toList();
        boolean override = Boolean.TRUE.equals(body.getOverride());
        String reason = StringUtils.trimToNull(body.getOverrideReason());
        MallShipmentPlanner.Plan plan = planner.plan(planOrderItems, scans, override, reason);
        if (!plan.exceptions().isEmpty()) {
            StpUtil.checkPermission(OVERRIDE_PERMISSION);
        }

        Map<Long, List<ResolvedCode>> codesBySku = resolvedCodes.stream()
            .collect(Collectors.groupingBy(ResolvedCode::skuId, LinkedHashMap::new, Collectors.toList()));
        List<SaleSubmitBody.ItemInput> submitItems = new ArrayList<>();
        for (Map.Entry<Long, List<ResolvedCode>> entry : codesBySku.entrySet()) {
            List<ResolvedCode> codes = entry.getValue();
            ResolvedCode first = codes.get(0);
            SaleSubmitBody.ItemInput item = new SaleSubmitBody.ItemInput();
            item.setSkuId(entry.getKey());
            item.setBarcode(first.barcode());
            item.setQty(codes.size());
            item.setTraceCodes(codes.stream().map(code -> code.code().getUniqueValue()).toList());
            submitItems.add(item);
        }

        SaleSubmitBody submit = new SaleSubmitBody();
        submit.setRequestId(requestId);
        submit.setStoreId(body.getWarehouseId());
        submit.setSource("scan");
        submit.setItems(submitItems);
        submit.setSalespersonIds(null);
        submit.setClaimSalespersonId(null);
        SaleSubmitOptions options = SaleSubmitOptions.mallShipment(order.getId(), body.getWarehouseId(),
            order.getStoreId(), order.getSalespersonId());
        Map<String, Object> submitResult = saleService.submit(user, submit, options);
        if (Boolean.TRUE.equals(submitResult.get("duplicated"))) {
            throw new ServiceException("请求编号已生成其他销售单，请刷新后重试", 409);
        }
        Long saleOrderId = ((Number) submitResult.get("orderId")).longValue();
        SaleOrder saleOrder = saleOrderMapper.selectById(saleOrderId);
        if (saleOrder == null || !orderId.equals(saleOrder.getMallOrderId())) {
            throw new ServiceException("销售单与商城履约单关联失败，事务已回滚");
        }

        LocalDateTime now = LocalDateTime.now();
        WarehouseShipment shipment = new WarehouseShipment();
        shipment.setTenantId(user.getTenantId());
        shipment.setShipmentNo(nextShipmentNo());
        shipment.setWarehouseId(body.getWarehouseId());
        shipment.setMallOrderId(order.getId());
        shipment.setSaleOrderId(saleOrderId);
        shipment.setShipType(WarehouseShipment.TYPE_MALL_ORDER);
        shipment.setRequestId(requestId);
        shipment.setOperatorType(user.getIdentity());
        shipment.setOperatorId(user.getUserId());
        shipment.setOperatorName(user.getDisplayName());
        shipment.setStatus("CONFIRMED");
        shipment.setRemark(StringUtils.left(reason, 500));
        shipment.setCreateTime(now);
        shipment.setConfirmTime(now);
        shipmentMapper.insert(shipment);

        List<SaleOrderItem> saleItems = saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
            .eq(SaleOrderItem::getOrderId, saleOrderId));
        Map<Long, SaleOrderItem> saleItemBySku = saleItems.stream()
            .collect(Collectors.toMap(SaleOrderItem::getSkuId, Function.identity(), (left, right) -> left));
        List<SaleOrderQrcode> links = orderQrcodeMapper.selectList(new LambdaQueryWrapper<SaleOrderQrcode>()
            .eq(SaleOrderQrcode::getOrderId, saleOrderId));
        Map<Long, SaleOrderQrcode> linkByCode = links.stream()
            .collect(Collectors.toMap(SaleOrderQrcode::getCodeId, Function.identity(), (left, right) -> left));
        List<QrcodeCodeCycle> cycles = cycleMapper.selectList(new LambdaQueryWrapper<QrcodeCodeCycle>()
            .eq(QrcodeCodeCycle::getOrderId, saleOrderId));
        Map<Long, QrcodeCodeCycle> cycleByCode = cycles.stream()
            .collect(Collectors.toMap(QrcodeCodeCycle::getCodeId, Function.identity(), (left, right) -> left));
        Map<Long, MallOrderItem> orderItemBySku = orderItems.stream()
            .collect(Collectors.toMap(MallOrderItem::getSkuId, Function.identity(), (left, right) -> left));

        int exceptionCount = 0;
        for (Map.Entry<Long, List<ResolvedCode>> entry : codesBySku.entrySet()) {
            Long skuId = entry.getKey();
            List<ResolvedCode> codes = entry.getValue();
            MallOrderItem orderItem = orderItemBySku.get(skuId);
            int acceptedQty = acceptedQty(plan, orderItems, skuId);
            int exceptionQty = codes.size() - acceptedQty;
            ResolvedCode first = codes.get(0);

            WarehouseShipmentItem shipmentItem = new WarehouseShipmentItem();
            shipmentItem.setTenantId(user.getTenantId());
            shipmentItem.setShipmentId(shipment.getId());
            shipmentItem.setMallOrderItemId(orderItem == null ? null : orderItem.getId());
            shipmentItem.setSkuId(skuId);
            shipmentItem.setBarcode(first.barcode());
            shipmentItem.setProductCode(first.product().getCode());
            shipmentItem.setProductName(first.product().getName());
            shipmentItem.setColorName(first.sku().getColorName());
            shipmentItem.setSizeName(first.sku().getSizeName());
            shipmentItem.setQty(codes.size());
            shipmentItem.setExceptionQty(exceptionQty);
            shipmentItemMapper.insert(shipmentItem);

            for (int index = 0; index < codes.size(); index++) {
                ResolvedCode resolved = codes.get(index);
                boolean exception = index >= acceptedQty;
                SaleOrderItem saleItem = saleItemBySku.get(skuId);
                SaleOrderQrcode link = linkByCode.get(resolved.code().getId());
                QrcodeCodeCycle cycle = cycleByCode.get(resolved.code().getId());
                if (saleItem == null || link == null || cycle == null) {
                    throw new ServiceException("出库码销售周期回填失败：" + resolved.code().getUniqueValue());
                }

                WarehouseShipmentCode shipmentCode = new WarehouseShipmentCode();
                shipmentCode.setTenantId(user.getTenantId());
                shipmentCode.setShipmentId(shipment.getId());
                shipmentCode.setShipmentItemId(shipmentItem.getId());
                shipmentCode.setOrderId(saleOrderId);
                shipmentCode.setOrderItemId(saleItem.getId());
                shipmentCode.setCodeId(resolved.code().getId());
                shipmentCode.setCycleId(cycle.getId());
                shipmentCode.setUniqueValue(resolved.code().getUniqueValue());
                shipmentCode.setExceptionFlag(exception ? "1" : "0");
                shipmentCode.setCreateTime(now);
                shipmentCodeMapper.insert(shipmentCode);

                if (exception) {
                    WarehouseOrderException exceptionRow = new WarehouseOrderException();
                    exceptionRow.setTenantId(user.getTenantId());
                    exceptionRow.setOrderId(order.getId());
                    exceptionRow.setShipmentId(shipment.getId());
                    exceptionRow.setCodeId(resolved.code().getId());
                    exceptionRow.setExceptionType(orderItem == null ? "SKU_NOT_IN_ORDER" : "OVER_QTY");
                    exceptionRow.setExpectedSkuId(orderItem == null ? null : orderItem.getSkuId());
                    exceptionRow.setActualSkuId(skuId);
                    exceptionRow.setReason(reason);
                    exceptionRow.setOperatorId(user.getUserId());
                    exceptionRow.setOperatorName(user.getDisplayName());
                    exceptionRow.setCreateTime(now);
                    exceptionMapper.insert(exceptionRow);
                    exceptionCount++;
                }
            }
        }

        for (Map.Entry<Long, Integer> entry : plan.addShippedQtyByItem().entrySet()) {
            MallOrderItem item = orderItems.stream()
                .filter(candidate -> candidate.getId().equals(entry.getKey()))
                .findFirst().orElseThrow();
            item.setShippedQty(item.getShippedQty() + entry.getValue());
            item.setUpdateTime(now);
            orderItemMapper.updateById(item);
        }
        int orderedTotal = orderItems.stream().mapToInt(MallOrderItem::getOrderedQty).sum();
        int shippedTotal = orderItems.stream().mapToInt(MallOrderItem::getShippedQty).sum();
        order.setStatus(MallOrder.deriveStatus(orderedTotal, shippedTotal, false));
        order.setVersion(order.getVersion() == null ? 1 : order.getVersion() + 1);
        order.setUpdateTime(now);
        orderMapper.updateById(order);

        saleOrder.setWarehouseShipmentId(shipment.getId());
        saleOrderMapper.updateById(saleOrder);

        Map<String, Object> result = result(shipment, false);
        result.put("exceptionCount", exceptionCount);
        result.put("orderStatus", order.getStatus());
        if (eventPublisher != null && exceptionCount > 0) {
            eventPublisher.publishEvent(new WarehouseShipExceptionEvent(user.getTenantId(),
                shipment.getId(), shipment.getShipmentNo(), order.getId(),
                order.getExternalOrderNo(), user.getUserId(), user.getDisplayName(),
                exceptionCount));
        }
        return result;
    }

    private List<ResolvedCode> resolveCodes(StoreLoginUser user, List<String> contents) {
        List<ResolvedCode> result = new ArrayList<>();
        Set<String> submittedValues = new HashSet<>();
        Map<Long, Map<String, Object>> productHitBySku = new LinkedHashMap<>();
        for (String content : contents) {
            WarehouseCodeInputParser.Parsed parsed = parser.parse(content);
            if (!submittedValues.add(parsed.uniqueValue())) {
                throw new ServiceException("本批存在重复溯源码：" + parsed.uniqueValue());
            }
            QrcodeUniqueCode code = codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getTenantId, user.getTenantId())
                .eq(QrcodeUniqueCode::getUniqueValue, parsed.uniqueValue())
                .last("limit 1"));
            if (code == null || (parsed.sign() != null
                && !signService.verify(user.getTenantId(), parsed.uniqueValue(),
                    code.getActivityId(), parsed.sign()))) {
                throw new ServiceException(QrcodeScanService.MSG_INVALID);
            }
            if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
                throw new ServiceException(QrcodeScanService.MSG_CLAIMED);
            }
            if (QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
                throw new ServiceException("该码已上报过销售（单号" + code.getReportOrderNo() + "），请勿重复报单");
            }

            Map<String, Object> hit;
            if (code.getSkuId() != null) {
                hit = productHitBySku.computeIfAbsent(code.getSkuId(), productService::findBySkuId);
            } else {
                hit = productService.findByBarcode(code.getBarcode());
            }
            if (hit == null) {
                throw new ServiceException("溯源码关联商品未建档或已停用：" + code.getUniqueValue());
            }
            Product product = (Product) hit.get("product");
            ProductSku sku = (ProductSku) hit.get("sku");
            String barcode = (String) hit.get("barcode");
            result.add(new ResolvedCode(code, sku.getId(), barcode, product, sku));
        }
        return result;
    }

    private int acceptedQty(MallShipmentPlanner.Plan plan, List<MallOrderItem> orderItems, Long skuId) {
        Set<Long> itemIds = orderItems.stream()
            .filter(item -> item.getSkuId().equals(skuId))
            .map(MallOrderItem::getId)
            .collect(Collectors.toSet());
        return plan.addShippedQtyByItem().entrySet().stream()
            .filter(entry -> itemIds.contains(entry.getKey()))
            .mapToInt(Map.Entry::getValue)
            .sum();
    }

    private String nextShipmentNo() {
        return "WS" + LocalDateTime.now().format(SHIPMENT_NO_TIME)
            + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private Map<String, Object> result(WarehouseShipment shipment, boolean duplicated) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("shipmentId", shipment.getId());
        result.put("shipmentNo", shipment.getShipmentNo());
        result.put("saleOrderId", shipment.getSaleOrderId());
        result.put("mallOrderId", shipment.getMallOrderId());
        result.put("duplicated", duplicated);
        return result;
    }

    private record ResolvedCode(QrcodeUniqueCode code, Long skuId, String barcode,
                                Product product, ProductSku sku) {
    }
}

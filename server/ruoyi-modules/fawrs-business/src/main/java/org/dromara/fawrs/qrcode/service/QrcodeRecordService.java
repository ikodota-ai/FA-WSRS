package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.DesensitizedUtils;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.excel.utils.ExcelUtil;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.mapper.ProductMapper;
import org.dromara.fawrs.masterdata.mapper.ProductSkuMapper;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.domain.QrcodeBatchItem;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimOwnerLog;
import org.dromara.fawrs.qrcode.domain.QrcodeLocationRecord;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.dto.QrcodeClaimExportRow;
import org.dromara.fawrs.qrcode.dto.QrcodeClaimLogView;
import org.dromara.fawrs.qrcode.dto.QrcodeClaimQuery;
import org.dromara.fawrs.qrcode.dto.QrcodeCodeExportRow;
import org.dromara.fawrs.qrcode.dto.QrcodeCodeDetailView;
import org.dromara.fawrs.qrcode.dto.QrcodeCodeQuery;
import org.dromara.fawrs.qrcode.dto.QrcodeCodeView;
import org.dromara.fawrs.qrcode.dto.QrcodeCustomerIdentityView;
import org.dromara.fawrs.qrcode.dto.QrcodePaymentExportRow;
import org.dromara.fawrs.qrcode.dto.QrcodePaymentQuery;
import org.dromara.fawrs.qrcode.dto.QrcodePaymentView;
import org.dromara.fawrs.qrcode.dto.QrcodeScanExportRow;
import org.dromara.fawrs.qrcode.dto.QrcodeScanLogView;
import org.dromara.fawrs.qrcode.dto.QrcodeScanQuery;
import org.dromara.fawrs.qrcode.dto.QrcodeTimelineEvent;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchItemMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimOwnerLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeLocationRecordMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkCustomerMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class QrcodeRecordService {

    private static final DateTimeFormatter EXPORT_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<String> CODE_KINDS = Set.of("TRACE", "ITEM");
    private static final DateTimeFormatter FILE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Set<String> SCAN_SCENES = Set.of(
        QrcodeScanLog.SCENE_STORE_REPORT, QrcodeScanLog.SCENE_CLAIM);
    private static final Set<String> SCAN_RESULTS = Set.of(
        QrcodeScanLog.RESULT_NORMAL, QrcodeScanLog.RESULT_ABNORMAL);

    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeActivityMapper activityMapper;
    private final QrcodeBatchMapper batchMapper;
    private final QrcodeBatchItemMapper batchItemMapper;
    private final QrcodeScanLogMapper scanLogMapper;
    private final QrcodeClaimLogMapper claimLogMapper;
    private final QrcodePaymentOrderMapper paymentOrderMapper;
    private final QrcodeWeworkBindMapper bindMapper;
    private final QrcodeWeworkCustomerMapper customerMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final ProductService productService;
    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderQrcodeMapper orderQrcodeMapper;
    private final MerchantMapper merchantMapper;
    private final StoreMapper storeMapper;
    private final SalespersonMapper salespersonMapper;
    private final QrcodeClaimOwnerLogMapper claimOwnerLogMapper;
    private final QrcodeLocationRecordMapper locationRecordMapper;
    private final UserScopeService userScopeService;
    private final QrcodeCodeStatusResolver statusResolver;

    public TableDataInfo<QrcodeCodeView> codePage(QrcodeCodeQuery query, PageQuery pageQuery) {
        Page<QrcodeUniqueCode> page = codeMapper.selectPage(pageQuery.build(),
            buildCodeWrapper(query).orderByDesc(QrcodeUniqueCode::getId));
        List<QrcodeCodeView> rows = enrich(page.getRecords());
        return new TableDataInfo<>(rows, page.getTotal());
    }

    public TableDataInfo<QrcodeScanLogView> scanPage(QrcodeScanQuery query, PageQuery pageQuery) {
        validateScanQuery(query);
        Page<QrcodeScanLog> page = scanLogMapper.selectPage(pageQuery.build(),
            buildScanWrapper(query).orderByDesc(QrcodeScanLog::getId));
        return new TableDataInfo<>(enrichScans(page.getRecords()), page.getTotal());
    }

    public TableDataInfo<QrcodeClaimLogView> claimPage(QrcodeClaimQuery query, PageQuery pageQuery) {
        Page<QrcodeClaimLog> page = claimLogMapper.selectPage(pageQuery.build(),
            buildClaimWrapper(query).orderByDesc(QrcodeClaimLog::getId));
        return new TableDataInfo<>(enrichClaims(page.getRecords()), page.getTotal());
    }

    public TableDataInfo<QrcodePaymentView> paymentPage(QrcodePaymentQuery query, PageQuery pageQuery) {
        Page<QrcodePaymentOrder> page = paymentOrderMapper.selectPage(pageQuery.build(),
            buildPaymentWrapper(query).orderByDesc(QrcodePaymentOrder::getId));
        return new TableDataInfo<>(enrichPayments(page.getRecords()), page.getTotal());
    }

    public void exportCodes(QrcodeCodeQuery query, HttpServletResponse response) {
        List<QrcodeUniqueCode> codes = codeMapper.selectList(buildCodeWrapper(query)
            .orderByDesc(QrcodeUniqueCode::getId));
        List<QrcodeCodeExportRow> rows = enrich(codes).stream().map(this::toCodeExportRow).toList();
        String sheetName = "ITEM".equals(normalizeCodeKind(query)) ? "单件码明细" : "溯源码明细";
        ExcelUtil.exportExcel(rows, exportFileName(sheetName), QrcodeCodeExportRow.class, response);
    }

    public void exportScans(QrcodeScanQuery query, HttpServletResponse response) {
        validateScanQuery(query);
        List<QrcodeScanLog> logs = scanLogMapper.selectList(buildScanWrapper(query)
            .orderByDesc(QrcodeScanLog::getId));
        List<QrcodeScanExportRow> rows = enrichScans(logs).stream().map(this::toScanExportRow).toList();
        ExcelUtil.exportExcel(rows, exportFileName("扫码记录"), QrcodeScanExportRow.class, response);
    }

    public void exportClaims(QrcodeClaimQuery query, HttpServletResponse response) {
        List<QrcodeClaimLog> logs = claimLogMapper.selectList(buildClaimWrapper(query)
            .orderByDesc(QrcodeClaimLog::getId));
        List<QrcodeClaimExportRow> rows = enrichClaims(logs).stream().map(this::toClaimExportRow).toList();
        ExcelUtil.exportExcel(rows, exportFileName("领取发放记录"), QrcodeClaimExportRow.class, response);
    }

    public void exportPayments(QrcodePaymentQuery query, HttpServletResponse response) {
        List<QrcodePaymentOrder> orders = paymentOrderMapper.selectList(buildPaymentWrapper(query)
            .orderByDesc(QrcodePaymentOrder::getId));
        List<QrcodePaymentExportRow> rows = enrichPayments(orders).stream()
            .map(this::toPaymentExportRow).toList();
        ExcelUtil.exportExcel(rows, exportFileName("发放对账记录"), QrcodePaymentExportRow.class, response);
    }

    public QrcodePaymentView paymentDetail(Long orderId) {
        QrcodePaymentOrder order = requirePaymentVisible(orderId);
        return enrichPayments(List.of(order)).get(0);
    }

    public QrcodePaymentOrder requireSyncablePayment(Long orderId) {
        QrcodePaymentOrder order = requirePaymentVisible(orderId);
        if (QrcodePaymentOrder.STATUS_SUCCESS.equals(order.getStatus())
            || QrcodePaymentOrder.STATUS_FAILED.equals(order.getStatus())) {
            throw new ServiceException("终态发放单不需要同步", 400);
        }
        return order;
    }

    public QrcodeCodeDetailView codeDetail(Long codeId) {
        QrcodeUniqueCode code = requireCode(codeId);
        UserScope scope = userScopeService.current();
        if (!scope.all()) {
            Long visible = codeMapper.selectCount(buildCodeWrapper(new QrcodeCodeQuery())
                .eq(QrcodeUniqueCode::getId, codeId));
            if (visible == null || visible == 0) {
                throw new ServiceException("无权查看该溯源码", 403);
            }
        }

        SaleOrder order = latestOrdersByCode(List.of(code)).get(codeId);
        Merchant merchant = order == null || order.getMerchantId() == null
            ? null : merchantMapper.selectById(order.getMerchantId());
        Store store = order == null ? null : storeMapper.selectById(order.getStoreId());

        List<QrcodeScanLog> scanLogs = scanLogMapper.selectList(new LambdaQueryWrapper<QrcodeScanLog>()
            .eq(QrcodeScanLog::getCodeId, codeId).orderByAsc(QrcodeScanLog::getId));
        List<QrcodeWeworkBind> bindings = bindMapper.selectList(new LambdaQueryWrapper<QrcodeWeworkBind>()
            .eq(QrcodeWeworkBind::getCodeId, codeId).orderByAsc(QrcodeWeworkBind::getId));
        bindings.forEach(item -> item.setExternalUserid(maskExternal(item.getExternalUserid())));
        bindings.forEach(item -> {
            item.setExternalUseridHash(null);
            item.setOpenidEnc(null);
            item.setOpenidError(null);
        });
        List<QrcodeClaimLog> claimLogs = claimLogMapper.selectList(new LambdaQueryWrapper<QrcodeClaimLog>()
            .eq(QrcodeClaimLog::getCodeId, codeId).orderByAsc(QrcodeClaimLog::getId));
        claimLogs.forEach(item -> item.setExternalUserid(maskExternal(item.getExternalUserid())));
        List<QrcodeClaimOwnerLog> ownerLogs = claimOwnerLogMapper.selectList(
            new LambdaQueryWrapper<QrcodeClaimOwnerLog>()
                .eq(QrcodeClaimOwnerLog::getCodeId, codeId)
                .orderByDesc(QrcodeClaimOwnerLog::getId));
        enrichOwnerLogNames(ownerLogs);
        List<QrcodePaymentOrder> paymentOrders = paymentOrderMapper.selectList(
            new LambdaQueryWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getCodeId, codeId).orderByAsc(QrcodePaymentOrder::getId));
        List<QrcodeLocationRecord> locationRecords = locationRecordMapper.selectList(
            new LambdaQueryWrapper<QrcodeLocationRecord>()
                .eq(QrcodeLocationRecord::getCodeId, codeId)
                .orderByDesc(QrcodeLocationRecord::getId)
                .last("limit 50"));

        QrcodeCodeDetailView detail = new QrcodeCodeDetailView();
        detail.setCode(enrich(List.of(code)).get(0));
        detail.setProduct(productInfo(code));
        detail.setSaleOrder(order);
        detail.setMerchant(safeMerchant(merchant));
        detail.setStore(safeStore(store));
        detail.setScanLogs(scanLogs);
        detail.setBindings(bindings);
        detail.setClaimLogs(claimLogs);
        detail.setClaimOwnerLogs(ownerLogs);
        detail.setLocationRecords(locationRecords);
        detail.setPaymentOrders(enrichPayments(paymentOrders));
        detail.setTimeline(buildTimeline(code, scanLogs, bindings, claimLogs));
        return detail;
    }

    public QrcodeCustomerIdentityView customerIdentity(String type, Long recordId) {
        if (recordId == null) {
            throw new ServiceException("记录ID不能为空", 400);
        }
        String normalizedType = StringUtils.lowerCase(StringUtils.trimToEmpty(type));
        Long codeId;
        Long customerId = null;
        Long bindId = null;
        if ("claim".equals(normalizedType)) {
            QrcodeClaimLog claim = claimLogMapper.selectById(recordId);
            requireTenantRecord(claim == null ? null : claim.getTenantId(), "领取记录");
            codeId = claim.getCodeId();
            customerId = claim.getCustomerId();
            bindId = claim.getBindId();
        } else if ("payment".equals(normalizedType)) {
            QrcodePaymentOrder payment = paymentOrderMapper.selectById(recordId);
            requireTenantRecord(payment == null ? null : payment.getTenantId(), "发放单");
            codeId = payment.getCodeId();
            bindId = payment.getBindId();
        } else if ("bind".equals(normalizedType)) {
            QrcodeWeworkBind bind = bindMapper.selectById(recordId);
            requireTenantRecord(bind == null ? null : bind.getTenantId(), "企微绑定记录");
            codeId = bind.getCodeId();
            customerId = bind.getCustomerId();
            bindId = bind.getId();
        } else {
            throw new ServiceException("身份记录类型不合法", 400);
        }
        assertCodeVisible(codeId);

        QrcodeWeworkBind bind = bindId == null ? null : bindMapper.selectById(bindId);
        if (bind != null && !TenantHelper.getTenantId().equals(bind.getTenantId())) {
            throw new ServiceException("企微绑定记录不存在", 404);
        }
        if (customerId == null && bind != null) {
            customerId = bind.getCustomerId();
        }
        QrcodeWeworkCustomer customer = customerId == null ? null : customerMapper.selectById(customerId);
        if (customer != null && !TenantHelper.getTenantId().equals(customer.getTenantId())) {
            customer = null;
        }
        if (customer == null && bind != null && StringUtils.isNotBlank(bind.getExternalUseridHash())) {
            customer = customerMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkCustomer>()
                .eq(QrcodeWeworkCustomer::getTenantId, TenantHelper.getTenantId())
                .eq(QrcodeWeworkCustomer::getExternalUseridHash, bind.getExternalUseridHash())
                .last("limit 1"));
        }
        if (customer != null) {
            return new QrcodeCustomerIdentityView(customer.getExternalUserid(), customer.getNickname(),
                customer.getRemark(), StringUtils.defaultIfBlank(customer.getContactUserid(),
                    bind == null ? null : bind.getContactUserid()), customer.getRelationStatus(),
                customer.getLastSeenTime(), true, null);
        }
        if (bind != null && StringUtils.isNotBlank(bind.getExternalUserid())) {
            return new QrcodeCustomerIdentityView(bind.getExternalUserid(), null, null,
                bind.getContactUserid(), "LEGACY_BIND", bind.getLastSeenTime(), true, null);
        }
        return new QrcodeCustomerIdentityView(null, null, null, null, null, null, false,
            "该历史记录未保存完整企微身份，仅可查看脱敏信息");
    }

    private void requireTenantRecord(String recordTenantId, String label) {
        if (!TenantHelper.getTenantId().equals(recordTenantId)) {
            throw new ServiceException(label + "不存在", 404);
        }
    }

    private void assertCodeVisible(Long codeId) {
        QrcodeUniqueCode code = requireCode(codeId);
        UserScope scope = userScopeService.current();
        if (!scope.all()) {
            Long visible = codeMapper.selectCount(buildCodeWrapper(new QrcodeCodeQuery())
                .eq(QrcodeUniqueCode::getId, code.getId()));
            if (visible == null || visible == 0) {
                throw new ServiceException("无权查看该溯源码对应的顾客身份", 403);
            }
        }
    }

    LambdaQueryWrapper<QrcodeUniqueCode> buildCodeWrapper(QrcodeCodeQuery query) {
        QrcodeCodeQuery criteria = query == null ? new QrcodeCodeQuery() : query;
        String tenantId = TenantHelper.getTenantId();
        LambdaQueryWrapper<QrcodeUniqueCode> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(QrcodeUniqueCode::getTenantId, tenantId);
        String codeKind = normalizeCodeKind(criteria);
        if ("ITEM".equals(codeKind)) {
            wrapper.isNotNull(QrcodeUniqueCode::getItemCode);
        } else {
            wrapper.isNotNull(QrcodeUniqueCode::getUniqueValue);
        }
        wrapper.eq(criteria.getActivityId() != null, QrcodeUniqueCode::getActivityId, criteria.getActivityId());
        wrapper.eq(criteria.getBatchId() != null, QrcodeUniqueCode::getBatchId, criteria.getBatchId());
        wrapper.eq(StringUtils.isNotBlank(criteria.getStatus()), QrcodeUniqueCode::getStatus, criteria.getStatus());
        wrapper.ge(criteria.getStartTime() != null, QrcodeUniqueCode::getCreateTime, criteria.getStartTime());
        wrapper.le(criteria.getEndTime() != null, QrcodeUniqueCode::getCreateTime, criteria.getEndTime());
        if (StringUtils.isNotBlank(criteria.getKeyword())) {
            String keyword = criteria.getKeyword().trim();
            wrapper.and(item -> item.like(QrcodeUniqueCode::getUniqueValue, keyword)
                .or().like(QrcodeUniqueCode::getItemCode, keyword)
                .or().like(QrcodeUniqueCode::getBarcode, keyword)
                .or().like(QrcodeUniqueCode::getReportOrderNo, keyword));
        }
        applySaleFilters(wrapper, "qrcode_unique_code.id", "qrcode_unique_code.tenant_id",
            criteria.getMerchantId(), criteria.getStoreId());
        return wrapper;
    }

    private String normalizeCodeKind(QrcodeCodeQuery query) {
        String requested = query == null ? null : query.getCodeKind();
        String codeKind = StringUtils.blankToDefault(requested, "TRACE").trim().toUpperCase(Locale.ROOT);
        if (!CODE_KINDS.contains(codeKind)) {
            throw new ServiceException("码类型仅支持 TRACE 或 ITEM", 400);
        }
        return codeKind;
    }

    LambdaQueryWrapper<QrcodeScanLog> buildScanWrapper(QrcodeScanQuery query) {
        QrcodeScanQuery criteria = query == null ? new QrcodeScanQuery() : query;
        LambdaQueryWrapper<QrcodeScanLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(QrcodeScanLog::getTenantId, TenantHelper.getTenantId());
        wrapper.eq(criteria.getCodeId() != null, QrcodeScanLog::getCodeId, criteria.getCodeId());
        wrapper.eq(StringUtils.isNotBlank(criteria.getScene()), QrcodeScanLog::getScene, criteria.getScene());
        wrapper.eq(StringUtils.isNotBlank(criteria.getResult()), QrcodeScanLog::getResult, criteria.getResult());
        wrapper.ge(criteria.getStartTime() != null, QrcodeScanLog::getCreateTime, criteria.getStartTime());
        wrapper.le(criteria.getEndTime() != null, QrcodeScanLog::getCreateTime, criteria.getEndTime());
        if (criteria.getActivityId() != null) {
            wrapper.apply("exists (select 1 from qrcode_unique_code quc "
                + "where quc.id = qrcode_scan_log.code_id and quc.tenant_id = qrcode_scan_log.tenant_id "
                + "and quc.activity_id = {0})", criteria.getActivityId());
        }
        if (StringUtils.isNotBlank(criteria.getKeyword())) {
            String keyword = criteria.getKeyword().trim();
            wrapper.and(item -> item.like(QrcodeScanLog::getUniqueValue, keyword)
                .or().like(QrcodeScanLog::getReason, keyword)
                .or().like(QrcodeScanLog::getScannerId, keyword)
                .or().like(QrcodeScanLog::getIp, keyword));
        }
        applySaleFilters(wrapper, "qrcode_scan_log.code_id", "qrcode_scan_log.tenant_id",
            criteria.getMerchantId(), criteria.getStoreId());
        return wrapper;
    }

    LambdaQueryWrapper<QrcodeClaimLog> buildClaimWrapper(QrcodeClaimQuery query) {
        QrcodeClaimQuery criteria = query == null ? new QrcodeClaimQuery() : query;
        LambdaQueryWrapper<QrcodeClaimLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(QrcodeClaimLog::getTenantId, TenantHelper.getTenantId());
        wrapper.eq(criteria.getActivityId() != null, QrcodeClaimLog::getActivityId, criteria.getActivityId());
        wrapper.eq(criteria.getCodeId() != null, QrcodeClaimLog::getCodeId, criteria.getCodeId());
        wrapper.eq(StringUtils.isNotBlank(criteria.getStatus()), QrcodeClaimLog::getStatus, criteria.getStatus());
        wrapper.eq(StringUtils.isNotBlank(criteria.getChannel()), QrcodeClaimLog::getChannel, criteria.getChannel());
        wrapper.ge(criteria.getStartTime() != null, QrcodeClaimLog::getCreateTime, criteria.getStartTime());
        wrapper.le(criteria.getEndTime() != null, QrcodeClaimLog::getCreateTime, criteria.getEndTime());
        if (StringUtils.isNotBlank(criteria.getKeyword())) {
            String keyword = criteria.getKeyword().trim();
            wrapper.and(item -> item.like(QrcodeClaimLog::getUniqueValue, keyword)
                .or().like(QrcodeClaimLog::getExternalUserid, keyword)
                .or().like(QrcodeClaimLog::getChannelOrderNo, keyword)
                .or().like(QrcodeClaimLog::getFailReason, keyword));
        }
        applySaleFilters(wrapper, "qrcode_claim_log.code_id", "qrcode_claim_log.tenant_id",
            criteria.getMerchantId(), criteria.getStoreId());
        return wrapper;
    }

    LambdaQueryWrapper<QrcodePaymentOrder> buildPaymentWrapper(QrcodePaymentQuery query) {
        QrcodePaymentQuery criteria = query == null ? new QrcodePaymentQuery() : query;
        LambdaQueryWrapper<QrcodePaymentOrder> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(QrcodePaymentOrder::getTenantId, TenantHelper.getTenantId());
        wrapper.eq(criteria.getActivityId() != null, QrcodePaymentOrder::getActivityId,
            criteria.getActivityId());
        wrapper.eq(criteria.getCodeId() != null, QrcodePaymentOrder::getCodeId, criteria.getCodeId());
        wrapper.eq(StringUtils.isNotBlank(criteria.getStatus()), QrcodePaymentOrder::getStatus,
            criteria.getStatus());
        wrapper.like(StringUtils.isNotBlank(criteria.getMchBillNo()), QrcodePaymentOrder::getMchBillNo,
            criteria.getMchBillNo());
        wrapper.eq(StringUtils.isNotBlank(criteria.getFailCode()), QrcodePaymentOrder::getFailCode,
            criteria.getFailCode());
        wrapper.ge(criteria.getStartTime() != null, QrcodePaymentOrder::getCreateTime,
            criteria.getStartTime());
        wrapper.le(criteria.getEndTime() != null, QrcodePaymentOrder::getCreateTime,
            criteria.getEndTime());
        if (StringUtils.isNotBlank(criteria.getKeyword())) {
            String keyword = criteria.getKeyword().trim();
            String like = "%" + keyword + "%";
            wrapper.and(item -> item.like(QrcodePaymentOrder::getUniqueValue, keyword)
                .or().like(QrcodePaymentOrder::getMchBillNo, keyword)
                .or().like(QrcodePaymentOrder::getChannelOrderNo, keyword)
                .or().apply("exists (select 1 from qrcode_wework_bind qwb "
                    + "where qwb.id = qrcode_payment_order.bind_id "
                    + "and qwb.tenant_id = qrcode_payment_order.tenant_id "
                    + "and qwb.external_userid like {0})", like));
        }
        applySaleFilters(wrapper, "qrcode_payment_order.code_id", "qrcode_payment_order.tenant_id",
            criteria.getMerchantId(), criteria.getStoreId());
        return wrapper;
    }

    private <T> void applySaleFilters(LambdaQueryWrapper<T> wrapper, String codeColumn, String tenantColumn,
                                      Long merchantId, Long storeId) {
        String orderExists = orderExists(codeColumn, tenantColumn);
        if (merchantId != null) {
            wrapper.apply(orderExists + "and so.merchant_id = {0})", merchantId);
        }
        if (storeId != null) {
            wrapper.apply(orderExists + "and so.store_id = {0})", storeId);
        }
        UserScope scope = userScopeService.current();
        if (!scope.all()) {
            String scopeSql = userScopeService.storeScopeSql(scope, "so.merchant_id", "so.store_id");
            wrapper.apply(orderExists + "and " + scopeSql + ")");
        }
    }

    private String orderExists(String codeColumn, String tenantColumn) {
        return "exists (select 1 from sale_order_qrcode soq join sale_order so on so.id = soq.order_id "
            + "where soq.code_id = " + codeColumn + " "
            + "and soq.tenant_id = " + tenantColumn + " "
            + "and so.tenant_id = " + tenantColumn + " ";
    }

    private void validateScanQuery(QrcodeScanQuery query) {
        if (query == null) {
            return;
        }
        if (StringUtils.isNotBlank(query.getScene()) && !SCAN_SCENES.contains(query.getScene())) {
            throw new ServiceException("扫码场景不合法", 400);
        }
        if (StringUtils.isNotBlank(query.getResult()) && !SCAN_RESULTS.contains(query.getResult())) {
            throw new ServiceException("扫码结果不合法", 400);
        }
    }

    private QrcodeUniqueCode requireCode(Long codeId) {
        QrcodeUniqueCode code = codeMapper.selectById(codeId);
        if (code == null || !TenantHelper.getTenantId().equals(code.getTenantId())) {
            throw new ServiceException("溯源码不存在", 404);
        }
        return code;
    }

    private QrcodePaymentOrder requirePaymentVisible(Long orderId) {
        QrcodePaymentOrder order = paymentOrderMapper.selectById(orderId);
        if (order == null || !TenantHelper.getTenantId().equals(order.getTenantId())) {
            throw new ServiceException("发放单不存在", 404);
        }
        UserScope scope = userScopeService.current();
        if (!scope.all()) {
            Long visible = paymentOrderMapper.selectCount(buildPaymentWrapper(new QrcodePaymentQuery())
                .eq(QrcodePaymentOrder::getId, orderId));
            if (visible == null || visible == 0) {
                throw new ServiceException("无权查看该发放单", 403);
            }
        }
        return order;
    }

    private List<QrcodeCodeView> enrich(List<QrcodeUniqueCode> codes) {
        if (codes == null || codes.isEmpty()) {
            return List.of();
        }
        Set<Long> activityIds = codes.stream().map(QrcodeUniqueCode::getActivityId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> batchIds = codes.stream().map(QrcodeUniqueCode::getBatchId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> itemIds = codes.stream().map(QrcodeUniqueCode::getBatchItemId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> skuIds = codes.stream().map(QrcodeUniqueCode::getSkuId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> productIds = codes.stream().map(QrcodeUniqueCode::getProductId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());

        Map<Long, QrcodeActivity> activities = activityIds.isEmpty() ? Map.of()
            : activityMapper.selectBatchIds(activityIds).stream()
            .collect(Collectors.toMap(QrcodeActivity::getId, Function.identity()));
        Map<Long, QrcodeBatch> batches = batchIds.isEmpty() ? Map.of()
            : batchMapper.selectBatchIds(batchIds).stream()
            .collect(Collectors.toMap(QrcodeBatch::getId, Function.identity()));
        Map<Long, QrcodeBatchItem> items = itemIds.isEmpty() ? Map.of()
            : batchItemMapper.selectBatchIds(itemIds).stream()
            .collect(Collectors.toMap(QrcodeBatchItem::getId, Function.identity()));
        Map<Long, ProductSku> skus = skuIds.isEmpty() ? Map.of()
            : productSkuMapper.selectBatchIds(skuIds).stream()
            .collect(Collectors.toMap(ProductSku::getId, Function.identity()));
        Map<Long, Product> products = productIds.isEmpty() ? Map.of()
            : productMapper.selectBatchIds(productIds).stream()
            .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, SaleOrder> orders = latestOrdersByCode(codes);

        Set<Long> merchantIds = orders.values().stream().map(SaleOrder::getMerchantId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> storeIds = orders.values().stream().map(SaleOrder::getStoreId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        merchantIds.addAll(codes.stream().map(QrcodeUniqueCode::getReportMerchantId)
            .filter(java.util.Objects::nonNull).toList());
        storeIds.addAll(codes.stream().map(QrcodeUniqueCode::getReportStoreId)
            .filter(java.util.Objects::nonNull).toList());
        Map<Long, Merchant> merchants = merchantIds.isEmpty() ? Map.of()
            : merchantMapper.selectBatchIds(merchantIds).stream()
            .collect(Collectors.toMap(Merchant::getId, Function.identity()));
        Map<Long, Store> stores = storeIds.isEmpty() ? Map.of()
            : storeMapper.selectBatchIds(storeIds).stream()
            .collect(Collectors.toMap(Store::getId, Function.identity()));
        Set<Long> ownerIds = codes.stream().map(QrcodeUniqueCode::getClaimSalespersonId)
            .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Salesperson> owners = ownerIds.isEmpty() ? Map.of()
            : salespersonMapper.selectBatchIds(ownerIds).stream()
            .collect(Collectors.toMap(Salesperson::getId, Function.identity()));
        Map<Long, String> claimOrderNos = latestClaimOrderNos(codes);
        Set<Long> codeIds = codes.stream().map(QrcodeUniqueCode::getId).collect(Collectors.toSet());
        Map<Long, QrcodePaymentOrder> activeOrders = paymentOrderMapper.selectList(
                new LambdaQueryWrapper<QrcodePaymentOrder>()
                    .in(QrcodePaymentOrder::getCodeId, codeIds)
                    .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                        QrcodePaymentOrder.STATUS_UNKNOWN)
                    .orderByDesc(QrcodePaymentOrder::getId)).stream()
            .collect(Collectors.toMap(QrcodePaymentOrder::getCodeId, Function.identity(),
                (first, second) -> first));

        List<QrcodeCodeView> rows = new ArrayList<>();
        for (QrcodeUniqueCode code : codes) {
            QrcodeBatchItem item = code.getBatchItemId() == null ? null : items.get(code.getBatchItemId());
            Map<String, Object> snapshot = snapshot(item);
            ProductSku sku = code.getSkuId() == null ? null : skus.get(code.getSkuId());
            Product product = code.getProductId() == null ? null : products.get(code.getProductId());
            SaleOrder order = orders.get(code.getId());
            Long merchantId = code.getReportMerchantId() != null ? code.getReportMerchantId()
                : order == null ? null : order.getMerchantId();
            Long storeId = code.getReportStoreId() != null ? code.getReportStoreId()
                : order == null ? null : order.getStoreId();
            Merchant merchant = merchantId == null ? null : merchants.get(merchantId);
            Store store = storeId == null ? null : stores.get(storeId);
            QrcodeCodeStatusResolver.ClaimStatusView statusView = statusResolver.resolve(
                code, activeOrders.get(code.getId()));

            QrcodeCodeView view = new QrcodeCodeView();
            view.setId(code.getId());
            view.setTraceCode(code.getUniqueValue());
            view.setItemCode(code.getItemCode());
            view.setBarcode(code.getBarcode());
            view.setProductId(code.getProductId());
            view.setSkuId(code.getSkuId());
            view.setBrand(firstNonBlank(text(snapshot.get("brand")), product == null ? null : product.getBrand()));
            view.setProductCode(firstNonBlank(text(snapshot.get("productCode")), product == null ? null : product.getCode()));
            view.setProductName(firstNonBlank(text(snapshot.get("productName")), product == null ? null : product.getName()));
            view.setColorName(firstNonBlank(text(snapshot.get("colorName")), sku == null ? null : sku.getColorName()));
            view.setSizeName(firstNonBlank(text(snapshot.get("sizeName")), sku == null ? null : sku.getSizeName()));
            view.setRetailPrice(retailPrice(snapshot.get("retailPrice"), product == null ? null : product.getRetailPrice()));
            view.setActivityId(code.getActivityId());
            QrcodeActivity activity = activities.get(code.getActivityId());
            view.setActivityName(activity == null ? null : activity.getName());
            view.setBatchId(code.getBatchId());
            QrcodeBatch batch = batches.get(code.getBatchId());
            view.setBatchName(batch == null ? null : batch.getBatchName());
            view.setStatus(code.getStatus());
            view.setDisplayStatus(statusView.status().name());
            view.setDisplayStatusText(statusView.reason());
            view.setMerchantId(merchantId);
            view.setStoreId(storeId);
            if (QrcodeUniqueCode.STATUS_UNREPORTED.equals(code.getStatus())) {
                view.setReportOrderNo(code.getReportOrderNo());
                view.setReportTime(code.getReportTime());
            } else if (order != null) {
                view.setReportOrderNo(order.getOrderNo());
                view.setReportTime(code.getReportTime() == null ? order.getCreateTime() : code.getReportTime());
            } else {
                view.setReportOrderNo(code.getReportOrderNo());
                view.setReportTime(code.getReportTime());
            }
            view.setReportOperatorName(code.getReportOperatorName());
            view.setClaimSalespersonId(code.getClaimSalespersonId());
            Salesperson owner = code.getClaimSalespersonId() == null ? null : owners.get(code.getClaimSalespersonId());
            view.setClaimSalespersonName(owner == null ? null : owner.getName());
            view.setClaimOwnerSource(code.getClaimOwnerSource());
            view.setClaimOwnerAssignedTime(code.getClaimOwnerAssignedTime());
            view.setReturnFlag(code.getReturnFlag());
            view.setReturnTime(code.getReturnTime());
            view.setReturnOrderNo(code.getReturnOrderNo());
            view.setMerchantName(merchant == null ? null : merchant.getName());
            view.setStoreName(store == null ? null : store.getName());
            view.setClaimAmount(code.getClaimAmount());
            view.setClaimTime(code.getClaimTime());
            view.setChannelOrderNo(claimOrderNos.get(code.getId()));
            view.setCreateTime(code.getCreateTime());
            rows.add(view);
        }
        return rows;
    }

    private void enrichOwnerLogNames(List<QrcodeClaimOwnerLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return;
        }
        Set<Long> staffIds = logs.stream()
            .flatMap(log -> java.util.stream.Stream.of(log.getOldSalespersonId(), log.getNewSalespersonId()))
            .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> names = staffIds.isEmpty() ? Map.of()
            : salespersonMapper.selectBatchIds(staffIds).stream()
            .collect(Collectors.toMap(Salesperson::getId, Salesperson::getName));
        logs.forEach(log -> {
            log.setOldSalespersonName(names.get(log.getOldSalespersonId()));
            log.setNewSalespersonName(names.get(log.getNewSalespersonId()));
        });
    }

    private List<QrcodeScanLogView> enrichScans(List<QrcodeScanLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return List.of();
        }
        Set<Long> codeIds = logs.stream().map(QrcodeScanLog::getCodeId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, QrcodeUniqueCode> codesById = codeIds.isEmpty() ? Map.of()
            : codeMapper.selectBatchIds(codeIds).stream()
            .collect(Collectors.toMap(QrcodeUniqueCode::getId, Function.identity()));
        OrderContext orderContext = orderContext(new ArrayList<>(codesById.values()));

        List<QrcodeScanLogView> rows = new ArrayList<>();
        for (QrcodeScanLog log : logs) {
            QrcodeUniqueCode code = log.getCodeId() == null ? null : codesById.get(log.getCodeId());
            SaleOrder order = code == null ? null : orderContext.orders().get(code.getId());
            QrcodeScanLogView view = new QrcodeScanLogView();
            view.setId(log.getId());
            view.setTime(log.getCreateTime());
            view.setCodeId(log.getCodeId());
            view.setTraceCode(firstNonBlank(log.getUniqueValue(), code == null ? null : code.getUniqueValue()));
            view.setActivityId(code == null ? null : code.getActivityId());
            view.setScene(log.getScene());
            view.setResult(log.getResult());
            view.setReason(log.getReason());
            view.setScannerType(log.getScannerType());
            view.setScannerIdMasked(maskScanner(log.getScannerType(), log.getScannerId()));
            view.setIp(log.getIp());
            view.setUserAgent(log.getUserAgent());
            if (order != null) {
                view.setMerchantId(order.getMerchantId());
                view.setStoreId(order.getStoreId());
                Merchant merchant = orderContext.merchants().get(order.getMerchantId());
                Store store = orderContext.stores().get(order.getStoreId());
                view.setMerchantName(merchant == null ? null : merchant.getName());
                view.setStoreName(store == null ? null : store.getName());
            }
            rows.add(view);
        }
        return rows;
    }

    private List<QrcodeClaimLogView> enrichClaims(List<QrcodeClaimLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return List.of();
        }
        Set<Long> codeIds = logs.stream().map(QrcodeClaimLog::getCodeId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> activityIds = logs.stream().map(QrcodeClaimLog::getActivityId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, QrcodeUniqueCode> codesById = codeIds.isEmpty() ? Map.of()
            : codeMapper.selectBatchIds(codeIds).stream()
            .collect(Collectors.toMap(QrcodeUniqueCode::getId, Function.identity()));
        Map<Long, QrcodeActivity> activities = activityIds.isEmpty() ? Map.of()
            : activityMapper.selectBatchIds(activityIds).stream()
            .collect(Collectors.toMap(QrcodeActivity::getId, Function.identity()));
        OrderContext orderContext = orderContext(new ArrayList<>(codesById.values()));

        List<QrcodeClaimLogView> rows = new ArrayList<>();
        for (QrcodeClaimLog log : logs) {
            QrcodeUniqueCode code = codesById.get(log.getCodeId());
            QrcodeActivity activity = activities.get(log.getActivityId());
            SaleOrder order = code == null ? null : orderContext.orders().get(code.getId());
            QrcodeClaimLogView view = new QrcodeClaimLogView();
            view.setId(log.getId());
            view.setTime(log.getCreateTime());
            view.setCodeId(log.getCodeId());
            view.setTraceCode(firstNonBlank(log.getUniqueValue(), code == null ? null : code.getUniqueValue()));
            view.setActivityId(log.getActivityId());
            view.setActivityName(activity == null ? null : activity.getName());
            view.setExternalUseridMasked(maskExternal(log.getExternalUserid()));
            view.setAmountFen(log.getAmountFen());
            view.setAmountYuan(log.getAmountFen() == null ? null : BigDecimal.valueOf(log.getAmountFen(), 2));
            view.setPrizeId(log.getPrizeId());
            view.setPrizeName(log.getPrizeName());
            view.setChannel(log.getChannel());
            view.setChannelOrderNo(log.getChannelOrderNo());
            view.setStatus(log.getStatus());
            view.setStatusText(claimStatusText(log.getStatus()));
            view.setFailReason(log.getFailReason());
            if (order != null) {
                view.setMerchantId(order.getMerchantId());
                view.setStoreId(order.getStoreId());
                Merchant merchant = orderContext.merchants().get(order.getMerchantId());
                Store store = orderContext.stores().get(order.getStoreId());
                view.setMerchantName(merchant == null ? null : merchant.getName());
                view.setStoreName(store == null ? null : store.getName());
            }
            rows.add(view);
        }
        return rows;
    }

    private List<QrcodePaymentView> enrichPayments(List<QrcodePaymentOrder> orders) {
        if (orders == null || orders.isEmpty()) {
            return List.of();
        }
        Set<Long> codeIds = orders.stream().map(QrcodePaymentOrder::getCodeId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> activityIds = orders.stream().map(QrcodePaymentOrder::getActivityId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> bindIds = orders.stream().map(QrcodePaymentOrder::getBindId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, QrcodeUniqueCode> codesById = codeIds.isEmpty() ? Map.of()
            : codeMapper.selectBatchIds(codeIds).stream()
            .collect(Collectors.toMap(QrcodeUniqueCode::getId, Function.identity()));
        Map<Long, QrcodeActivity> activities = activityIds.isEmpty() ? Map.of()
            : activityMapper.selectBatchIds(activityIds).stream()
            .collect(Collectors.toMap(QrcodeActivity::getId, Function.identity()));
        Map<Long, QrcodeWeworkBind> binds = bindIds.isEmpty() ? Map.of()
            : bindMapper.selectBatchIds(bindIds).stream()
            .collect(Collectors.toMap(QrcodeWeworkBind::getId, Function.identity()));
        OrderContext orderContext = orderContext(new ArrayList<>(codesById.values()));

        List<QrcodePaymentView> rows = new ArrayList<>();
        for (QrcodePaymentOrder payment : orders) {
            QrcodeUniqueCode code = codesById.get(payment.getCodeId());
            QrcodeActivity activity = activities.get(payment.getActivityId());
            QrcodeWeworkBind bind = binds.get(payment.getBindId());
            SaleOrder saleOrder = code == null ? null : orderContext.orders().get(code.getId());
            QrcodePaymentView view = new QrcodePaymentView();
            view.setId(payment.getId());
            view.setMchBillNo(payment.getMchBillNo());
            view.setCodeId(payment.getCodeId());
            view.setTraceCode(firstNonBlank(payment.getUniqueValue(),
                code == null ? null : code.getUniqueValue()));
            view.setActivityId(payment.getActivityId());
            view.setActivityName(activity == null ? null : activity.getName());
            view.setBindId(payment.getBindId());
            view.setExternalUseridMasked(bind == null ? null : maskExternal(bind.getExternalUserid()));
            view.setAmountFen(payment.getAmountFen());
            view.setAmountYuan(payment.getAmountFen() == null ? null
                : BigDecimal.valueOf(payment.getAmountFen(), 2));
            view.setPrizeId(payment.getPrizeId());
            view.setPrizeName(payment.getPrizeName());
            view.setChannel(payment.getChannel());
            view.setMchId(payment.getMchId());
            view.setAppid(payment.getAppid());
            view.setTransferMode(payment.getTransferMode());
            view.setChannelStatus(payment.getChannelStatus());
            view.setPackageInfoPresent(StringUtils.isNotBlank(payment.getPackageInfo()));
            view.setStatus(payment.getStatus());
            view.setStatusText(paymentStatusText(payment.getStatus()));
            view.setChannelOrderNo(payment.getChannelOrderNo());
            view.setFailCode(payment.getFailCode());
            view.setFailReason(payment.getFailReason());
            view.setQueryCount(payment.getQueryCount());
            view.setLastQueryTime(payment.getLastQueryTime());
            view.setNextQueryTime(payment.getNextQueryTime());
            view.setRequestTime(payment.getRequestTime());
            view.setCreateTime(payment.getCreateTime());
            view.setSuccessTime(payment.getSuccessTime());
            if (saleOrder != null) {
                view.setMerchantId(saleOrder.getMerchantId());
                view.setStoreId(saleOrder.getStoreId());
                Merchant merchant = orderContext.merchants().get(saleOrder.getMerchantId());
                Store store = orderContext.stores().get(saleOrder.getStoreId());
                view.setMerchantName(merchant == null ? null : merchant.getName());
                view.setStoreName(store == null ? null : store.getName());
            }
            rows.add(view);
        }
        return rows;
    }

    private OrderContext orderContext(List<QrcodeUniqueCode> codes) {
        Map<Long, SaleOrder> orders = codes.isEmpty() ? Map.of() : latestOrdersByCode(codes);
        Set<Long> merchantIds = orders.values().stream().map(SaleOrder::getMerchantId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> storeIds = orders.values().stream().map(SaleOrder::getStoreId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Merchant> merchants = merchantIds.isEmpty() ? Map.of()
            : merchantMapper.selectBatchIds(merchantIds).stream()
            .collect(Collectors.toMap(Merchant::getId, Function.identity()));
        Map<Long, Store> stores = storeIds.isEmpty() ? Map.of()
            : storeMapper.selectBatchIds(storeIds).stream()
            .collect(Collectors.toMap(Store::getId, Function.identity()));
        return new OrderContext(orders, merchants, stores);
    }

    private Map<Long, String> latestClaimOrderNos(List<QrcodeUniqueCode> codes) {
        Set<Long> codeIds = codes.stream().map(QrcodeUniqueCode::getId).collect(Collectors.toSet());
        if (codeIds.isEmpty()) {
            return Map.of();
        }
        List<QrcodeClaimLog> claims = claimLogMapper.selectList(new LambdaQueryWrapper<QrcodeClaimLog>()
            .in(QrcodeClaimLog::getCodeId, codeIds)
            .eq(QrcodeClaimLog::getStatus, QrcodeClaimLog.STATUS_SUCCESS)
            .orderByDesc(QrcodeClaimLog::getId));
        Map<Long, String> result = new HashMap<>();
        for (QrcodeClaimLog claim : claims) {
            if (StringUtils.isNotBlank(claim.getChannelOrderNo())) {
                result.putIfAbsent(claim.getCodeId(), claim.getChannelOrderNo());
            }
        }
        return result;
    }

    private Map<Long, SaleOrder> latestOrdersByCode(List<QrcodeUniqueCode> codes) {
        Set<Long> codeIds = codes.stream().map(QrcodeUniqueCode::getId).collect(Collectors.toSet());
        List<SaleOrderQrcode> links = orderQrcodeMapper.selectList(new LambdaQueryWrapper<SaleOrderQrcode>()
            .in(SaleOrderQrcode::getCodeId, codeIds).orderByDesc(SaleOrderQrcode::getId));
        Map<Long, Long> orderIdByCode = new LinkedHashMap<>();
        Set<Long> orderIds = new LinkedHashSet<>();
        for (SaleOrderQrcode link : links) {
            orderIdByCode.putIfAbsent(link.getCodeId(), link.getOrderId());
            orderIds.add(link.getOrderId());
        }
        Set<String> orderNos = codes.stream().map(QrcodeUniqueCode::getReportOrderNo)
            .filter(StringUtils::isNotBlank).collect(Collectors.toSet());

        Map<Long, SaleOrder> ordersById = orderIds.isEmpty() ? Map.of()
            : saleOrderMapper.selectBatchIds(orderIds).stream()
            .collect(Collectors.toMap(SaleOrder::getId, Function.identity()));
        Map<String, SaleOrder> ordersByNo = orderNos.isEmpty() ? Map.of()
            : saleOrderMapper.selectList(new LambdaQueryWrapper<SaleOrder>()
                .in(SaleOrder::getOrderNo, orderNos)).stream()
            .collect(Collectors.toMap(SaleOrder::getOrderNo, Function.identity()));

        Map<Long, SaleOrder> result = new HashMap<>();
        for (QrcodeUniqueCode code : codes) {
            Long orderId = orderIdByCode.get(code.getId());
            SaleOrder order = orderId == null ? null : ordersById.get(orderId);
            if (order == null && StringUtils.isNotBlank(code.getReportOrderNo())) {
                order = ordersByNo.get(code.getReportOrderNo());
            }
            if (order != null) {
                result.put(code.getId(), order);
            }
        }
        return result;
    }

    private Map<String, Object> productInfo(QrcodeUniqueCode code) {
        QrcodeBatchItem item = code.getBatchItemId() == null ? null : batchItemMapper.selectById(code.getBatchItemId());
        Map<String, Object> snapshot = snapshot(item);
        if (!snapshot.isEmpty()) {
            Map<String, Object> result = new LinkedHashMap<>(snapshot);
            result.put("productId", code.getProductId());
            result.put("skuId", code.getSkuId());
            result.putIfAbsent("barcode", code.getBarcode());
            return result;
        }
        if (code.getSkuId() != null) {
            Map<String, Object> hit = productService.findBySkuId(code.getSkuId());
            if (hit != null) {
                Product product = (Product) hit.get("product");
                ProductSku sku = (ProductSku) hit.get("sku");
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("productId", product.getId());
                result.put("skuId", sku.getId());
                result.put("brand", product.getBrand());
                result.put("productCode", product.getCode());
                result.put("productName", product.getName());
                result.put("colorName", sku.getColorName());
                result.put("sizeName", sku.getSizeName());
                result.put("retailPrice", product.getRetailPrice());
                result.put("barcode", hit.get("barcode"));
                return result;
            }
        }
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("productId", code.getProductId());
        fallback.put("skuId", code.getSkuId());
        fallback.put("barcode", code.getBarcode());
        if (code.getProductId() != null) {
            Product product = productMapper.selectById(code.getProductId());
            if (product != null) {
                fallback.put("brand", product.getBrand());
                fallback.put("productCode", product.getCode());
                fallback.put("productName", product.getName());
                fallback.put("retailPrice", product.getRetailPrice());
            }
        }
        return fallback;
    }

    private Map<String, Object> safeMerchant(Merchant merchant) {
        if (merchant == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", merchant.getId());
        result.put("code", merchant.getCode());
        result.put("name", merchant.getName());
        return result;
    }

    private Map<String, Object> safeStore(Store store) {
        if (store == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", store.getId());
        result.put("merchantId", store.getMerchantId());
        result.put("code", store.getCode());
        result.put("name", store.getName());
        return result;
    }

    private List<QrcodeTimelineEvent> buildTimeline(QrcodeUniqueCode code, List<QrcodeScanLog> scans,
                                                    List<QrcodeWeworkBind> binds, List<QrcodeClaimLog> claims) {
        List<QrcodeTimelineEvent> events = new ArrayList<>();
        events.add(new QrcodeTimelineEvent(code.getCreateTime(), "created", "生成溯源码", code.getUniqueValue()));
        for (QrcodeScanLog scan : scans) {
            boolean normal = QrcodeScanLog.RESULT_NORMAL.equals(scan.getResult());
            events.add(new QrcodeTimelineEvent(scan.getCreateTime(), "scan", normal ? "扫码正常" : "扫码异常",
                firstNonBlank(scan.getReason(), scan.getScene())));
        }
        if (code.getReportTime() != null) {
            events.add(new QrcodeTimelineEvent(code.getReportTime(), "reported", "完成销售上报",
                code.getReportOrderNo()));
        }
        for (QrcodeWeworkBind bind : binds) {
            events.add(new QrcodeTimelineEvent(bind.getCreateTime(), "bind", "绑定企业微信",
                bind.getExternalUserid()));
        }
        for (QrcodeClaimLog claim : claims) {
            if (QrcodeClaimLog.STATUS_SUCCESS.equals(claim.getStatus())) {
                events.add(new QrcodeTimelineEvent(claim.getCreateTime(), "claimed", "领取成功",
                    claim.getAmountFen() == null ? null : (claim.getAmountFen() / 100.0) + " 元"));
            }
        }
        events.sort(Comparator.comparing(QrcodeTimelineEvent::time,
            Comparator.nullsLast(Comparator.naturalOrder())));
        return events;
    }

    private Map<String, Object> snapshot(QrcodeBatchItem item) {
        if (item == null || StringUtils.isBlank(item.getProductSnapshot())) {
            return Map.of();
        }
        try {
            return JSONUtil.parseObj(item.getProductSnapshot());
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private QrcodeCodeExportRow toCodeExportRow(QrcodeCodeView view) {
        QrcodeCodeExportRow row = new QrcodeCodeExportRow();
        row.setTraceCode(view.getTraceCode());
        row.setItemCode(view.getItemCode());
        row.setBarcode(view.getBarcode());
        List<String> skuParts = new ArrayList<>();
        if (StringUtils.isNotBlank(view.getProductCode())) {
            skuParts.add(view.getProductCode());
        }
        if (StringUtils.isNotBlank(view.getColorName())) {
            skuParts.add(view.getColorName());
        }
        if (StringUtils.isNotBlank(view.getSizeName())) {
            skuParts.add(view.getSizeName());
        }
        row.setSku(String.join(" / ", skuParts));
        row.setBatchName(view.getBatchName());
        row.setStatus(codeStatusText(view.getStatus()));
        row.setDisplayStatus(view.getDisplayStatusText());
        row.setMerchantName(view.getMerchantName());
        row.setStoreName(view.getStoreName());
        row.setReportOrderNo(view.getReportOrderNo());
        row.setReportTime(formatTime(view.getReportTime()));
        row.setReportOperatorName(view.getReportOperatorName());
        row.setReturnFlag("1".equals(view.getReturnFlag()) ? "是" : "否");
        row.setReturnTime(formatTime(view.getReturnTime()));
        row.setReturnOrderNo(view.getReturnOrderNo());
        row.setClaimAmount(formatFen(view.getClaimAmount()));
        row.setClaimTime(formatTime(view.getClaimTime()));
        row.setChannelOrderNo(view.getChannelOrderNo());
        row.setCreateTime(formatTime(view.getCreateTime()));
        return row;
    }

    private QrcodeScanExportRow toScanExportRow(QrcodeScanLogView view) {
        QrcodeScanExportRow row = new QrcodeScanExportRow();
        row.setTime(formatTime(view.getTime()));
        row.setTraceCode(view.getTraceCode());
        row.setScene(scanSceneText(view.getScene()));
        row.setResult(QrcodeScanLog.RESULT_NORMAL.equals(view.getResult()) ? "正常" : "异常");
        row.setReason(view.getReason());
        row.setScannerType(view.getScannerType());
        row.setScannerId(view.getScannerIdMasked());
        row.setIp(maskIp(view.getIp()));
        row.setUserAgent(view.getUserAgent());
        row.setMerchantName(view.getMerchantName());
        row.setStoreName(view.getStoreName());
        return row;
    }

    private QrcodeClaimExportRow toClaimExportRow(QrcodeClaimLogView view) {
        QrcodeClaimExportRow row = new QrcodeClaimExportRow();
        row.setTime(formatTime(view.getTime()));
        row.setTraceCode(view.getTraceCode());
        row.setActivityName(view.getActivityName());
        row.setExternalUserid(view.getExternalUseridMasked());
        row.setAmount(formatFen(view.getAmountFen()));
        row.setPrizeName(view.getPrizeName());
        row.setChannel(channelText(view.getChannel()));
        row.setStatus(view.getStatusText());
        row.setChannelOrderNo(view.getChannelOrderNo());
        row.setFailReason(view.getFailReason());
        row.setMerchantName(view.getMerchantName());
        row.setStoreName(view.getStoreName());
        return row;
    }

    private QrcodePaymentExportRow toPaymentExportRow(QrcodePaymentView view) {
        QrcodePaymentExportRow row = new QrcodePaymentExportRow();
        row.setTraceCode(view.getTraceCode());
        row.setActivityName(view.getActivityName());
        row.setMerchantName(view.getMerchantName());
        row.setStoreName(view.getStoreName());
        row.setExternalUserid(view.getExternalUseridMasked());
        row.setAmount(formatFen(view.getAmountFen()));
        row.setPrizeName(view.getPrizeName());
        row.setChannel(channelText(view.getChannel()));
        row.setStatus(view.getStatusText());
        row.setMchBillNo(view.getMchBillNo());
        row.setChannelOrderNo(view.getChannelOrderNo());
        row.setFailCode(view.getFailCode());
        row.setFailReason(view.getFailReason());
        row.setQueryCount(view.getQueryCount());
        row.setLastQueryTime(formatTime(view.getLastQueryTime()));
        row.setCreateTime(formatTime(view.getCreateTime()));
        row.setSuccessTime(formatTime(view.getSuccessTime()));
        return row;
    }

    private String codeStatusText(String status) {
        if (QrcodeUniqueCode.STATUS_UNREPORTED.equals(status)) {
            return "未上报";
        }
        if (QrcodeUniqueCode.STATUS_REPORTED.equals(status)) {
            return "已上报";
        }
        if (QrcodeUniqueCode.STATUS_CLAIMED.equals(status)) {
            return "已领奖";
        }
        return status;
    }

    private String scanSceneText(String scene) {
        if (QrcodeScanLog.SCENE_STORE_REPORT.equals(scene)) {
            return "门店报销售";
        }
        if (QrcodeScanLog.SCENE_CLAIM.equals(scene)) {
            return "顾客领奖";
        }
        return scene;
    }

    private String claimStatusText(String status) {
        if (QrcodeClaimLog.STATUS_SUCCESS.equals(status)) {
            return "成功";
        }
        if (QrcodeClaimLog.STATUS_FAIL.equals(status)) {
            return "失败";
        }
        return status;
    }

    private String paymentStatusText(String status) {
        if (QrcodePaymentOrder.STATUS_SUCCESS.equals(status)) {
            return "已发放";
        }
        if (QrcodePaymentOrder.STATUS_FAILED.equals(status)) {
            return "发放失败";
        }
        if (QrcodePaymentOrder.STATUS_PROCESSING.equals(status)) {
            return "发放中";
        }
        if (QrcodePaymentOrder.STATUS_UNKNOWN.equals(status)) {
            return "结果待确认";
        }
        return status;
    }

    private String channelText(String channel) {
        if (QrcodeClaimLog.CHANNEL_MOCK.equals(channel)) {
            return "Mock";
        }
        if (QrcodeClaimLog.CHANNEL_WEWORK_REDPACK.equals(channel)) {
            return "企业微信红包";
        }
        if (QrcodeClaimLog.CHANNEL_WX_TRANSFER.equals(channel)) {
            return "微信商家转账";
        }
        return channel;
    }

    private String formatTime(LocalDateTime time) {
        return time == null ? null : time.format(EXPORT_TIME_FORMAT);
    }

    private String formatFen(Integer amountFen) {
        return amountFen == null ? null : BigDecimal.valueOf(amountFen, 2).setScale(2).toPlainString();
    }

    private String exportFileName(String prefix) {
        return prefix + "-" + LocalDateTime.now().format(FILE_TIME_FORMAT);
    }

    private String maskIp(String ip) {
        if (StringUtils.isBlank(ip)) {
            return ip;
        }
        try {
            return ip.contains(":") ? DesensitizedUtils.ipv6(ip) : DesensitizedUtils.ipv4(ip);
        } catch (Exception ignored) {
            return "****";
        }
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }

    private BigDecimal retailPrice(Object snapshotValue, BigDecimal fallback) {
        if (snapshotValue != null && StringUtils.isNotBlank(String.valueOf(snapshotValue))) {
            try {
                return new BigDecimal(String.valueOf(snapshotValue));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private String maskExternal(String value) {
        if (StringUtils.isBlank(value)) {
            return value;
        }
        if (value.contains("*")) {
            return value;
        }
        if (value.length() <= 8) {
            return "****";
        }
        return value.substring(0, 4) + "****" + value.substring(value.length() - 4);
    }

    private String maskScanner(String scannerType, String scannerId) {
        if ("staff".equals(scannerType) || "anonymous".equals(scannerType)) {
            return scannerId;
        }
        return maskExternal(scannerId);
    }

    private record OrderContext(Map<Long, SaleOrder> orders, Map<Long, Merchant> merchants,
                                Map<Long, Store> stores) {
    }
}

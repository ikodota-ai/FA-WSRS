package org.dromara.fawrs.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.erp.domain.ErpSyncLog;
import org.dromara.fawrs.erp.mapper.ErpSyncLogMapper;
import org.dromara.fawrs.erp.service.ErpGateway;
import org.dromara.fawrs.integration.erp.ErpClient;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleReturnItem;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnItemMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;

/**
 * ERP 异步推送（PRD 4.5：销售单/退货单生成后异步推送，失败不阻塞门店业务）
 * 租户级适配器经 ErpGateway 解析；全程 erp_sync_log 留痕（请求/响应/失败原因/重试次数），支持手动重推与定时补偿
 * 异步线程无登录上下文：DB 访问走 TenantHelper.ignore（均按主键/单号定位，安全）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ErpPushService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().findAndRegisterModules();

    private final ErpGateway erpGateway;
    private final ErpSyncLogMapper erpSyncLogMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final SaleReturnOrderMapper saleReturnOrderMapper;
    private final SaleReturnItemMapper saleReturnItemMapper;
    private final StoreMapper storeMapper;

    /**
     * 事务提交后推送（调用方在 @Transactional 内使用，避免异步线程读到未提交数据）
     */
    public void pushSaleOrderAfterCommit(Long orderId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    pushSaleOrder(orderId);
                }
            });
        } else {
            pushSaleOrder(orderId);
        }
    }

    /**
     * 事务提交后推送退货单
     */
    public void pushReturnOrderAfterCommit(Long returnId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    pushReturnOrder(returnId);
                }
            });
        } else {
            pushReturnOrder(returnId);
        }
    }

    @Async
    public void pushSaleOrder(Long orderId) {
        TenantHelper.ignore(() -> {
            SaleOrder order = saleOrderMapper.selectById(orderId);
            if (order == null || "success".equals(order.getErpSyncStatus())) {
                return;
            }
            ErpClient erpClient = erpGateway.clientFor(order.getTenantId());
            if (erpClient == null) {
                return;
            }
            try {
                List<SaleOrderItem> items = saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
                    .eq(SaleOrderItem::getOrderId, orderId).orderByAsc(SaleOrderItem::getId));
                Store store = storeMapper.selectById(order.getStoreId());
                ErpClient.ErpSaleOrder payload = new ErpClient.ErpSaleOrder(
                    order.getOrderNo(), store == null ? "" : store.getCode(), order.getBizDate(),
                    order.getTotalQty(), order.getTotalAmount(),
                    items.stream().map(item -> new ErpClient.ErpSaleItem(
                        item.getBarcode(), item.getQty(), item.getUnitPrice(), item.getAmount())).toList());
                ErpSyncLog syncLog = beginAttempt(order.getTenantId(), "sale", orderId, order.getOrderNo(), payload);
                markSale(orderId, "pending");
                try {
                    String erpOrderNo = erpClient.pushSaleOrder(payload);
                    markSale(orderId, "success");
                    endSuccess(syncLog, erpOrderNo);
                    log.info("[ERP] 销售单推送成功 orderNo={} erpOrderNo={}", order.getOrderNo(), erpOrderNo);
                } catch (Exception e) {
                    markSale(orderId, "error");
                    endError(syncLog, e);
                    log.warn("[ERP] 销售单推送失败 orderId={} err={}", orderId, e.getMessage());
                }
            } catch (Exception e) {
                markSale(orderId, "error");
                log.warn("[ERP] 销售单推送前置处理失败 orderId={} err={}", orderId, e.getMessage());
            }
        });
    }

    @Async
    public void pushReturnOrder(Long returnId) {
        TenantHelper.ignore(() -> {
            SaleReturnOrder returnOrder = saleReturnOrderMapper.selectById(returnId);
            if (returnOrder == null || "success".equals(returnOrder.getErpSyncStatus())) {
                return;
            }
            ErpClient erpClient = erpGateway.clientFor(returnOrder.getTenantId());
            if (erpClient == null) {
                return;
            }
            try {
                SaleOrder order = saleOrderMapper.selectById(returnOrder.getOrderId());
                List<SaleReturnItem> items = saleReturnItemMapper.selectList(new LambdaQueryWrapper<SaleReturnItem>()
                    .eq(SaleReturnItem::getReturnId, returnId).orderByAsc(SaleReturnItem::getId));
                ErpClient.ErpReturnOrder payload = new ErpClient.ErpReturnOrder(
                    returnOrder.getReturnNo(), order == null ? "" : order.getOrderNo(),
                    returnOrder.getType(), returnOrder.getReason(),
                    items.stream().map(item -> new ErpClient.ErpSaleItem(
                        item.getBarcode(), item.getQty(), null, item.getAmount())).toList());
                ErpSyncLog syncLog = beginAttempt(returnOrder.getTenantId(), "return", returnId, returnOrder.getReturnNo(), payload);
                markReturn(returnId, "pending");
                try {
                    String erpReturnNo = erpClient.pushReturnOrder(payload);
                    markReturn(returnId, "success");
                    endSuccess(syncLog, erpReturnNo);
                    log.info("[ERP] 退货单推送成功 returnNo={} erpReturnNo={}", returnOrder.getReturnNo(), erpReturnNo);
                } catch (Exception e) {
                    markReturn(returnId, "error");
                    endError(syncLog, e);
                    log.warn("[ERP] 退货单推送失败 returnId={} err={}", returnId, e.getMessage());
                }
            } catch (Exception e) {
                markReturn(returnId, "error");
                log.warn("[ERP] 退货单推送前置处理失败 returnId={} err={}", returnId, e.getMessage());
            }
        });
    }

    /**
     * 手动重推（后台按钮）：按同步日志定位单据后走标准推送链路
     */
    public void rePush(Long syncLogId) {
        TenantHelper.ignore(() -> {
            ErpSyncLog syncLog = erpSyncLogMapper.selectById(syncLogId);
            if (syncLog == null || "success".equals(syncLog.getStatus())) {
                return;
            }
            if ("sale".equals(syncLog.getDocType())) {
                pushSaleOrder(syncLog.getDocId());
            } else {
                pushReturnOrder(syncLog.getDocId());
            }
        });
    }

    /**
     * 开始一次推送尝试：upsert 同步日志（不存在则建 pending 行），重试计数 +1，记录请求报文
     */
    private ErpSyncLog beginAttempt(String tenantId, String docType, Long docId, String docNo, Object payload) {
        ErpSyncLog syncLog = erpSyncLogMapper.selectOne(new LambdaQueryWrapper<ErpSyncLog>()
            .eq(ErpSyncLog::getDocType, docType).eq(ErpSyncLog::getDocId, docId)
            .orderByDesc(ErpSyncLog::getId).last("limit 1"));
        if (syncLog == null) {
            syncLog = new ErpSyncLog();
            syncLog.setTenantId(tenantId);
            syncLog.setDocType(docType);
            syncLog.setDocId(docId);
            syncLog.setDocNo(docNo);
            syncLog.setRetryCount(0);
            syncLog.setCreateTime(LocalDateTime.now());
            syncLog.setStatus("pending");
            erpSyncLogMapper.insert(syncLog);
        }
        syncLog.setStatus("pending");
        syncLog.setRetryCount((syncLog.getRetryCount() == null ? 0 : syncLog.getRetryCount()) + 1);
        syncLog.setRequestPayload(toJson(payload));
        syncLog.setErrorMsg(null);
        syncLog.setUpdateTime(LocalDateTime.now());
        erpSyncLogMapper.updateById(syncLog);
        return syncLog;
    }

    private void endSuccess(ErpSyncLog syncLog, String erpDocNo) {
        syncLog.setStatus("success");
        syncLog.setErpDocNo(erpDocNo);
        syncLog.setResponsePayload("{\"erp_doc_no\":\"" + erpDocNo + "\"}");
        syncLog.setUpdateTime(LocalDateTime.now());
        erpSyncLogMapper.updateById(syncLog);
    }

    private void endError(ErpSyncLog syncLog, Exception e) {
        syncLog.setStatus("error");
        String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        syncLog.setErrorMsg(msg.length() > 1900 ? msg.substring(0, 1900) : msg);
        syncLog.setUpdateTime(LocalDateTime.now());
        erpSyncLogMapper.updateById(syncLog);
    }

    private String toJson(Object payload) {
        try {
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (Exception e) {
            return String.valueOf(payload);
        }
    }

    private void markSale(Long orderId, String status) {
        saleOrderMapper.update(null, new LambdaUpdateWrapper<SaleOrder>()
            .eq(SaleOrder::getId, orderId).set(SaleOrder::getErpSyncStatus, status));
    }

    private void markReturn(Long returnId, String status) {
        saleReturnOrderMapper.update(null, new LambdaUpdateWrapper<SaleReturnOrder>()
            .eq(SaleReturnOrder::getId, returnId).set(SaleReturnOrder::getErpSyncStatus, status));
    }
}

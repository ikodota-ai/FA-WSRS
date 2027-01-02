package org.dromara.fawrs.notify.event;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.notify.service.NotifyPersonalService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnCode;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnCodeMapper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderNotificationListener {

    private final NotifyPersonalService personalService;
    private final StaffCommissionRecordMapper commissionRecordMapper;
    private final SaleReturnCodeMapper returnCodeMapper;
    private final QrcodeCodeCycleMapper cycleMapper;
    private final SaleOrderMapper orderMapper;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSaleReported(SaleReportedEvent event) {
        if (event == null || event.salespersonId() == null) {
            return;
        }
        try {
            List<StaffCommissionRecord> commissions = TenantHelper.ignore(() ->
                commissionRecordMapper.selectList(new LambdaQueryWrapper<StaffCommissionRecord>()
                    .eq(StaffCommissionRecord::getOrderId, event.orderId())
                    .eq(StaffCommissionRecord::getSalespersonId, event.salespersonId())));
            int amountFen = commissions.stream()
                .map(StaffCommissionRecord::getAmountFen)
                .filter(value -> value != null)
                .mapToInt(Integer::intValue)
                .sum();
            String commission = amountFen > 0
                ? "；预计佣金 ¥" + yuan(amountFen) + "，以佣金台账为准"
                : "";
            String content = "销售单 " + event.orderNo() + " 已上报，共 "
                + event.totalQty() + " 件" + commission + "。";
            personalService.notifySalesperson(event.tenantId(), event.salespersonId(),
                event.salespersonName(), "sale_reported", "销售上报成功", content,
                String.valueOf(event.orderId()), "/pages/sale/detail?id=" + event.orderId());
        } catch (Exception e) {
            log.warn("[NOTIFY] 销售上报通知失败 order={}: {}", event.orderId(), e.getMessage());
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSaleReturned(SaleReturnedEvent event) {
        if (event == null || event.returnId() == null) {
            return;
        }
        try {
            Map<Long, String> recipients = returnRecipients(event);
            String content = "退货单 " + event.returnNo() + " 已受理，共 "
                + event.totalQty() + " 件；相关佣金如已产生，将按规则取消或追回，以佣金台账为准。";
            for (Map.Entry<Long, String> recipient : recipients.entrySet()) {
                personalService.notifySalesperson(event.tenantId(), recipient.getKey(),
                    recipient.getValue(), "sale_returned", "退货已受理", content,
                    String.valueOf(event.returnId()), "/pages/commission/index");
            }
        } catch (Exception e) {
            log.warn("[NOTIFY] 退货通知失败 return={}: {}", event.returnId(), e.getMessage());
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPayoutResult(CommissionPayoutResultEvent event) {
        if (event == null || event.payoutId() == null || event.salespersonId() == null) {
            return;
        }
        try {
            String amount = yuan(event.amountFen() == null ? 0 : event.amountFen());
            boolean success = "SUCCESS".equals(event.status());
            String title = success ? "佣金已付款" : "佣金付款失败";
            String content = success
                ? "付款单 " + event.payoutNo() + " 已付款，金额 ¥" + amount + "，请注意查收。"
                : "付款单 " + event.payoutNo() + " 付款失败，金额 ¥" + amount
                    + "，佣金已恢复为可结算或冻结状态，请以佣金台账为准。";
            personalService.notifySalesperson(event.tenantId(), event.salespersonId(),
                event.salespersonName(), "commission_payout_result", title, content,
                String.valueOf(event.payoutId()), "/pages/commission/index");
        } catch (Exception e) {
            log.warn("[NOTIFY] 佣金付款结果通知失败 payout={}: {}",
                event.payoutId(), e.getMessage());
        }
    }

    private Map<Long, String> returnRecipients(SaleReturnedEvent event) {
        Map<Long, String> recipients = new LinkedHashMap<>();
        List<StaffCommissionRecord> commissions = TenantHelper.ignore(() ->
            commissionRecordMapper.selectList(new LambdaQueryWrapper<StaffCommissionRecord>()
                .eq(StaffCommissionRecord::getReturnId, event.returnId())));
        for (StaffCommissionRecord commission : commissions) {
            addRecipient(recipients, commission.getSalespersonId(), commission.getSalespersonName());
        }
        if (!recipients.isEmpty()) {
            return recipients;
        }

        List<SaleReturnCode> codes = TenantHelper.ignore(() -> returnCodeMapper.selectList(
            new LambdaQueryWrapper<SaleReturnCode>()
                .eq(SaleReturnCode::getReturnId, event.returnId())));
        Set<Long> cycleIds = new LinkedHashSet<>();
        for (SaleReturnCode code : codes) {
            if (code.getCycleId() != null) {
                cycleIds.add(code.getCycleId());
            }
        }
        if (!cycleIds.isEmpty()) {
            List<QrcodeCodeCycle> cycles = TenantHelper.ignore(() ->
                cycleMapper.selectBatchIds(cycleIds));
            for (QrcodeCodeCycle cycle : cycles) {
                addRecipient(recipients, cycle.getReportSalespersonId(),
                    cycle.getReportOperatorName());
            }
        }
        if (recipients.isEmpty() && event.orderId() != null) {
            SaleOrder order = TenantHelper.ignore(() -> orderMapper.selectById(event.orderId()));
            if (order != null && StoreIdentities.STAFF.equals(order.getReportOperatorType())) {
                addRecipient(recipients, order.getReportOperatorId(), order.getReportOperatorName());
            }
        }
        return recipients;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onWarehouseShipException(WarehouseShipExceptionEvent event) {
        if (event == null || event.shipmentId() == null || event.operatorUserId() == null
            || event.exceptionCount() <= 0) {
            return;
        }
        try {
            String orderLabel = StringUtils.defaultIfBlank(event.externalOrderNo(),
                String.valueOf(event.mallOrderId()));
            String content = "商城订单 " + orderLabel + " 发货核验发现 "
                + event.exceptionCount() + " 件异常，发货单 " + event.shipmentNo()
                + "，请及时核对。";
            personalService.notifyEmployee(event.tenantId(), event.operatorUserId(),
                event.operatorName(), "warehouse_exception", "发货异常待处理", content,
                String.valueOf(event.shipmentId()), "/pages/warehouse/mall-orders");
        } catch (Exception e) {
            log.warn("[NOTIFY] 仓库异常通知失败 shipment={}: {}",
                event.shipmentId(), e.getMessage());
        }
    }

    private void addRecipient(Map<Long, String> recipients, Long staffId, String name) {
        if (staffId != null) {
            recipients.putIfAbsent(staffId, StringUtils.defaultIfBlank(name, "店员"));
        }
    }

    private String yuan(int fen) {
        return BigDecimal.valueOf(fen).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
            .setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

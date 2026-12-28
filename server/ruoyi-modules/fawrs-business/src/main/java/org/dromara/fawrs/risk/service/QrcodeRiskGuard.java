package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class QrcodeRiskGuard {

    private final QrcodeRiskAlertMapper alertMapper;

    public void assertClaimAllowed(QrcodeUniqueCode code, QrcodeCodeCycle cycle) {
        QrcodeRiskAlert codeAlert = openAlert(code.getTenantId(),
            QrcodeRiskAlert.TYPE_CODE, code.getId());
        if (codeAlert != null && RiskPolicy.actions(codeAlert.getActions())
            .contains(QrcodeRiskAlert.ACTION_FREEZE_CODE_CLAIM)) {
            throw new ServiceException("该商品因异常售后记录已暂停领奖，请联系门店或客服核实");
        }
        if (cycle == null || cycle.getReportSalespersonId() == null) {
            return;
        }
        QrcodeRiskAlert staffAlert = openAlert(code.getTenantId(),
            QrcodeRiskAlert.TYPE_STAFF, cycle.getReportSalespersonId());
        if (staffAlert == null || !RiskPolicy.actions(staffAlert.getActions())
            .contains(QrcodeRiskAlert.ACTION_BLOCK_NEW_CLAIMS)) {
            return;
        }
        if (cycle.getReportTime() != null && staffAlert.getCreateTime() != null
            && !cycle.getReportTime().isBefore(staffAlert.getCreateTime())) {
            throw new ServiceException("该销售单正在风险核实中，暂时无法领奖，请联系门店或客服");
        }
    }

    public boolean isCommissionFrozen(String tenantId, Long staffId, Long storeId) {
        if (staffId != null) {
            QrcodeRiskAlert staffAlert = openAlert(tenantId, QrcodeRiskAlert.TYPE_STAFF, staffId);
            if (staffAlert != null && RiskPolicy.actions(staffAlert.getActions())
                .contains(QrcodeRiskAlert.ACTION_FREEZE_STAFF_COMMISSION)) {
                return true;
            }
        }
        if (storeId != null) {
            QrcodeRiskAlert storeAlert = openAlert(tenantId, QrcodeRiskAlert.TYPE_STORE, storeId);
            return storeAlert != null && RiskPolicy.actions(storeAlert.getActions())
                .contains(QrcodeRiskAlert.ACTION_FREEZE_STAFF_COMMISSION);
        }
        return false;
    }

    private QrcodeRiskAlert openAlert(String tenantId, String type, Long targetId) {
        return alertMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskAlert>()
            .eq(QrcodeRiskAlert::getTenantId, tenantId)
            .eq(QrcodeRiskAlert::getType, type)
            .eq(QrcodeRiskAlert::getTargetId, targetId)
            .eq(QrcodeRiskAlert::getStatus, QrcodeRiskAlert.STATUS_OPEN)
            .last("limit 1"));
    }
}

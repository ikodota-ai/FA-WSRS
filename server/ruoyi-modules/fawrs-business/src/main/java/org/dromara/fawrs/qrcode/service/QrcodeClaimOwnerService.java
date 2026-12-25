package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimOwnerLog;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.dto.QrcodeClaimOwnerBody;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimOwnerLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class QrcodeClaimOwnerService {

    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodePaymentOrderMapper paymentOrderMapper;
    private final QrcodeClaimOwnerLogMapper ownerLogMapper;
    private final SalespersonMapper salespersonMapper;
    private final UserScopeService userScopeService;

    @Transactional(rollbackFor = Exception.class)
    public int reassign(QrcodeClaimOwnerBody body) {
        if (body == null || body.getClaimSalespersonId() == null) {
            throw new ServiceException("请选择领奖归属员工");
        }
        String reason = StringUtils.trim(body.getReason());
        if (StringUtils.isBlank(reason)) {
            throw new ServiceException("请填写补录或改派原因");
        }
        if (reason.length() > 255) {
            throw new ServiceException("改派原因不能超过255个字符");
        }
        boolean byIds = body.getCodeIds() != null && !body.getCodeIds().isEmpty();
        boolean byOrder = StringUtils.isNotBlank(body.getReportOrderNo());
        if (byIds == byOrder) {
            throw new ServiceException("codeIds 与 reportOrderNo 必须且只能提供一种");
        }

        List<Long> codeIds = byIds ? body.getCodeIds().stream().filter(Objects::nonNull).distinct().toList() : null;
        if (byIds && codeIds.isEmpty()) {
            throw new ServiceException("请选择溯源码");
        }
        if (codeIds != null && codeIds.size() > 1000) {
            throw new ServiceException("单批最多处理1000枚溯源码");
        }

        String tenantId = LoginHelper.getTenantId();
        LambdaQueryWrapper<QrcodeUniqueCode> query = new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getTenantId, tenantId)
            .last("for update");
        if (byIds) {
            query.in(QrcodeUniqueCode::getId, codeIds);
        } else {
            query.eq(QrcodeUniqueCode::getReportOrderNo, StringUtils.trim(body.getReportOrderNo()));
        }
        List<QrcodeUniqueCode> codes = codeMapper.selectList(query);
        if (codes.isEmpty()) {
            throw new ServiceException("没有找到可处理的溯源码");
        }
        if (byIds && codes.size() != codeIds.size()) {
            throw new ServiceException("部分溯源码不存在、不属于当前企业或已被删除，请刷新后重试");
        }

        Set<Long> storeIds = codes.stream().map(QrcodeUniqueCode::getReportStoreId)
            .filter(Objects::nonNull).collect(Collectors.toSet());
        if (storeIds.size() != 1) {
            throw new ServiceException("所选溯源码必须属于同一家已上报门店");
        }
        Long storeId = storeIds.iterator().next();
        Long merchantId = codes.get(0).getReportMerchantId();
        UserScope scope = userScopeService.current();
        userScopeService.checkStoreVisible(scope, merchantId, storeId);

        Salesperson target = salespersonMapper.selectById(body.getClaimSalespersonId());
        if (target == null || !StringUtils.equals(target.getTenantId(), tenantId)
            || !storeId.equals(target.getStoreId()) || !"0".equals(target.getStatus())) {
            throw new ServiceException("领奖归属员工不存在、已停用或不属于该门店");
        }

        Set<Long> lockedCodeIds = new HashSet<>();
        for (QrcodeUniqueCode code : codes) {
            if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
                throw new ServiceException("溯源码 " + code.getUniqueValue() + " 已领奖，不能改派");
            }
            if (StringUtils.isNotBlank(code.getClaimInflightNo())) {
                throw new ServiceException("溯源码 " + code.getUniqueValue() + " 支付处理中，不能改派");
            }
            if (code.getId() != null) {
                lockedCodeIds.add(code.getId());
            }
        }
        Long paymentCount = paymentOrderMapper.selectCount(new LambdaQueryWrapper<QrcodePaymentOrder>()
            .eq(QrcodePaymentOrder::getTenantId, tenantId)
            .in(QrcodePaymentOrder::getCodeId, lockedCodeIds));
        if (paymentCount != null && paymentCount > 0) {
            throw new ServiceException("所选溯源码已创建支付单，不能通过普通页面补录或改派");
        }

        LocalDateTime now = LocalDateTime.now();
        Long operatorId = LoginHelper.getUserId();
        String operatorName = LoginHelper.getUsername();
        String traceNo = UUID.randomUUID().toString().replace("-", "");
        codeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getTenantId, tenantId)
            .in(QrcodeUniqueCode::getId, lockedCodeIds)
            .set(QrcodeUniqueCode::getClaimSalespersonId, target.getId())
            .set(QrcodeUniqueCode::getClaimOwnerSource, "MANUAL_FIX")
            .set(QrcodeUniqueCode::getClaimOwnerAssignedBy, operatorId)
            .set(QrcodeUniqueCode::getClaimOwnerAssignedTime, now)
            .set(QrcodeUniqueCode::getUpdateTime, now));

        for (QrcodeUniqueCode code : codes) {
            QrcodeClaimOwnerLog log = new QrcodeClaimOwnerLog();
            log.setTenantId(tenantId);
            log.setCodeId(code.getId());
            log.setReportOrderNo(code.getReportOrderNo());
            log.setOldSalespersonId(code.getClaimSalespersonId());
            log.setNewSalespersonId(target.getId());
            log.setOwnerSource("MANUAL_FIX");
            log.setChangeReason(reason);
            log.setOperatorId(operatorId);
            log.setOperatorName(operatorName);
            log.setTraceNo(traceNo);
            log.setCreateTime(now);
            ownerLogMapper.insert(log);
        }
        return codes.size();
    }
}

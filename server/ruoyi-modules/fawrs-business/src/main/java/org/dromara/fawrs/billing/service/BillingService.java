package org.dromara.fawrs.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.billing.domain.BillingFlow;
import org.dromara.fawrs.billing.domain.TenantAccount;
import org.dromara.fawrs.billing.mapper.BillingFlowMapper;
import org.dromara.fawrs.billing.mapper.TenantAccountMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 计费核心：扣费/退回/充值入账（流水 + 余额快照单事务；幂等键唯一；行锁防并发超扣）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {

    private final TenantAccountMapper tenantAccountMapper;
    private final BillingFlowMapper billingFlowMapper;

    /**
     * 扣费结果
     *
     * @param balance    变动后余额
     * @param duplicated 是否幂等命中（同 requestId 重复调用）
     */
    public record ChargeResult(int balance, boolean duplicated) {
    }

    /**
     * 计费变动（参与调用方事务：业务单据与扣费同生共死）
     *
     * @param changeQty 变动件数（扣为负/增为正）
     */
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)
    public ChargeResult charge(String tenantId, String requestId, String bizType, String bizNo,
                               int changeQty, String operator, String remark) {
        // 计费是跨上下文基础设施（门店端/批发商/平台总后台/支付回调都会调）：
        // 查询均显式带 tenant_id 条件，忽略租户拦截器按"登录租户"追加的条件
        return TenantHelper.ignore(() -> doCharge(tenantId, requestId, bizType, bizNo, changeQty, operator, remark));
    }

    private ChargeResult doCharge(String tenantId, String requestId, String bizType, String bizNo,
                                  int changeQty, String operator, String remark) {
        // 1) 幂等：同 requestId 直接返回（重复提交/重复回调安全）
        BillingFlow exist = billingFlowMapper.selectOne(new LambdaQueryWrapper<BillingFlow>()
            .eq(BillingFlow::getTenantId, tenantId)
            .eq(BillingFlow::getRequestId, requestId));
        if (exist != null) {
            log.info("[BILLING] 幂等命中 tenant={} requestId={} balance={}", tenantId, requestId, exist.getBalanceAfter());
            return new ChargeResult(exist.getBalanceAfter(), true);
        }

        // 2) 开户（懒创建）+ 行锁
        ensureAccount(tenantId);
        TenantAccount account = tenantAccountMapper.selectForUpdate(tenantId);
        int newBalance = account.getBalance() + changeQty;

        // 3) 乐观锁更新余额 + 流水快照（同事务）
        int updated = tenantAccountMapper.updateBalance(tenantId, newBalance, account.getVersion());
        if (updated == 0) {
            throw new ServiceException("计费账户并发冲突，请重试");
        }
        BillingFlow flow = new BillingFlow();
        flow.setTenantId(tenantId);
        flow.setRequestId(requestId);
        flow.setBizType(bizType);
        flow.setBizNo(bizNo);
        flow.setChangeQty(changeQty);
        flow.setBalanceAfter(newBalance);
        flow.setOperator(operator);
        flow.setRemark(remark);
        flow.setCreateTime(LocalDateTime.now());
        billingFlowMapper.insert(flow);
        log.info("[BILLING] {} tenant={} qty={} balance={} biz={}", bizType, tenantId, changeQty, newBalance, bizNo);
        return new ChargeResult(newBalance, false);
    }

    /**
     * 查询余额（无账户返回 0）
     */
    public int balance(String tenantId) {
        return TenantHelper.ignore(() -> {
            TenantAccount account = tenantAccountMapper.selectOne(new LambdaQueryWrapper<TenantAccount>()
                .eq(TenantAccount::getTenantId, tenantId));
            return account == null ? 0 : account.getBalance();
        });
    }

    /**
     * 对账：流水合计应等于当前余额（测试与运营核对用）
     */
    public boolean reconcile(String tenantId) {
        return TenantHelper.ignore(() -> {
            List<BillingFlow> flows = billingFlowMapper.selectList(new LambdaQueryWrapper<BillingFlow>()
                .eq(BillingFlow::getTenantId, tenantId));
            int sum = flows.stream().mapToInt(BillingFlow::getChangeQty).sum();
            return sum == balance(tenantId);
        });
    }

    /**
     * 开户（幂等；唯一索引兜底并发）
     */
    public void ensureAccount(String tenantId) {
        TenantHelper.ignore(() -> doEnsureAccount(tenantId));
    }

    private void doEnsureAccount(String tenantId) {
        // 先查后插：避免并发下重复 INSERT 的唯一键间隙锁与 SELECT FOR UPDATE 形成死锁
        Long count = tenantAccountMapper.selectCount(new LambdaQueryWrapper<TenantAccount>()
            .eq(TenantAccount::getTenantId, tenantId));
        if (count != null && count > 0) {
            return;
        }
        TenantAccount account = new TenantAccount();
        account.setTenantId(tenantId);
        account.setBalance(0);
        account.setVersion(0);
        account.setCreateTime(LocalDateTime.now());
        try {
            tenantAccountMapper.insert(account);
        } catch (DuplicateKeyException e) {
            // 并发开户：已存在则忽略
        }
    }
}

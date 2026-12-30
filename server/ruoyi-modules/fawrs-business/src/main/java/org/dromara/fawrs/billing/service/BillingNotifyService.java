package org.dromara.fawrs.billing.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.service.NotifyService;
import org.dromara.fawrs.notify.service.NotifySceneService;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 计费提醒触发器（事务提交后异步；场景判定后委托 NotifyService 投递留痕）
 * 场景：余额 < 0 → 欠费 arrears；0 ≤ 余额 ≤ 阈值 → 余额不足 low_balance；充值到账 → recharge_success
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillingNotifyService {

    private final BillingService billingService;
    private final BillingParamService billingParamService;
    private final NotifyService notifyService;
    private final NotifySceneService notifySceneService;

    /**
     * 扣费后检查余额并触发提醒（afterCommit 注册，避免异步线程读不到未提交数据）
     */
    public void notifyLowBalanceAfterCommit(String tenantId) {
        registerAfterCommit(() -> notifyLowBalanceAsync(tenantId));
    }

    /**
     * 充值到账后触发充值成功提醒（afterCommit 注册）
     */
    public void notifyRechargeSuccessAfterCommit(String tenantId, String packageName, int qty) {
        registerAfterCommit(() -> notifyRechargeSuccessAsync(tenantId, packageName, qty));
    }

    private void registerAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /**
     * 余额 < 0 → 欠费；余额 ≤ 阈值 → 余额不足
     */
    @Async
    public void notifyLowBalanceAsync(String tenantId) {
        TenantHelper.ignore(() -> {
            try {
                BillingParamService.EffectiveParams params = billingParamService.resolve(tenantId);
                int balance = billingService.balance(tenantId);
                Map<String, String> vars = new LinkedHashMap<>();
                vars.put("balance", String.valueOf(balance));
                vars.put("threshold", String.valueOf(params.alertThreshold()));
                if (balance < 0) {
                    send(tenantId, NotifyLog.SCENE_ARREARS, vars);
                    log.info("[BILLING-NOTIFY] 欠费提醒已触发 tenant={} balance={}", tenantId, balance);
                } else if (balance <= params.alertThreshold()) {
                    send(tenantId, NotifyLog.SCENE_LOW_BALANCE, vars);
                    log.info("[BILLING-NOTIFY] 余额不足提醒已触发 tenant={} balance={} threshold={}", tenantId, balance, params.alertThreshold());
                }
            } catch (Exception e) {
                log.error("[BILLING-NOTIFY] 余额提醒失败 tenant={} : {}", tenantId, e.getMessage());
            }
        });
    }

    /**
     * 充值成功提醒（含在线/手动/厂家代付到账）
     */
    @Async
    public void notifyRechargeSuccessAsync(String tenantId, String packageName, int qty) {
        TenantHelper.ignore(() -> {
            try {
                int balance = billingService.balance(tenantId);
                Map<String, String> vars = new LinkedHashMap<>();
                vars.put("packageName", packageName);
                vars.put("qty", String.valueOf(qty));
                vars.put("balance", String.valueOf(balance));
                send(tenantId, NotifyLog.SCENE_RECHARGE_SUCCESS, vars);
                log.info("[BILLING-NOTIFY] 充值成功提醒已触发 tenant={} qty={} balance={}", tenantId, qty, balance);
            } catch (Exception e) {
                log.error("[BILLING-NOTIFY] 充值提醒失败 tenant={} : {}", tenantId, e.getMessage());
            }
        });
    }

    private void send(String tenantId, String scene, Map<String, String> vars) {
        if (!notifySceneService.sendConfigured(tenantId, scene, vars)) {
            notifyService.send(tenantId, scene, vars);
        }
    }
}

package org.dromara.fawrs.notify.catalog;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Component
public class NotifySceneCatalog {

    private static final String IN_APP = "IN_APP";
    private static final String MP_SUBSCRIBE = "MP_SUBSCRIBE";
    private static final String WECHAT_MP = "WECHAT_MP";
    private static final String SMS = "SMS";
    private static final String WECOM = "WECOM";
    private static final String WECOM_BOT = "WECOM_BOT";

    private static final List<String> TENANT_CHANNELS =
        List.of(IN_APP, WECOM, WECOM_BOT, WECHAT_MP, SMS, MP_SUBSCRIBE);
    private static final List<String> PERSONAL_CHANNELS = List.of(IN_APP, MP_SUBSCRIBE);
    private static final List<String> MERCHANT_STORE_CHANNELS =
        List.of(IN_APP, MP_SUBSCRIBE, WECHAT_MP, SMS);
    private static final Map<String, Set<String>> SELF_PRINCIPALS = Map.of(
        "sale_reported", Set.of(NotifyPrincipal.SALESPERSON),
        "sale_returned", Set.of(NotifyPrincipal.SALESPERSON),
        "commission_daily", Set.of(NotifyPrincipal.SALESPERSON),
        "commission_payout_result", Set.of(NotifyPrincipal.SALESPERSON),
        "warehouse_task_digest", Set.of(NotifyPrincipal.SYS_USER),
        "warehouse_exception", Set.of(NotifyPrincipal.SYS_USER)
    );

    private final List<NotifySceneDefinition> scenes = List.of(
        active("low_balance", "余额不足", "企业件数余额低于提醒阈值时通知企业财务或管理员",
            "企业财务/管理员", "TENANT", "REALTIME"),
        active("arrears", "欠费提醒", "企业余额转为欠费时通知企业财务或管理员",
            "企业财务/管理员", "TENANT", "REALTIME"),
        active("recharge_success", "充值成功", "企业充值或续费到账后通知企业财务或管理员",
            "企业财务/管理员", "TENANT", "REALTIME"),
        active("risk_alert", "售后风险预警", "退货、解冻和风险升级事件通知企业风控负责人及企微群",
            "企业风控负责人/企微群", "TENANT", "REALTIME"),

        activePersonal("sale_reported", "销售上报结果", "本单已上报及预计佣金信息，按订单合并提醒",
            "上报店员/领奖归属店员", "SELF", "PERSONAL", "REALTIME", 1),
        activePersonal("sale_returned", "退货与佣金追回", "退货或作废影响本人佣金时提醒",
            "原上报店员/佣金所属店员", "SELF", "PERSONAL", "REALTIME", 1),
        planned("commission_daily", "个人佣金日报", "每日新增预计佣金、退货追回和净变动；零变动不发送",
            "店员本人", "SELF", "PERSONAL", "DAILY", 1),
        activePersonal("commission_payout_result", "佣金付款结果", "本人佣金付款成功、失败或需要核对时提醒",
            "佣金所属店员", "SELF", "PERSONAL", "REALTIME", 1),

        planned("sales_daily_merchant", "商家经营日报", "本商家及旗下门店的销售、退货和吊牌价金额汇总",
            "商家账号及商家选择的门店", "MERCHANT", "MERCHANT", "DAILY", 1),
        planned("sales_daily_store", "门店经营日报", "本门店销售、退货、净件数和吊牌价金额汇总",
            "门店账号", "STORE", "STORE", "DAILY", 1),

        planned("claim_payment_exception", "领奖发放异常", "顾客红包或商家转账失败、结果未知和对账差异摘要",
            "企业财务/领奖运维", "TENANT", "TENANT", "REALTIME", 1),
        planned("payout_exception", "佣金转账异常", "店员佣金转账失败、结果未知或对账差异提醒",
            "企业财务/佣金管理员", "TENANT", "TENANT", "REALTIME", 1),
        planned("mall_import_result", "商城导入结果", "大批量商城订单导入完成、跳过行和失败原因摘要",
            "导入操作人/企业运营订阅者", "TENANT", "TENANT", "REALTIME", 1),
        planned("wechat_integration_exception", "微信集成异常", "小程序授权失效、企微凭证或客户联系接口异常",
            "企业管理员", "TENANT", "TENANT", "REALTIME", 1),
        planned("tenant_expiring", "企业服务即将到期", "企业套餐或服务期限即将到期提醒；接入核验前不可配置",
            "企业管理员/财务", "TENANT", "TENANT", "DAILY", 1),
        planned("tenant_expired", "企业服务已到期", "企业服务到期或停用提醒；接入核验前不可配置",
            "企业管理员/财务", "TENANT", "TENANT", "DAILY", 1),

        planned("sales_daily_tenant", "供应商经营日报", "授权范围内销售、退货、净件数、吊牌价金额和商家排行",
            "企业运营管理者", "TENANT", "TENANT", "DAILY", 2),
        planned("sales_weekly_merchant", "商家经营周报", "本商家及旗下门店周度经营汇总",
            "商家账号", "MERCHANT", "MERCHANT", "WEEKLY", 2),
        planned("sales_weekly_store", "门店经营周报", "本门店周度经营汇总",
            "门店账号", "STORE", "STORE", "WEEKLY", 2),
        planned("warehouse_task_digest", "仓库待办摘要", "待发货、待退货、异常授权和积压订单摘要",
            "仓库负责人/仓库员工本人", "SELF", "PERSONAL", "DAILY", 2),
        activePersonal("warehouse_exception", "仓库作业异常", "商城发货出现错 SKU、超量等异常时通知当前操作仓管",
            "仓库负责人/作业员工本人", "SELF", "PERSONAL", "REALTIME", 2),
        planned("qrcode_batch_result", "溯源码批次结果", "大批生码、导入和标签包生成完成或失败通知",
            "企业运营/批次操作人", "TENANT", "TENANT", "REALTIME", 2),
        planned("prize_pool_exhausted", "奖项库存提醒", "奖项耗尽、保底奖耗尽或活动即将结束",
            "企业活动运营", "TENANT", "TENANT", "REALTIME", 2),
        planned("activity_daily", "活动运营日报", "扫码、上报、领奖、发放失败和预算消耗日报",
            "企业活动运营/财务", "TENANT", "TENANT", "DAILY", 2)
    );

    public List<NotifySceneDefinition> all() {
        return scenes;
    }

    public List<NotifySceneDefinition> forOwner(String ownerScope) {
        return scenes.stream().filter(scene -> scene.ownerScope().equals(ownerScope)).toList();
    }

    public boolean supportsPrincipal(NotifySceneDefinition definition, String principalType) {
        if (!NotifyOwnerScope.SELF.equals(definition.ownerScope())) {
            return true;
        }
        return SELF_PRINCIPALS.getOrDefault(definition.scene(), Set.of()).contains(principalType);
    }

    public Optional<NotifySceneDefinition> find(String scene) {
        return scenes.stream().filter(item -> item.scene().equals(scene)).findFirst();
    }

    public NotifySceneDefinition requireConfigurable(String scene, String ownerScope) {
        NotifySceneDefinition definition = requireConfigurable(scene);
        if (!definition.ownerScope().equals(ownerScope)) {
            throw new ServiceException("该场景不属于当前配置层级", 403);
        }
        return definition;
    }

    public NotifySceneDefinition requireConfigurable(String scene) {
        NotifySceneDefinition definition = find(scene)
            .orElseThrow(() -> new ServiceException("通知场景不存在", 400));
        if (!definition.configurable()) {
            throw new ServiceException("该场景尚未接入，暂不能设置", 400);
        }
        return definition;
    }

    private static NotifySceneDefinition active(String scene, String name, String description,
                                                String recipientStrategy, String dataScope,
                                                String frequency) {
        return new NotifySceneDefinition(scene, name, description, NotifyOwnerScope.TENANT,
            recipientStrategy, dataScope, List.of(IN_APP), TENANT_CHANNELS, frequency,
            1, true, true);
    }

    private static NotifySceneDefinition planned(String scene, String name, String description,
                                                 String recipientStrategy, String ownerScope,
                                                 String dataScope, String frequency, int phase) {
        List<String> channels = switch (ownerScope) {
            case NotifyOwnerScope.SELF -> PERSONAL_CHANNELS;
            case NotifyOwnerScope.MERCHANT, NotifyOwnerScope.STORE -> MERCHANT_STORE_CHANNELS;
            default -> TENANT_CHANNELS;
        };
        return new NotifySceneDefinition(scene, name, description, ownerScope,
            recipientStrategy, dataScope, List.of(IN_APP), channels, frequency,
            phase, true, false);
    }

    private static NotifySceneDefinition activePersonal(String scene, String name, String description,
                                                        String recipientStrategy, String ownerScope,
                                                        String dataScope, String frequency, int phase) {
        return new NotifySceneDefinition(scene, name, description, ownerScope,
            recipientStrategy, dataScope, List.of(IN_APP), PERSONAL_CHANNELS, frequency,
            phase, true, true);
    }
}

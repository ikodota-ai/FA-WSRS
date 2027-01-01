package org.dromara.fawrs.billing.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.billing.domain.BillingFlow;
import org.dromara.fawrs.billing.domain.PayOrder;
import org.dromara.fawrs.billing.domain.RechargePackage;
import org.dromara.fawrs.billing.mapper.BillingFlowMapper;
import org.dromara.fawrs.billing.mapper.PayOrderMapper;
import org.dromara.fawrs.billing.mapper.RechargePackageMapper;
import org.dromara.fawrs.integration.pay.PayService;
import org.dromara.fawrs.subscription.ServiceRenewalOrderService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 充值链路：档位 → 支付单（Native 扫码）→ 回调验签 → 幂等到账（买+送件数）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RechargeService {

    private final RechargePackageMapper rechargePackageMapper;
    private final PayOrderMapper payOrderMapper;
    private final BillingFlowMapper billingFlowMapper;
    private final BillingService billingService;
    private final PayService payService;
    private final BillingNotifyService billingNotifyService;
    private final ServiceRenewalOrderService serviceRenewalOrderService;

    /**
     * 上架档位（批发商充值页/续费 H5）
     */
    public List<RechargePackage> onShelfPackages() {
        return rechargePackageMapper.selectList(new LambdaQueryWrapper<RechargePackage>()
            .eq(RechargePackage::getStatus, "0")
            .orderByAsc(RechargePackage::getSort));
    }

    /**
     * 创建支付单（返回 code_url 供前端生成二维码）
     */
    @Transactional(rollbackFor = Exception.class)
    public PayOrder createPayOrder(String tenantId, Long packageId, String payerType) {
        RechargePackage pkg = rechargePackageMapper.selectById(packageId);
        if (pkg == null || !"0".equals(pkg.getStatus())) {
            throw new ServiceException("充值档位不存在或已下架");
        }
        PayOrder order = new PayOrder();
        order.setTenantId(tenantId);
        order.setOrderNo("PO" + IdUtil.getSnowflakeNextIdStr());
        order.setPackageId(pkg.getId());
        order.setPackageName(pkg.getName());
        order.setBuyQty(pkg.getBuyQty());
        order.setGiftQty(pkg.getGiftQty());
        order.setAmount(pkg.getPrice().multiply(java.math.BigDecimal.valueOf(100))
            .setScale(0, java.math.RoundingMode.HALF_UP).intValueExact());
        order.setPayerType(payerType);
        order.setStatus("pending");
        order.setCreateTime(LocalDateTime.now());
        payOrderMapper.insert(order);

        String codeUrl = payService.createRechargeOrder(tenantId, order.getOrderNo(), pkg.getPrice(),
            "博翔零售-件数充值-" + pkg.getName(), null);
        order.setCodeUrl(codeUrl);
        payOrderMapper.updateById(order);
        return order;
    }

    /**
     * 支付到账（验签后调用；微信单号唯一 + 状态机双重幂等）
     */
    @Transactional(rollbackFor = Exception.class)
    public PayOrder creditPaid(String outTradeNo, String transactionId, int amountTotal) {
        // 回调/厂家代付等跨租户上下文：按单号定位，绕开登录租户拦截（单号全局唯一）
        return TenantHelper.ignore(() -> doCreditPaid(outTradeNo, transactionId, amountTotal));
    }

    private PayOrder doCreditPaid(String outTradeNo, String transactionId, int amountTotal) {
        PayOrder order = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrder>()
            .eq(PayOrder::getOrderNo, outTradeNo));
        if (order == null) {
            throw new ServiceException("支付单不存在：" + outTradeNo, 404);
        }
        if ("paid".equals(order.getStatus())) {
            log.info("[RECHARGE] 重复回调幂等 orderNo={} txn={}", outTradeNo, transactionId);
            return order;
        }
        if (amountTotal > 0 && amountTotal != order.getAmount()) {
            throw new ServiceException("支付金额不符（实付 " + amountTotal + " 分，应付 " + order.getAmount() + " 分）");
        }
        order.setStatus("paid");
        order.setTransactionId(transactionId);
        order.setPaidTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        try {
            payOrderMapper.updateById(order);
        } catch (DuplicateKeyException e) {
            // transaction_id 唯一：另一回调已入账
            log.info("[RECHARGE] 微信单号唯一冲突，按幂等处理 txn={}", transactionId);
            return order;
        }

        if ("SERVICE_RENEW".equals(order.getOrderType())) {
            serviceRenewalOrderService.creditPaid(order);
            log.info("[SERVICE-RENEW] 到账 orderNo={} tenant={} months={}", outTradeNo,
                order.getTenantId(), order.getServiceMonths());
            return order;
        }

        // 到账：买 + 送件数（幂等键 recharge:{orderNo}）
        String bizType = BillingFlow.BIZ_RECHARGE_ONLINE;
        billingService.charge(order.getTenantId(), "recharge:" + order.getOrderNo(), bizType,
            order.getOrderNo(), order.getBuyQty() + order.getGiftQty(), null,
            "充值到账（" + order.getPackageName() + "：买" + order.getBuyQty() + "送" + order.getGiftQty() + "）");
        log.info("[RECHARGE] 到账 orderNo={} tenant={} qty={}", outTradeNo, order.getTenantId(),
            order.getBuyQty() + order.getGiftQty());
        billingNotifyService.notifyRechargeSuccessAfterCommit(order.getTenantId(), order.getPackageName(),
            order.getBuyQty() + order.getGiftQty());
        return order;
    }

    /**
     * 支付单状态（前端轮询；pending 时顺带查通道）
     */
    public PayOrder queryOrder(String tenantId, String orderNo) {
        PayOrder order = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrder>()
            .eq(PayOrder::getTenantId, tenantId)
            .eq(PayOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new ServiceException("支付单不存在", 404);
        }
        if ("pending".equals(order.getStatus()) && "paid".equals(payService.queryOrderStatus(orderNo))) {
            order = creditPaid(orderNo, "QUERY-" + orderNo, 0);
        }
        return order;
    }

    /**
     * 本租户支付单分页（充值记录）
     */
    public TableDataInfo<PayOrder> pageForTenant(String tenantId, PageQuery pageQuery) {
        Page<PayOrder> page = payOrderMapper.selectPage(pageQuery.build(),
            new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getTenantId, tenantId)
                .orderByDesc(PayOrder::getId));
        return TableDataInfo.build(page);
    }

    /**
     * 本租户计费流水分页
     */
    public TableDataInfo<BillingFlow> pageFlows(String tenantId, String bizType, PageQuery pageQuery) {
        Page<BillingFlow> page = billingFlowMapper.selectPage(pageQuery.build(),
            new LambdaQueryWrapper<BillingFlow>()
                .eq(BillingFlow::getTenantId, tenantId)
                .eq(org.dromara.common.core.utils.StringUtils.isNotBlank(bizType), BillingFlow::getBizType, bizType)
                .orderByDesc(BillingFlow::getId));
        return TableDataInfo.build(page);
    }
}

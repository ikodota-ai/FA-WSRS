package org.dromara.fawrs.qrcode.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodePrize;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.wechatopen.domain.TenantBrand;
import org.dromara.fawrs.wechatopen.mapper.TenantBrandMapper;

import org.springframework.stereotype.Service;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 领奖落地 H5 服务（PRD §18.7，匿名端点）：
 * 落地页（验签+状态文案+溯源展示+引导加企微）→ Mock 企微绑定（加企微回调/欢迎语推链接）→
 * 领奖页（企微 OAuth 模拟 uid）→ 领取（四重校验+企微绑定前置+金额计算+预算原子扣减+原子翻码+claim_log）。
 * Mock 先行契约先行：发放通道 channel=mock；真实企微/微信支付凭证 11.6 接入。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QrcodeLandingService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
    private final QrcodeScanLogMapper scanLogMapper;
    private final QrcodeClaimLogMapper claimLogMapper;
    private final QrcodeWeworkBindMapper weworkBindMapper;
    private final QrcodeActivityMapper activityMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final MerchantMapper merchantMapper;
    private final StoreMapper storeMapper;
    private final TenantBrandMapper tenantBrandMapper;
    private final QrcodeSignService signService;
    private final TenantWeworkConfigService weworkConfigService;
    private final QrcodeContactWayService contactWayService;
    private final QrcodeClaimTicketService claimTicketService;
    private final QrcodePaymentService paymentService;
    private final QrcodeClaimOrderService claimOrderService;
    private final QrcodeSkuService skuService;
    private final SaleOrderQrcodeMapper orderQrcodeMapper;
    private final QrcodePrizeService prizeService;

    // ---------- 落地页 ----------

    /**
     * 落地页：验签 → 状态文案 → 溯源展示 → 引导加企微（仅已上报且活动在领奖窗内）
     */
    public LandingModel landing(String c, String s, String ip, String ua) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            record(code, c, "签名非法或码不存在", "anonymous", null, ip, ua, QrcodeScanLog.RESULT_ABNORMAL);
            return LandingModel.of("error", QrcodeScanService.MSG_INVALID, "请通过商品包装上的正规二维码访问", List.of(),
                LandingModel.Brand.fallback());
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            LandingModel.Brand brand = brandOf(code.getTenantId());
            QrcodeActivity activity = activityMapper.selectById(code.getActivityId());
            // 首次查询提示（本次留痕前的正常查询次数）
            long visits = scanLogMapper.selectCount(new LambdaQueryWrapper<QrcodeScanLog>()
                .eq(QrcodeScanLog::getCodeId, code.getId())
                .eq(QrcodeScanLog::getScene, QrcodeScanLog.SCENE_CLAIM)
                .eq(QrcodeScanLog::getResult, QrcodeScanLog.RESULT_NORMAL));
            record(code, c, null, "anonymous", null, ip, ua, QrcodeScanLog.RESULT_NORMAL);
            List<String> trace = traceLines(code, activity, visits);

            if (!QrcodeActivity.claimEnabled(activity)) {
                return LandingModel.of("ok", "正品溯源验证通过", "该活动未开启现金奖励，仅提供商品溯源信息",
                    trace, brand);
            }
            if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
                String when = code.getClaimTime() == null ? "" : TIME_FMT.format(code.getClaimTime());
                return LandingModel.of("warn", "该奖励已于 " + when + " 领取", "谨防假冒/重复使用", trace, brand);
            }
            if (!QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
                return LandingModel.of("warn", "该商品尚未完成销售登记", "暂不能领取奖励，请在购买门店完成销售登记后再扫码",
                    trace, brand);
            }
            LandingModel processing = processingModel(code, trace, brand);
            if (processing != null) {
                return processing;
            }
            String windowReject = windowReject(activity);
            if (windowReject != null) {
                return LandingModel.of("warn", windowReject, "敬请关注「" + activity.getName() + "」", trace, brand);
            }
            TenantWeworkConfig wework = weworkConfigService.getByTenant(code.getTenantId());
            if (wework != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(wework.getProvider())) {
                try {
                    QrcodeContactWayService.ContactQr contactQr = contactWayService.createOrReuse(code);
                    return LandingModel.of("ok", "正品溯源验证通过", "添加企业微信领取现金奖励", trace, brand)
                        .withContactQr(contactQr.qrUrl());
                } catch (Exception e) {
                    log.warn("[活码领奖] 创建临时联系我二维码失败 uniqueValue={} err={}",
                        code.getUniqueValue(), e.getMessage());
                    return LandingModel.of("warn", "暂时无法打开加微二维码", "请稍后重试或联系购买门店", trace, brand);
                }
            }
            LandingModel model = LandingModel.of("ok", "正品溯源验证通过", "添加企业微信领取现金奖励", trace, brand);
            return model.withAction("/fawrs/qrcode/wework/mock-add?c=" + c + "&s=" + s,
                "添加企业微信领奖励（演示）", false, List.of());
        });
    }

    // ---------- Mock 企微链路 ----------

    /**
     * Mock 加企微回调：生成模拟 external_userid 绑定唯一码，返回欢迎语领奖链接（/fawrs/qrcode/claim）
     */
    public String mockBind(String c, String s) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            throw new IllegalArgumentException(QrcodeScanService.MSG_INVALID);
        }
        QrcodeActivity activity = TenantHelper.dynamic(code.getTenantId(),
            () -> activityMapper.selectById(code.getActivityId()));
        if (!QrcodeActivity.claimEnabled(activity)) {
            throw new IllegalArgumentException("该活动未开启领奖");
        }
        if (!QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
            throw new IllegalArgumentException("该商品尚未完成销售登记，暂不能领取奖励");
        }
        TenantWeworkConfig config = weworkConfigService.getByTenant(code.getTenantId());
        if (config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())) {
            throw new IllegalArgumentException("当前为企业微信正式通道，不可使用演示加微");
        }
        String uid = "wmock" + RandomUtil.randomString(8).toLowerCase();
        TenantHelper.dynamic(code.getTenantId(), () -> {
            QrcodeWeworkBind bind = new QrcodeWeworkBind();
            bind.setTenantId(code.getTenantId());
            bind.setCodeId(code.getId());
            bind.setUniqueValue(code.getUniqueValue());
            bind.setExternalUserid(uid);
            bind.setCreateTime(LocalDateTime.now());
            weworkBindMapper.insert(bind);
        });
        return "/fawrs/qrcode/claim?c=" + c + "&s=" + s + "&uid=" + uid;
    }

    // ---------- 企微 OAuth 旧入口（不再自动绑定） ----------

    public LandingModel oauthCallback(String oauthCode, String state, String ip, String ua) {
        return LandingModel.of("warn", "请先添加企业微信", "请从添加企业微信后的欢迎语链接进入领奖页",
            List.of(), LandingModel.Brand.fallback());
    }

    // ---------- 领奖页与领取 ----------

    /**
     * 领奖页（uid 模拟企微 OAuth external_userid）：预检展示，可领则给领取按钮
     */
    public LandingModel claimPage(String c, String s, String uid, String ip, String ua) {
        return renderClaimPage(c, s, uid, false, ip, ua);
    }

    private LandingModel renderClaimPage(String c, String s, String uid, boolean ticketAccess,
                                         String ip, String ua) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            record(code, c, "签名非法或码不存在", "wework", mask(uid), ip, ua, QrcodeScanLog.RESULT_ABNORMAL);
            return LandingModel.of("error", QrcodeScanService.MSG_INVALID, null, List.of(), LandingModel.Brand.fallback());
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            LandingModel.Brand brand = brandOf(code.getTenantId());
            QrcodeActivity activity = activityMapper.selectById(code.getActivityId());
            record(code, c, null, "wework", mask(uid), ip, ua, QrcodeScanLog.RESULT_NORMAL);
            List<String> trace = traceLines(code, activity, 0);
            TenantWeworkConfig config = weworkConfigService.getByTenant(code.getTenantId());
            if (!ticketAccess && config != null
                && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())) {
                return LandingModel.of("warn", "请先添加企业微信", "请从欢迎语中的领取链接进入领奖页", trace, brand);
            }
            if (QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
                LandingModel processing = processingModel(code, trace, brand);
                if (processing != null) {
                    return processing;
                }
            }
            String reject = preCheck(code, activity, uid);
            if (reject != null) {
                return LandingModel.of("warn", reject, null, trace, brand);
            }
            String amountText = amountPreview(activity);
            LandingModel model = LandingModel.of("ok", "恭喜获得现金红包 " + amountText,
                "点击下方按钮领取，红包将发放到您的企业微信", trace, brand);
            return model.withAction("/fawrs/qrcode/claim/do", "立即领取", true,
                List.of(new String[]{"c", c}, new String[]{"s", s}, new String[]{"uid", uid}));
        });
    }

    public LandingModel ticketPage(String token, String ip, String ua) {
        QrcodeClaimTicket ticket;
        try {
            ticket = claimTicketService.parse(token);
        } catch (Exception e) {
            return LandingModel.of("error", "领取链接无效或已过期", "请重新添加企业微信，从最新欢迎语进入",
                List.of(), LandingModel.Brand.fallback());
        }
        QrcodeUniqueCode code = claimTicketService.codeByIdGlobal(ticket.codeId());
        if (code == null) {
            return LandingModel.of("error", "溯源码不存在", null, List.of(), LandingModel.Brand.fallback());
        }
        QrcodeWeworkBind bind = TenantHelper.dynamic(code.getTenantId(),
            () -> weworkBindMapper.selectById(ticket.bindId()));
        if (bind == null) {
            return LandingModel.of("error", "企微绑定关系不存在", "请重新添加企业微信", List.of(),
                LandingModel.Brand.fallback());
        }
        String sign = signService.sign(code.getTenantId(), code.getUniqueValue(), code.getActivityId());
        LandingModel model = renderClaimPage(code.getUniqueValue(), sign, bind.getExternalUserid(), true, ip, ua);
        if (model.actionUrl() != null && "/fawrs/qrcode/claim/do".equals(model.actionUrl())) {
            return model.withAction(model.actionUrl(), "确认领取", true,
                List.<String[]>of(new String[]{"token", token}));
        }
        return model;
    }

    public LandingModel doClaim(String c, String s, String uid, String token, String ip, String ua) {
        QrcodeUniqueCode code = null;
        LandingModel result;
        if (StringUtils.isNotBlank(token)) {
            try {
                QrcodeClaimTicket ticket = claimTicketService.parse(token);
                code = claimTicketService.codeByIdGlobal(ticket.codeId());
            } catch (Exception e) {
                return paymentService.claimByTicket(token, ip, ua);
            }
            result = paymentService.claimByTicket(token, ip, ua);
        } else {
            code = findGlobal(c);
            if (code != null && signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
                TenantWeworkConfig config = weworkConfigService.getByTenant(code.getTenantId());
                if (config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())) {
                    return LandingModel.of("warn", "请使用欢迎语中的领取凭证", "请先添加企业微信，再从欢迎语链接进入",
                        List.of(), LandingModel.Brand.fallback());
                }
            }
            result = paymentService.claimLegacy(c, s, uid, ip, ua);
        }
        if (code == null) {
            return result;
        }
        QrcodeUniqueCode traceCode = code;
        return TenantHelper.dynamic(traceCode.getTenantId(), () -> {
            LandingModel.Brand brand = brandOf(traceCode.getTenantId());
            QrcodeActivity activity = activityMapper.selectById(traceCode.getActivityId());
            List<String> trace = traceLines(uniqueCodeMapper.selectById(traceCode.getId()), activity, 0);
            return new LandingModel(result.theme(), result.title(), result.detail(), trace,
                brand.name(), brand.logo(), brand.color(), result.actionUrl(), result.actionText(),
                result.actionPost(), result.actionHidden(), result.contactQrUrl());
        });
    }

    /**
     * 发放异常独立留痕（doClaim 事务已回滚：码仍已上报、预算未扣；新事务插失败 claim_log）
     */
    public void recordSendFail(String c, String uid, String reason) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null) {
            return;
        }
        TenantHelper.dynamic(code.getTenantId(), () -> {
            QrcodeClaimLog fail = claimLog(code, activityMapper.selectById(code.getActivityId()), uid, null,
                QrcodeClaimLog.STATUS_FAIL, "发放失败：" + reason);
            claimLogMapper.insert(fail);
        });
    }

    /** 发放异常（触发 doClaim 事务回滚） */
    public static class RedpackSendException extends RuntimeException {
        public RedpackSendException(String message) {
            super(message);
        }
    }

    // ---------- 内部 ----------

    /** 预检（不变异）：企微绑定前置 + 四重校验；返回拒绝文案，null=可领 */
    private String preCheck(QrcodeUniqueCode code, QrcodeActivity activity, String uid) {
        Long bound = weworkBindMapper.selectCount(new LambdaQueryWrapper<QrcodeWeworkBind>()
            .eq(QrcodeWeworkBind::getCodeId, code.getId())
            .eq(QrcodeWeworkBind::getExternalUserid, uid));
        if (bound == null || bound == 0) {
            return "请先添加企业微信再领取奖励";
        }
        if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
            String when = code.getClaimTime() == null ? "" : TIME_FMT.format(code.getClaimTime());
            return "该奖励已于 " + when + " 领取，谨防假冒";
        }
        if (!QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
            return "该商品尚未完成销售登记，暂不能领取奖励";
        }
        String windowReject = windowReject(activity);
        if (windowReject != null) {
            return windowReject;
        }
        Long claimed = claimLogMapper.selectCount(new LambdaQueryWrapper<QrcodeClaimLog>()
            .eq(QrcodeClaimLog::getActivityId, activity.getId())
            .eq(QrcodeClaimLog::getExternalUserid, mask(uid))
            .eq(QrcodeClaimLog::getStatus, QrcodeClaimLog.STATUS_SUCCESS));
        int limit = activity.getPerUserLimit() == null ? 1 : activity.getPerUserLimit();
        if (claimed != null && claimed >= limit) {
            return "您的领取次数已达上限";
        }
        return null;
    }

    /** 活动状态与时间窗校验：返回文案，null=窗内可领 */
    private String windowReject(QrcodeActivity activity) {
        if (activity == null || !QrcodeActivity.STATUS_ENABLED.equals(activity.getStatus())) {
            return "活动未开始或已结束，敬请关注";
        }
        if (!QrcodeActivity.claimEnabled(activity)) {
            return "该活动未开启领奖";
        }
        LocalDateTime now = LocalDateTime.now();
        if (activity.getClaimStartTime() != null && now.isBefore(activity.getClaimStartTime())) {
            return "活动未开始，敬请关注";
        }
        if (activity.getClaimEndTime() != null && now.isAfter(activity.getClaimEndTime())) {
            return "活动已结束，敬请关注";
        }
        return null;
    }

    private LandingModel claimFail(QrcodeUniqueCode code, QrcodeActivity activity, String uid, String reason,
                                   List<String> trace, LandingModel.Brand brand) {
        QrcodeClaimLog fail = claimLog(code, activity, uid, null, QrcodeClaimLog.STATUS_FAIL, reason);
        claimLogMapper.insert(fail);
        return LandingModel.of("warn", reason, null, trace, brand);
    }

    private QrcodeClaimLog claimLog(QrcodeUniqueCode code, QrcodeActivity activity, String uid, Integer amountFen,
                                    String status, String failReason) {
        QrcodeClaimLog row = new QrcodeClaimLog();
        row.setTenantId(code.getTenantId());
        row.setCodeId(code.getId());
        row.setUniqueValue(code.getUniqueValue());
        row.setActivityId(activity.getId());
        row.setExternalUserid(mask(uid));
        row.setAmountFen(amountFen);
        row.setStatus(status);
        row.setFailReason(failReason);
        // 应用层防重键：成功=唯一值（同码成功态仅一条）；失败=F+随机串（可多条留痕）
        row.setSuccessUk(QrcodeClaimLog.STATUS_SUCCESS.equals(status)
            ? code.getUniqueValue() : "F" + RandomUtil.randomString(16));
        row.setCreateTime(LocalDateTime.now());
        return row;
    }

    private String amountPreview(QrcodeActivity activity) {
        if (QrcodePrizeService.isPool(activity.getRewardRule())) {
            List<QrcodePrize> prizes = prizeService.listEnabled(activity.getId()).stream()
                .filter(prize -> prize.getTotalQty() != null
                    && prize.getTotalQty() > (prize.getOccupiedQty() == null ? 0 : prize.getOccupiedQty()))
                .toList();
            if (prizes.isEmpty()) {
                return "现金红包";
            }
            int minimum = prizes.stream().mapToInt(this::minimumAmount).min().orElse(0);
            int maximum = prizes.stream().mapToInt(this::maximumAmount).max().orElse(minimum);
            if (minimum == maximum) {
                return fenToYuan(minimum) + " 元";
            }
            return fenToYuan(minimum) + "~" + fenToYuan(maximum) + " 元";
        }
        JSONObject rule = JSONUtil.parseObj(activity.getRewardRule());
        if ("random".equals(rule.getStr("type"))) {
            return fenToYuan(((Number) rule.getOrDefault("minFen", 0)).intValue())
                + "~" + fenToYuan(((Number) rule.getOrDefault("maxFen", 0)).intValue()) + " 元";
        }
        return fenToYuan(((Number) rule.getOrDefault("amountFen", 0)).intValue()) + " 元";
    }

    private String fenToYuan(int fen) {
        return String.format("%.2f", fen / 100.0);
    }

    private int minimumAmount(QrcodePrize prize) {
        return QrcodePrize.AMOUNT_RANDOM.equals(prize.getAmountType())
            ? Math.max(0, prize.getMinFen() == null ? 0 : prize.getMinFen())
            : Math.max(0, prize.getAmountFen() == null ? 0 : prize.getAmountFen());
    }

    private int maximumAmount(QrcodePrize prize) {
        return QrcodePrize.AMOUNT_RANDOM.equals(prize.getAmountType())
            ? Math.max(minimumAmount(prize), prize.getMaxFen() == null ? 0 : prize.getMaxFen())
            : minimumAmount(prize);
    }

    private List<String> traceLines(QrcodeUniqueCode code, QrcodeActivity activity, long visits) {
        JSONObject config = activity.getTraceConfig() == null ? null : JSONUtil.parseObj(activity.getTraceConfig());
        List<String> lines = new ArrayList<>();
        QrcodeSkuService.SkuSnapshot product = skuService.displayOf(code);
        lines.add("系统溯源码：" + code.getUniqueValue());
        if (on(config, "brand")) {
            String brandName = product.brand();
            if (StringUtils.isBlank(brandName)) {
                brandName = brandOf(code.getTenantId()).name();
            }
            lines.add("品牌：" + brandName);
        }
        if (StringUtils.isNotBlank(product.productCode())) {
            lines.add("货号：" + product.productCode());
        }
        if (StringUtils.isNotBlank(product.productName())) {
            lines.add("品名：" + product.productName());
        }
        if (StringUtils.isNotBlank(product.colorName())) {
            lines.add("颜色：" + product.colorName());
        }
        if (StringUtils.isNotBlank(product.sizeName())) {
            lines.add("尺码：" + product.sizeName());
        }
        String barcode = StringUtils.blankToDefault(product.barcode(), code.getBarcode());
        if (StringUtils.isNotBlank(barcode)) {
            lines.add("厂家商品条码：" + barcode);
        }
        if (product.retailPrice() != null) {
            lines.add("吊牌价：" + product.retailPrice().setScale(2, RoundingMode.HALF_UP).toPlainString() + " 元");
        }
        if (on(config, "merchant") || on(config, "store") || on(config, "reportTime")) {
            ReportSource report = reportSource(code);
            if (report != null) {
                SaleOrder order = report.order();
                String merchantLabel = report.historical() ? "历史所属商家：" : "所属商家：";
                String storeLabel = report.historical() ? "历史上报门店：" : "销售门店：";
                String timeLabel = report.historical() ? "历史上报时间：" : "销售登记时间：";
                if (on(config, "merchant")) {
                    Merchant merchant = merchantMapper.selectById(order.getMerchantId());
                    if (merchant != null) {
                        lines.add(merchantLabel + merchant.getName());
                    }
                }
                if (on(config, "store")) {
                    Store store = storeMapper.selectById(order.getStoreId());
                    if (store != null) {
                        lines.add(storeLabel + store.getName());
                    }
                }
                if (on(config, "reportTime") && report.reportTime() != null) {
                    lines.add(timeLabel + TIME_FMT.format(report.reportTime()));
                }
            }
        }
        if (visits <= 0) {
            lines.add("本码首次查询，请放心");
        } else {
            lines.add("本码已被查询 " + (visits + 1) + " 次，若非您本人操作请谨防假冒");
        }
        return lines;
    }

    private ReportSource reportSource(QrcodeUniqueCode code) {
        SaleOrder current = null;
        if (StringUtils.isNotBlank(code.getReportOrderNo())) {
            current = saleOrderMapper.selectOne(new LambdaQueryWrapper<SaleOrder>()
                .eq(SaleOrder::getOrderNo, code.getReportOrderNo()));
        }
        if (current != null && !"voided".equals(current.getStatus())) {
            return new ReportSource(current, false, code.getReportTime());
        }
        SaleOrderQrcode link = orderQrcodeMapper.selectOne(new LambdaQueryWrapper<SaleOrderQrcode>()
            .eq(SaleOrderQrcode::getCodeId, code.getId())
            .orderByDesc(SaleOrderQrcode::getId)
            .last("limit 1"));
        if (link != null && link.getOrderId() != null) {
            SaleOrder historical = saleOrderMapper.selectById(link.getOrderId());
            if (historical != null) {
                return new ReportSource(historical, true, link.getCreateTime());
            }
        }
        if (current != null) {
            return new ReportSource(current, true, code.getReportTime());
        }
        return null;
    }

    private LandingModel processingModel(QrcodeUniqueCode code, List<String> trace, LandingModel.Brand brand) {
        QrcodePaymentOrder order = claimOrderService.findInflightByCode(code.getId());
        if (order == null) {
            return null;
        }
        String detail = QrcodePaymentOrder.STATUS_UNKNOWN.equals(order.getStatus())
            ? "发放结果正在向企业微信查询确认，请勿重复提交，可稍后重新打开本页"
            : "红包正在发放，请勿重复提交，可稍后重新打开本页";
        return LandingModel.of("warn", "奖励发放处理中", detail, trace, brand);
    }

    private boolean on(JSONObject config, String key) {
        return config == null || config.getBool(key, true);
    }

    private record ReportSource(SaleOrder order, boolean historical, LocalDateTime reportTime) {
    }

    private LandingModel.Brand brandOf(String tenantId) {
        TenantBrand brand = tenantBrandMapper.selectOne(new LambdaQueryWrapper<TenantBrand>()
            .eq(TenantBrand::getTenantId, tenantId));
        if (brand == null) {
            return LandingModel.Brand.fallback();
        }
        return new LandingModel.Brand(
            StringUtils.isBlank(brand.getBrandName()) ? "品牌官方" : brand.getBrandName(),
            brand.getLogo(),
            StringUtils.isBlank(brand.getThemeColor()) ? "#2b6cb0" : brand.getThemeColor());
    }

    private QrcodeUniqueCode findGlobal(String uniqueValue) {
        if (StringUtils.isBlank(uniqueValue)) {
            return null;
        }
        return TenantHelper.ignore(() -> uniqueCodeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getUniqueValue, uniqueValue)));
    }

    private void record(QrcodeUniqueCode code, String uniqueValue, String reason, String scannerType, String scannerId,
                        String ip, String ua, String result) {
        if (code == null) {
            return;
        }
        String tid = code.getTenantId();
        TenantHelper.dynamic(tid, () -> {
            QrcodeScanLog row = new QrcodeScanLog();
            row.setTenantId(tid);
            row.setCodeId(code.getId());
            row.setUniqueValue(uniqueValue);
            row.setScene(QrcodeScanLog.SCENE_CLAIM);
            row.setResult(result);
            row.setReason(reason);
            row.setScannerType(scannerType);
            row.setScannerId(scannerId);
            row.setIp(StringUtils.substring(ip, 0, 64));
            row.setUserAgent(StringUtils.substring(ua, 0, 500));
            row.setCreateTime(LocalDateTime.now());
            scanLogMapper.insert(row);
        });
    }

    /** external_userid 脱敏（确定性：同 uid 同脱敏，限领计数可用） */
    static String mask(String uid) {
        if (StringUtils.isBlank(uid)) {
            return "";
        }
        if (uid.length() <= 2) {
            return "**";
        }
        return uid.substring(0, 2) + "***" + uid.substring(uid.length() - 2);
    }
}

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
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.wechatopen.domain.TenantBrand;
import org.dromara.fawrs.wechatopen.mapper.TenantBrandMapper;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
    private static final SecureRandom RANDOM = new SecureRandom();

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
    private final RedpackService redpackService;
    private final TenantWeworkConfigService weworkConfigService;
    private final WeworkApiClient weworkApiClient;
    private final IntegrationProperties integrationProperties;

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

            if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
                String when = code.getClaimTime() == null ? "" : TIME_FMT.format(code.getClaimTime());
                return LandingModel.of("warn", "该奖励已于 " + when + " 领取", "谨防假冒/重复使用", trace, brand);
            }
            if (!QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
                return LandingModel.of("warn", "该商品尚未完成销售登记", "暂不能领取奖励，请在购买门店完成销售登记后再扫码",
                    trace, brand);
            }
            String windowReject = windowReject(activity);
            if (windowReject != null) {
                return LandingModel.of("warn", windowReject, "敬请关注「" + activity.getName() + "」", trace, brand);
            }
            // 已上报+窗内：溯源 + 引导加企微
            TenantWeworkConfig wework = weworkConfigService.getByTenant(code.getTenantId());
            if (weworkConfigService.msgReady(wework)) {
                // 真实链路：企微内打开直接给领取按钮（走 OAuth 换 external_userid）；否则展示「联系我」二维码
                if (ua != null && ua.toLowerCase().contains("wxwork")) {
                    return LandingModel.of("ok", "正品溯源验证通过", "点击下方按钮领取现金奖励", trace, brand)
                        .withAction("/fawrs/qrcode/claim?c=" + c + "&s=" + s, "点击领取奖励", false, List.of());
                }
                if (StringUtils.isNotBlank(wework.getContactQrUrl())) {
                    return LandingModel.of("ok", "正品溯源验证通过", "添加企业微信领取现金奖励", trace, brand)
                        .withContactQr(wework.getContactQrUrl());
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
        if (!QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
            throw new IllegalArgumentException("该商品尚未完成销售登记，暂不能领取奖励");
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

    // ---------- 企微 OAuth 链路 ----------

    /**
     * OAuth 入口（领奖页无 uid 且消息链路就绪时）：返回企微授权 URL，否则 null（Mock 流程）
     */
    public String oauthEntry(String c, String s) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            return null;
        }
        TenantWeworkConfig config = weworkConfigService.getByTenant(code.getTenantId());
        if (!weworkConfigService.msgReady(config)) {
            return null;
        }
        return "https://open.weixin.qq.com/connect/oauth2/authorize?appid=" + config.getCorpId()
            + "&redirect_uri=" + URLEncoder.encode(oauthRedirectUri(), StandardCharsets.UTF_8)
            + "&response_type=code&scope=snsapi_privateinfo&agentid=" + config.getAgentId()
            + "&state=" + c + "." + s + "#wechat_redirect";
    }

    /**
     * OAuth 回跳：code 换 external_userid → 自动绑定（幂等）→ 渲染领奖页
     */
    public LandingModel oauthCallback(String oauthCode, String state, String ip, String ua) {
        if (StringUtils.isBlank(oauthCode) || StringUtils.isBlank(state) || !state.contains(".")) {
            return LandingModel.of("error", "授权参数缺失", null, List.of(), LandingModel.Brand.fallback());
        }
        String c = state.substring(0, state.indexOf('.'));
        String s = state.substring(state.indexOf('.') + 1);
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            return LandingModel.of("error", QrcodeScanService.MSG_INVALID, null, List.of(), LandingModel.Brand.fallback());
        }
        TenantWeworkConfig config = weworkConfigService.getByTenant(code.getTenantId());
        if (!weworkConfigService.msgReady(config)) {
            return LandingModel.of("error", "企微链路未配置", null, List.of(), LandingModel.Brand.fallback());
        }
        Map<String, String> userInfo = weworkApiClient.getUserInfo(config, oauthCode);
        String uid = userInfo.get("externalUserid");
        if (StringUtils.isBlank(uid)) {
            // 企业成员（userid）不是外部联系人，不能领红包
            return LandingModel.of("warn", "请使用微信（非企业微信成员身份）扫码领取", null, List.of(),
                brandOf(code.getTenantId()));
        }
        // 自动绑定（幂等：同码同 uid 已有绑定不重复插）
        String tenantId = code.getTenantId();
        TenantHelper.dynamic(tenantId, () -> {
            Long exist = weworkBindMapper.selectCount(new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getCodeId, code.getId())
                .eq(QrcodeWeworkBind::getExternalUserid, uid));
            if (exist == null || exist == 0) {
                QrcodeWeworkBind bind = new QrcodeWeworkBind();
                bind.setTenantId(tenantId);
                bind.setCodeId(code.getId());
                bind.setUniqueValue(code.getUniqueValue());
                bind.setExternalUserid(uid);
                bind.setCreateTime(LocalDateTime.now());
                weworkBindMapper.insert(bind);
                log.info("[企微OAuth] 自动绑定 tenant={} uniqueValue={} uid={}", tenantId, code.getUniqueValue(), mask(uid));
            }
        });
        return claimPage(c, s, uid, ip, ua);
    }

    /** OAuth 回跳地址（由 claim-base-url 推导同域 /wework/oauth） */
    private String oauthRedirectUri() {
        String base = integrationProperties.getQrcode().getClaimBaseUrl();
        if (base.endsWith("/r")) {
            return base.substring(0, base.length() - 2) + "/wework/oauth";
        }
        return base + "/wework/oauth";
    }

    // ---------- 领奖页与领取 ----------

    /**
     * 领奖页（uid 模拟企微 OAuth external_userid）：预检展示，可领则给领取按钮
     */
    public LandingModel claimPage(String c, String s, String uid, String ip, String ua) {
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

    /**
     * 执行领取（事务）：企微绑定前置 + 四重校验（已上报/无成功领取/活动在窗内/用户未超限）
     * + 金额计算 + 预算原子扣减 + 原子翻「已领奖」 + claim_log（Mock 通道）
     */
    @Transactional(rollbackFor = Exception.class)
    public LandingModel doClaim(String c, String s, String uid, String ip, String ua) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            return LandingModel.of("error", QrcodeScanService.MSG_INVALID, null, List.of(), LandingModel.Brand.fallback());
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            LandingModel.Brand brand = brandOf(code.getTenantId());
            QrcodeActivity activity = activityMapper.selectById(code.getActivityId());
            List<String> trace = traceLines(code, activity, 0);
            String reject = preCheck(code, activity, uid);
            if (reject != null) {
                return claimFail(code, activity, uid, reject, trace, brand);
            }
            // 金额（fixed 定额 / random 区间随机）
            int amountFen = drawAmount(activity);
            // 预算原子扣减（超限即拒）
            int budgetOk = activityMapper.update(null, new LambdaUpdateWrapper<QrcodeActivity>()
                .eq(QrcodeActivity::getId, activity.getId())
                .setSql("budget_used_fen = budget_used_fen + " + amountFen)
                .and(wrapper -> wrapper.eq(QrcodeActivity::getBudgetLimitFen, 0)
                    .or().apply("budget_used_fen + {0} <= budget_limit_fen", amountFen)));
            if (budgetOk == 0) {
                return claimFail(code, activity, uid, "活动红包已发完，敬请关注下期", trace, brand);
            }
            // 原子翻「已领奖」（并发唯一胜者）
            LocalDateTime now = LocalDateTime.now();
            int flipped = uniqueCodeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getId, code.getId())
                .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_REPORTED)
                .set(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_CLAIMED)
                .set(QrcodeUniqueCode::getClaimUser, mask(uid))
                .set(QrcodeUniqueCode::getClaimAmount, amountFen)
                .set(QrcodeUniqueCode::getClaimTime, now)
                .set(QrcodeUniqueCode::getUpdateTime, now));
            if (flipped == 0) {
                // 预算补偿 + 失败留痕
                activityMapper.update(null, new LambdaUpdateWrapper<QrcodeActivity>()
                    .eq(QrcodeActivity::getId, activity.getId())
                    .setSql("budget_used_fen = budget_used_fen - " + amountFen));
                return claimFail(code, activity, uid, "该奖励已被领取，谨防假冒/重复使用", trace, brand);
            }
            // 通道发放（Mock 先行契约先行；发放异常整事务回滚，由 recordSendFail 独立留痕）
            RedpackService.SendResult sent;
            try {
                sent = redpackService.send(code.getTenantId(), uid, amountFen, activity.getName());
            } catch (Exception e) {
                throw new RedpackSendException(e.getMessage());
            }
            QrcodeClaimLog success = claimLog(code, activity, uid, amountFen, QrcodeClaimLog.STATUS_SUCCESS, null);
            success.setChannel(sent.channel());
            success.setChannelOrderNo(sent.orderNo());
            claimLogMapper.insert(success);
            log.info("[活码领奖] 发放成功 uniqueValue={} uid={} amountFen={} channel={} orderNo={}",
                code.getUniqueValue(), mask(uid), amountFen, sent.channel(), sent.orderNo());
            return LandingModel.of("ok", "领取成功 " + fenToYuan(amountFen) + " 元",
                "红包已发放到您的企业微信，请注意查收", trace, brand);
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

    private int drawAmount(QrcodeActivity activity) {
        JSONObject rule = JSONUtil.parseObj(activity.getRewardRule());
        if ("random".equals(rule.getStr("type"))) {
            int min = ((Number) rule.getOrDefault("minFen", 1)).intValue();
            int max = ((Number) rule.getOrDefault("maxFen", min)).intValue();
            return min + RANDOM.nextInt(Math.max(1, max - min + 1));
        }
        return ((Number) rule.getOrDefault("amountFen", 0)).intValue();
    }

    private String amountPreview(QrcodeActivity activity) {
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

    /** 溯源信息行（trace_config 开关；缺省全展示） */
    private List<String> traceLines(QrcodeUniqueCode code, QrcodeActivity activity, long visits) {
        JSONObject config = activity.getTraceConfig() == null ? null : JSONUtil.parseObj(activity.getTraceConfig());
        List<String> lines = new ArrayList<>();
        if (on(config, "brand")) {
            LandingModel.Brand brand = brandOf(code.getTenantId());
            lines.add("厂家品牌：" + brand.name());
        }
        lines.add("商品条码：" + code.getBarcode());
        lines.add("防伪唯一码：" + code.getUniqueValue());
        if (on(config, "merchant") || on(config, "store") || on(config, "reportTime")) {
            SaleOrder order = StringUtils.isBlank(code.getReportOrderNo()) ? null
                : saleOrderMapper.selectOne(new LambdaQueryWrapper<SaleOrder>()
                    .eq(SaleOrder::getOrderNo, code.getReportOrderNo()));
            if (order != null) {
                if (on(config, "merchant")) {
                    Merchant merchant = merchantMapper.selectById(order.getMerchantId());
                    if (merchant != null) {
                        lines.add("所属商家：" + merchant.getName());
                    }
                }
                if (on(config, "store")) {
                    Store store = storeMapper.selectById(order.getStoreId());
                    if (store != null) {
                        lines.add("销售门店：" + store.getName());
                    }
                }
            }
            if (on(config, "reportTime") && code.getReportTime() != null) {
                lines.add("销售登记时间：" + TIME_FMT.format(code.getReportTime()));
            }
        }
        if (visits <= 0) {
            lines.add("本码首次查询，请放心");
        } else {
            lines.add("本码已被查询 " + (visits + 1) + " 次，若非您本人操作请谨防假冒");
        }
        return lines;
    }

    private boolean on(JSONObject config, String key) {
        return config == null || config.getBool(key, true);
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

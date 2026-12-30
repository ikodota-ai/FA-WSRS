package org.dromara.fawrs.qrcode.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodePrize;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.service.SaleSubmitOptions;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.wechatopen.domain.TenantBrand;
import org.dromara.fawrs.wechatopen.mapper.TenantBrandMapper;

import org.springframework.stereotype.Service;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
    private final QrcodeCustomerService customerService;
    private final QrcodeCustomerSessionService customerSessionService;
    private final QrcodeStaffWecomService staffWecomService;
    private final QrcodeCycleService cycleService;
    private final QrcodeRiskGuard riskGuard;
    private final QrcodeLocationService locationService;
    private final WeworkApiClient weworkApiClient;
    private final IntegrationProperties integrationProperties;

    // ---------- 落地页 ----------

    /**
     * 落地页：验签 → 状态文案 → 溯源展示 → 引导加企微（仅已上报且活动在领奖窗内）
     */
    public LandingModel landing(String c, String s, String ip, String ua) {
        return landing(c, s, null, ip, ua);
    }

    public LandingModel landing(String c, String s, String sessionId, String ip, String ua) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            record(code, c, "签名非法或码不存在", "anonymous", null, ip, ua, QrcodeScanLog.RESULT_ABNORMAL);
            return LandingModel.of("error", QrcodeScanService.MSG_INVALID, "请通过商品包装上的正规二维码访问", List.of(),
                LandingModel.Brand.fallback());
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            LandingModel.Brand brand = brandOf(code.getTenantId());
            QrcodeActivity activity = activityMapper.selectById(code.getActivityId());
            QrcodeWeworkCustomer customer = sessionCustomer(code, sessionId);
            if (customer != null) {
                customerService.attach(code, customer, null, "OAUTH_EXISTING");
            }
            // 首次查询提示（本次留痕前的正常查询次数）
            long visits = scanLogMapper.selectCount(new LambdaQueryWrapper<QrcodeScanLog>()
                .eq(QrcodeScanLog::getCodeId, code.getId())
                .eq(QrcodeScanLog::getScene, QrcodeScanLog.SCENE_CLAIM)
                .eq(QrcodeScanLog::getResult, QrcodeScanLog.RESULT_NORMAL));
            record(code, c, null, customer == null ? "anonymous" : "wework",
                customer == null ? null : mask(customer.getExternalUserid()), ip, ua,
                QrcodeScanLog.RESULT_NORMAL, customer == null ? null : customer.getId());
            List<String> trace = traceLines(code, activity, visits);

            if (!QrcodeActivity.claimEnabled(activity)) {
                return LandingModel.of("ok", "正品溯源验证通过", "该活动未开启现金奖励，仅提供商品溯源信息",
                    trace, brand);
            }
            if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
                String when = code.getClaimTime() == null ? "" : TIME_FMT.format(code.getClaimTime());
                return LandingModel.of("warn", "该奖励已于 " + when + " 领取", "谨防假冒/重复使用", trace, brand);
            }
            if (QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
                String riskReject = riskReject(code);
                if (riskReject != null) {
                    return LandingModel.of("warn", riskReject, "如有疑问请联系购买门店或客服", trace, brand);
                }
            }
            if (!QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
                if (customer != null && hasVerifiedBind(code, customer)) {
                    String refreshUrl = "/fawrs/qrcode/r?c=" + encode(c) + "&s=" + encode(s);
                    return LandingModel.of("warn", "已登记，等待门店登记销售",
                        "门店完成销售登记后，请再次扫码领取奖励", trace, brand)
                        .withAction(refreshUrl, "刷新登记状态", false, List.of());
                }
                return weworkEntry(code, activity, trace, brand, c, s,
                    "添加企业微信，等待销售登记", "门店登记销售后，再次扫码即可领取奖励");
            }
            LandingModel processing = processingModel(code, trace, brand);
            if (processing != null) {
                return processing;
            }
            String windowReject = windowReject(activity);
            if (windowReject != null) {
                return LandingModel.of("warn", windowReject, "敬请关注「" + activity.getName() + "」", trace, brand);
            }
            if (customer != null) {
                LandingModel staffBlock = staffGate(code, activity, customer.getExternalUserid(),
                    trace, brand, c, s);
                if (staffBlock != null) {
                    return staffBlock;
                }
                String claimUrl = "/fawrs/qrcode/claim?c=" + encode(c) + "&s=" + encode(s);
                return LandingModel.of("ok", "身份已识别，可以查看奖品",
                    "每枚溯源码限领一次；同一顾客的多枚码可分别领取", trace, brand)
                    .withAction(claimUrl, "查看并领取", false, List.of());
            }
            return weworkEntry(code, activity, trace, brand, c, s,
                "正品溯源验证通过", "添加企业微信领取现金奖励");
        });
    }

    /**
     * 真实企微顾客在无会话时先走静默 OAuth；Mock 通道和已终结状态保持原落地页。
     */
    public String oauthStartUrl(String c, String s, String sessionId) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)
            || QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())
            || sessionCustomer(code, sessionId) != null) {
            return null;
        }
        TenantWeworkConfig wework = weworkConfigService.getByTenant(code.getTenantId());
        if (!weworkConfigService.supportsWeworkIdentity(wework)
            || StringUtils.isBlank(wework.getCorpId())) {
            return null;
        }
        String state = customerSessionService.createOAuthState(code);
        String redirectUri = oauthCallbackUrl();
        return "https://open.weixin.qq.com/connect/oauth2/authorize?appid=" + encode(wework.getCorpId())
            + "&redirect_uri=" + encode(redirectUri)
            + "&response_type=code&scope=snsapi_base&state=" + encode(state) + "#wechat_redirect";
    }

    private LandingModel weworkEntry(QrcodeUniqueCode code, QrcodeActivity activity, List<String> trace,
                                     LandingModel.Brand brand, String c, String s,
                                     String title, String detail) {
        TenantWeworkConfig wework = weworkConfigService.getByTenant(code.getTenantId());
        if (weworkConfigService.supportsWeworkIdentity(wework)) {
            boolean staffCheckEnabled = "1".equals(activity.getWecomStaffCheck());
            Store reportStore = code.getReportStoreId() == null ? null
                : storeMapper.selectById(code.getReportStoreId());
            boolean warehouseCode = reportStore != null
                && Store.ORG_WAREHOUSE.equals(reportStore.getOrgType());
            Long claimSalespersonId = staffCheckEnabled && !warehouseCode
                ? code.getClaimSalespersonId() : null;
            Salesperson claimOwner = claimSalespersonId == null ? null : staffWecomService.owner(code);
            if (staffCheckEnabled) {
                StaffCheckResult readiness = warehouseCode
                    ? QrcodeStaffWecomPolicy.evaluateWarehouse(
                        activity, wework.getContactUserids(), null, null)
                    : QrcodeStaffWecomPolicy.evaluate(activity, code, claimOwner, null, null);
                if (!readiness.passed() && !"IDENTITY_MISSING".equals(readiness.result())) {
                    return LandingModel.of("warn", readiness.reason(), "请联系门店处理", trace, brand);
                }
            }
            try {
                QrcodeContactWayService.ContactQr contactQr = contactWayService.createOrReuse(
                    code, claimSalespersonId);
                return LandingModel.of("ok", title, detail, trace, brand)
                    .withContactQr(contactQr.qrUrl());
            } catch (Exception e) {
                log.warn("[活码领奖] 创建临时联系我二维码失败 uniqueValue={} err={}",
                    code.getUniqueValue(), e.getMessage());
                if (claimOwner != null && StringUtils.isNotBlank(claimOwner.getWecomUserid())
                    && StringUtils.isNotBlank(claimOwner.getWecomQrUrl())) {
                    return LandingModel.of("ok", title, "添加成功后，请重新扫描商品二维码或刷新本页",
                        trace, brand).withContactQr(claimOwner.getWecomQrUrl());
                }
                return LandingModel.of("warn", "暂时无法打开加微二维码", "请稍后重试或联系购买门店", trace, brand);
            }
        }
        if (!integrationProperties.isWechatMockAllowed()) {
            return LandingModel.of("warn", "领奖通道尚未开通",
                "请联系企业管理员完成企业微信与红包配置", trace, brand);
        }
        LandingModel model = LandingModel.of("ok", title, detail, trace, brand);
        return model.withAction("/fawrs/qrcode/wework/mock-add?c=" + encode(c) + "&s=" + encode(s),
            "添加企业微信领奖励（演示）", false, List.of());
    }

    private LandingModel staffGate(QrcodeUniqueCode code, QrcodeActivity activity, String externalUserid,
                                   List<String> trace, LandingModel.Brand brand, String c, String s) {
        StaffCheckResult check = staffWecomService.check(code, activity, externalUserid);
        if (check.passed()) {
            return null;
        }
        if ("NOT_FOLLOWING".equals(check.result())) {
            return weworkEntry(code, activity, trace, brand, c, s,
                "请添加本次领奖归属员工", "添加成功后，请重新扫码或刷新本页领取");
        }
        return LandingModel.of("warn", check.reason(), "请联系购买门店处理", trace, brand);
    }

    private boolean hasVerifiedBind(QrcodeUniqueCode code, QrcodeWeworkCustomer customer) {
        Long count = weworkBindMapper.selectCount(new LambdaQueryWrapper<QrcodeWeworkBind>()
            .eq(QrcodeWeworkBind::getCodeId, code.getId())
            .eq(QrcodeWeworkBind::getCustomerId, customer.getId())
            .eq(QrcodeWeworkBind::getVerified, "1"));
        return count != null && count > 0;
    }

    private QrcodeWeworkCustomer sessionCustomer(QrcodeUniqueCode code, String sessionId) {
        if (code == null || StringUtils.isBlank(sessionId)) {
            return null;
        }
        QrcodeWeworkCustomer customer = customerSessionService.currentCustomer(sessionId).orElse(null);
        return customer != null && code.getTenantId().equals(customer.getTenantId()) ? customer : null;
    }

    private String oauthCallbackUrl() {
        String base = integrationProperties.getQrcode().getClaimBaseUrl();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/r")) {
            base = base.substring(0, base.length() - 2);
        }
        return base + "/wework/oauth";
    }

    private String encode(String value) {
        return URLEncoder.encode(StringUtils.defaultString(value), StandardCharsets.UTF_8);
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
        TenantWeworkConfig config = weworkConfigService.getByTenant(code.getTenantId());
        if (weworkConfigService.supportsWeworkIdentity(config)) {
            throw new IllegalArgumentException("当前为企业微信正式通道，不可使用演示加微");
        }
        if (!integrationProperties.isWechatMockAllowed()) {
            throw new IllegalArgumentException("演示加微已禁用，请配置真实企业微信通道");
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

    // ---------- 企微 OAuth ----------

    public record OAuthCallbackResult(String redirectUrl, String sessionId, LandingModel errorModel) {
        public static OAuthCallbackResult success(String redirectUrl, String sessionId) {
            return new OAuthCallbackResult(redirectUrl, sessionId, null);
        }

        public static OAuthCallbackResult failure(LandingModel errorModel) {
            return new OAuthCallbackResult(null, null, errorModel);
        }
    }

    public OAuthCallbackResult oauthCallback(String oauthCode, String state, String ip, String ua) {
        try {
            QrcodeCustomerSessionService.OAuthState oauthState = customerSessionService.consumeOAuthState(state);
            QrcodeUniqueCode code = TenantHelper.ignore(() -> uniqueCodeMapper.selectById(oauthState.codeId()));
            if (code == null || !code.getTenantId().equals(oauthState.tenantId())) {
                return OAuthCallbackResult.failure(LandingModel.of("error", "溯源码不存在",
                    "请重新扫码", List.of(), LandingModel.Brand.fallback()));
            }
            if (StringUtils.isBlank(oauthCode)) {
                return OAuthCallbackResult.failure(LandingModel.of("warn", "未完成企业微信授权",
                    "请重新扫码并同意授权", List.of(), LandingModel.Brand.fallback()));
            }
            return TenantHelper.dynamic(code.getTenantId(), () -> {
                TenantWeworkConfig config = weworkConfigService.getByTenant(code.getTenantId());
                if (!weworkConfigService.supportsWeworkIdentity(config)) {
                    return OAuthCallbackResult.failure(LandingModel.of("warn", "当前未启用企业微信授权",
                        "请联系购买门店", List.of(), LandingModel.Brand.fallback()));
                }
                Map<String, String> identity = weworkApiClient.getUserInfo(config, oauthCode);
                String externalUserid = identity.get("externalUserid");
                if (StringUtils.isBlank(externalUserid)) {
                    return OAuthCallbackResult.failure(LandingModel.of("warn", "尚未识别到企业微信外部联系人",
                        "请先添加企业微信，再重新扫码", List.of(), LandingModel.Brand.fallback()));
                }
                QrcodeWeworkCustomer customer = customerService.ensureCustomer(code.getTenantId(),
                    externalUserid, null, "OAUTH_EXISTING");
                customerService.attach(code, customer, null, "OAUTH_EXISTING");
                String sessionId = customerSessionService.createSession(customer.getId(),
                    code.getTenantId(), customer.getExternalUseridHash());
                record(code, code.getUniqueValue(), null, "wework", mask(externalUserid), ip, ua,
                    QrcodeScanLog.RESULT_NORMAL, customer.getId());
                String sign = signService.sign(code.getTenantId(), code.getUniqueValue(), code.getActivityId());
                String redirectUrl = "/fawrs/qrcode/claim?c=" + encode(code.getUniqueValue())
                    + "&s=" + encode(sign);
                return OAuthCallbackResult.success(redirectUrl, sessionId);
            });
        } catch (Exception e) {
            log.warn("[活码领奖] OAuth 回跳失败 state={} err={}", state, e.getMessage());
            return OAuthCallbackResult.failure(LandingModel.of("warn", "企业微信授权未完成",
                StringUtils.defaultIfBlank(e.getMessage(), "请重新扫码"), List.of(),
                LandingModel.Brand.fallback()));
        }
    }

    // ---------- 领奖页与领取 ----------

    /**
     * 领奖页（uid 模拟企微 OAuth external_userid）：预检展示，可领则给领取按钮
     */
    public LandingModel claimPage(String c, String s, String uid, String ip, String ua) {
        return renderClaimPage(c, s, uid, false, ip, ua);
    }

    public LandingModel claimPage(String c, String s, String uid, String sessionId, String ip, String ua) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code != null && signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            QrcodeWeworkCustomer customer = sessionCustomer(code, sessionId);
            if (customer != null) {
                QrcodeWeworkBind bind = TenantHelper.dynamic(code.getTenantId(), () ->
                    weworkBindMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkBind>()
                        .eq(QrcodeWeworkBind::getCodeId, code.getId())
                        .eq(QrcodeWeworkBind::getCustomerId, customer.getId())
                        .orderByDesc(QrcodeWeworkBind::getVerified)
                        .orderByDesc(QrcodeWeworkBind::getId)
                        .last("limit 1")));
                if (bind == null) {
                    bind = customerService.attach(code, customer, null, "OAUTH_EXISTING");
                }
                QrcodeClaimTicket ticket = claimTicketService.issue(bind.getId(), code.getId());
                return ticketPage(ticket.token(), ip, ua);
            }
        }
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
            if (!weworkConfigService.supportsWeworkIdentity(config)
                && !integrationProperties.isWechatMockAllowed()) {
                return LandingModel.of("warn", "领奖通道尚未开通",
                    "请联系企业管理员完成企业微信与红包配置", trace, brand);
            }
            if (!ticketAccess && weworkConfigService.supportsWeworkIdentity(config)) {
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
            LandingModel staffBlock = staffGate(code, activity, uid, trace, brand, c, s);
            if (staffBlock != null) {
                return staffBlock;
            }
            String amountText = amountPreview(activity);
            LandingModel model = LandingModel.of("ok", "恭喜获得现金红包 " + amountText,
                "点击下方按钮领取，红包将发放到您的企业微信", trace, brand);
            model = model.withAction("/fawrs/qrcode/claim/do", "立即领取", true,
                List.of(new String[]{"c", c}, new String[]{"s", s}, new String[]{"uid", uid}));
            return withClaimLocation(model, code, activity, uid);
        });
    }

    private LandingModel withClaimLocation(LandingModel model, QrcodeUniqueCode code,
                                           QrcodeActivity activity, String uid) {
        String policy = activity == null
            ? QrcodeActivity.LOCATION_BEST_EFFORT : activity.locationPolicyOrDefault();
        if (QrcodeActivity.LOCATION_DISABLED.equals(policy)) {
            return model.withLocation(policy, false);
        }
        Long bindId = null;
        if (StringUtils.isNotBlank(uid)) {
            QrcodeWeworkBind bind = weworkBindMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getCodeId, code.getId())
                .eq(QrcodeWeworkBind::getExternalUserid, uid)
                .orderByDesc(QrcodeWeworkBind::getId)
                .last("limit 1"));
            bindId = bind == null ? null : bind.getId();
        }
        boolean authorized = locationService.hasRecentSuccess(code.getTenantId(), code.getId(),
            code.getCurrentCycleId(), bindId, LocalDateTime.now());
        return model.withLocation(policy, authorized);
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
                List.<String[]>of(new String[]{"c", code.getUniqueValue()},
                    new String[]{"s", sign}, new String[]{"token", token}));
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
                if (weworkConfigService.supportsWeworkIdentity(config)) {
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
            return result.withTrace(trace);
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
        String riskReject = riskReject(code);
        if (riskReject != null) {
            return riskReject;
        }
        String windowReject = windowReject(activity);
        if (windowReject != null) {
            return windowReject;
        }
        return null;
    }

    private String riskReject(QrcodeUniqueCode code) {
        try {
            QrcodeCodeCycle cycle = cycleService.requireCurrent(code);
            riskGuard.assertClaimAllowed(code, cycle);
            return null;
        } catch (ServiceException e) {
            return e.getMessage();
        }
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
        row.setCycleId(code.getCurrentCycleId());
        row.setUniqueValue(code.getUniqueValue());
        row.setActivityId(activity.getId());
        row.setExternalUserid(mask(uid));
        row.setAmountFen(amountFen);
        row.setStatus(status);
        row.setFailReason(failReason);
        // 应用层防重键：成功=唯一值（同码成功态仅一条）；失败=F+随机串（可多条留痕）
        row.setSuccessUk(QrcodeClaimLog.STATUS_SUCCESS.equals(status)
            ? code.getCurrentCycleId() == null
                ? code.getUniqueValue() : "cycle:" + code.getCurrentCycleId()
            : "F" + RandomUtil.randomString(16));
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
                    Merchant merchant = order.getMerchantId() == null ? null
                        : merchantMapper.selectById(order.getMerchantId());
                    if (order.getMerchantId() == null
                        && SaleSubmitOptions.CHANNEL_WAREHOUSE.equals(order.getBusinessChannel())) {
                        lines.add("所属商家：企业直营");
                    } else if (merchant != null) {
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
        QrcodePaymentOrder order = claimOrderService.findInflightByCode(code.getId(), code.getCurrentCycleId());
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

    public LandingModel.Brand brandForTenant(String tenantId) {
        return TenantHelper.dynamic(tenantId, () -> brandOf(tenantId));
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
        record(code, uniqueValue, reason, scannerType, scannerId, ip, ua, result, null);
    }

    private void record(QrcodeUniqueCode code, String uniqueValue, String reason, String scannerType, String scannerId,
                        String ip, String ua, String result, Long customerId) {
        if (code == null) {
            return;
        }
        String tid = code.getTenantId();
        TenantHelper.dynamic(tid, () -> {
            QrcodeScanLog row = new QrcodeScanLog();
            row.setTenantId(tid);
            row.setCodeId(code.getId());
            row.setCycleId(code.getCurrentCycleId());
            row.setUniqueValue(uniqueValue);
            row.setScene(QrcodeScanLog.SCENE_CLAIM);
            row.setResult(result);
            row.setReason(reason);
            row.setScannerType(scannerType);
            row.setScannerId(scannerId);
            row.setCustomerId(customerId);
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

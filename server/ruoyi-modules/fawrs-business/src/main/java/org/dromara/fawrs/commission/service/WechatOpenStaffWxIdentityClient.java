package org.dromara.fawrs.commission.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.wechatopen.domain.WechatOpenAuthorizer;
import org.dromara.fawrs.wechatopen.service.WechatOpenService;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Component
@RequiredArgsConstructor
public class WechatOpenStaffWxIdentityClient implements StaffWxIdentityClient {

    private final WechatOpenService wechatOpenService;
    private final IntegrationProperties properties;

    @Override
    public Identity exchange(String tenantId, String jsCode) {
        WechatOpenAuthorizer authorizer = wechatOpenService.requireAuthorized(tenantId);
        String componentAppid = properties.getMp().getWechat().getComponentAppId();
        if (StringUtils.isBlank(componentAppid)) {
            throw new ServiceException("微信第三方平台 AppID 未配置");
        }
        String componentToken = wechatOpenService.componentToken();
        String base = StringUtils.blankToDefault(properties.getMp().getWechat().getApiBase(),
            "https://api.weixin.qq.com").replaceAll("/$", "");
        String url = base + "/sns/jscode2session"
            + "?appid=" + encode(authorizer.getAuthorizerAppid())
            + "&js_code=" + encode(jsCode)
            + "&grant_type=authorization_code"
            + "&component_appid=" + encode(componentAppid)
            + "&component_access_token=" + encode(componentToken);
        String body;
        try {
            body = HttpRequest.get(url).timeout(10_000).execute().body();
        } catch (Exception e) {
            throw new ServiceException("微信登录凭证交换网络异常，请稍后重试");
        }
        JSONObject json = JSONUtil.parseObj(body);
        Integer errcode = json.getInt("errcode");
        if (errcode != null && errcode != 0) {
            throw new ServiceException("微信登录凭证交换失败：" + errcode + " "
                + StrUtil.maxLength(json.getStr("errmsg"), 120));
        }
        String openid = json.getStr("openid");
        if (StringUtils.isBlank(openid)) {
            throw new ServiceException("微信未返回有效 openid");
        }
        return new Identity(authorizer.getAuthorizerAppid(), openid);
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}

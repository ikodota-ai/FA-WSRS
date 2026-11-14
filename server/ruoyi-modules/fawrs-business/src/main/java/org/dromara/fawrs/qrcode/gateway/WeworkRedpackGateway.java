package org.dromara.fawrs.qrcode.gateway;

import org.dromara.common.core.exception.ServiceException;
import org.springframework.stereotype.Component;

/**
 * 企业微信企业红包通道（契约先行，PRD §18.7/§18.9）
 * 契约（《WECHAT-COM-MAPPING.md》详述）：
 * ① GET https://qyapi.weixin.qq.com/cgi-bin/gettoken?corpid=&corpsecret= → access_token（7200s 缓存）
 * ② POST https://qyapi.weixin.qq.com/cgi-bin/sendworkredpack?access_token=
 *    {wxxspay_appid（企微支付应用）, mch_id（企业支付商户号）, nonce_str, mch_billno（商户单号=claim唯一键）,
 *     external_userid, total_amount（分）, act_name, wishing} 商户密钥签名
 * ③ 错误码映射：42001 token 失效重取 / 301002 余额不足 / 重复单号=幂等成功
 * 真实 HTTP 调用待租户级凭证演练接入（11.7 三步演练：留空→Mock→真链路）
 */
@Component
public class WeworkRedpackGateway implements RedpackGateway {

    @Override
    public String channel() {
        return "wework_redpack";
    }

    @Override
    public String sendRedpack(String tenantId, String externalUid, int amountFen, String activityName) {
        // 契约先行：真实调用待 11.7 凭证演练接入；由 RedpackService 捕获降级 Mock
        throw new ServiceException("企业微信红包通道契约先行，待真实凭证接入（11.7）");
    }
}

package org.dromara.fawrs.wechatopen.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 微信第三方平台授权方（租户小程序；token AES 加密存储）
 */
@Data
@TableName("wechat_open_authorizer")
public class WechatOpenAuthorizer {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 授权方小程序 appid */
    private String authorizerAppid;
    /** authorizer_access_token（AES 加密） */
    private String accessToken;
    /** authorizer_refresh_token（AES 加密） */
    private String refreshToken;
    /** 权限集 JSON */
    private String funcInfo;
    /** 状态（0已授权 1已取消） */
    private String status;
    private LocalDateTime authTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}

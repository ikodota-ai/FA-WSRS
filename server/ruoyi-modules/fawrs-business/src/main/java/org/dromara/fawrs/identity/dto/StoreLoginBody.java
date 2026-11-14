package org.dromara.fawrs.identity.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 门店端登录入参
 */
@Data
public class StoreLoginBody {

    /** 登录身份：merchant/store/staff */
    @NotBlank(message = "登录身份不能为空")
    private String identity;

    /** 商家编码 或 门店编码 */
    @NotBlank(message = "编码不能为空")
    private String code;

    /** 店员姓名（identity=staff 时必填） */
    private String staffName;

    @NotBlank(message = "密码不能为空")
    private String password;
}

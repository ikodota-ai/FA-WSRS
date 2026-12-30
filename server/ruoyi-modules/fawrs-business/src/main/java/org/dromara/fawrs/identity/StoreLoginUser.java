package org.dromara.fawrs.identity;

import lombok.Data;
import lombok.EqualsAndHashCode;
import org.dromara.common.core.domain.model.LoginUser;

/**
 * 门店端登录用户（商家/门店/店员）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class StoreLoginUser extends LoginUser {

    /** 登录身份：merchant/store/staff/employee */
    private String identity;
    /** 商家id（门店/店员身份时为所属商家；企业仓库员工为空） */
    private Long merchantId;
    /** 门店id（商家身份时为空） */
    private Long storeId;
    private String storeCode;
    private String storeName;
    /** 店员id（仅店员身份） */
    private Long salespersonId;
    /** 展示名（商家名/门店名/店员名） */
    private String displayName;
}

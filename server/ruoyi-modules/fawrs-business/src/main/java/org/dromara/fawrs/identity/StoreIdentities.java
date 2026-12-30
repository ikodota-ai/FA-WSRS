package org.dromara.fawrs.identity;

/**
 * 门店端登录身份类型（userType）
 */
public interface StoreIdentities {
    /** 商家（客户层，只读） */
    String MERCHANT = "merchant";
    /** 门店账号 */
    String STORE = "store";
    /** 店员 */
    String STAFF = "staff";
    /** 企业子账号（仓管等员工） */
    String EMPLOYEE = "employee";

    /**
     * 是否门店端身份（商家/门店/店员/企业员工）
     */
    static boolean isStoreIdentity(String identity) {
        return MERCHANT.equals(identity) || STORE.equals(identity) || STAFF.equals(identity) || EMPLOYEE.equals(identity);
    }
}

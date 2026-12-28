package org.dromara.fawrs.commission.service;

public interface StaffWxIdentityClient {

    Identity exchange(String tenantId, String jsCode);

    record Identity(String appid, String openid) {
    }
}

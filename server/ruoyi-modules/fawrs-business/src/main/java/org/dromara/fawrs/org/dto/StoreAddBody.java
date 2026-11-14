package org.dromara.fawrs.org.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import org.dromara.fawrs.org.domain.Store;

/**
 * 新建门店入参（含初始密码）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class StoreAddBody extends Store {
    /** 初始登录密码 */
    private String rawPassword;
}

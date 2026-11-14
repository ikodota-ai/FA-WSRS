package org.dromara.fawrs.identity;

import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.dromara.common.core.domain.model.LoginUser;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;

/**
 * 门店端登录助手（独立于后台 LoginHelper 的封装）
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class FawrsLoginHelper {

    /** 门店端固定 clientId（H5/小程序/App 请求头需携带 clientid=fawrsapp） */
    public static final String STORE_CLIENT_ID = "fawrsapp";

    /**
     * 登录并返回 token
     */
    public static String login(StoreLoginUser loginUser) {
        SaLoginParameter model = new SaLoginParameter();
        model.setExtra(LoginHelper.CLIENT_KEY, STORE_CLIENT_ID);
        model.setDeviceType(loginUser.getIdentity());
        LoginHelper.login(loginUser, model);
        return StpUtil.getTokenValue();
    }

    /**
     * 当前门店端登录用户（非门店端 token 抛 401）
     */
    public static StoreLoginUser current() {
        LoginUser user = LoginHelper.getLoginUser();
        if (user instanceof StoreLoginUser storeUser) {
            return storeUser;
        }
        throw new ServiceException("门店端登录状态无效", 401);
    }

    /**
     * 要求指定身份（否则 403）
     */
    public static StoreLoginUser requireIdentity(String... identities) {
        StoreLoginUser user = current();
        for (String identity : identities) {
            if (identity.equals(user.getIdentity())) {
                return user;
            }
        }
        throw new ServiceException("当前身份无权执行该操作", 403);
    }

    public static void logout() {
        StpUtil.logout();
    }
}

package org.dromara.fawrs.identity;

import cn.hutool.json.JSONUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.domain.model.LoginUser;
import org.dromara.common.core.utils.ServletUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 门店端接口守卫：/store-api/** 仅允许 商家/门店/店员 token 访问
 */
@Component
public class StoreAuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        LoginUser user = LoginHelper.getLoginUser();
        if (user instanceof StoreLoginUser) {
            return true;
        }
        ServletUtils.renderString(response, JSONUtil.toJsonStr(R.fail(403, "请使用门店端账号访问")));
        return false;
    }
}

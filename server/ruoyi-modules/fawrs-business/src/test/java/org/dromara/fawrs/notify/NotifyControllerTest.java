package org.dromara.fawrs.notify;

import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.notify.controller.NotifyController;
import org.dromara.fawrs.notify.service.MpOauthService;
import org.dromara.fawrs.notify.service.NotifyService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyControllerTest {

    @Mock private NotifyService notifyService;
    @Mock private MpOauthService mpOauthService;

    @Test
    void pagePassesChannelFilterToService() {
        NotifyController controller = new NotifyController(notifyService, mpOauthService);
        PageQuery pageQuery = new PageQuery(1, 10);
        try (MockedStatic<LoginHelper> login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getTenantId).thenReturn("100001");
            controller.page("risk_alert", "WECOM_BOT", "1", pageQuery);
        }

        verify(notifyService).page("100001", "risk_alert", "WECOM_BOT", "1", pageQuery);
    }
}

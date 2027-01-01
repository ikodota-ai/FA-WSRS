package org.dromara.fawrs.notify;

import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.notify.controller.NotifyCenterController;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.notify.service.NotifyBotService;
import org.dromara.fawrs.notify.service.NotifyDeliveryService;
import org.dromara.fawrs.notify.service.NotifyDirectoryService;
import org.dromara.fawrs.notify.service.NotifyReceiverService;
import org.dromara.fawrs.notify.service.NotifyPreferenceService;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyCenterControllerTest {

    @Mock private NotifyDirectoryService directoryService;
    @Mock private NotifyReceiverService receiverService;
    @Mock private NotifyDeliveryService deliveryService;
    @Mock private NotifyBotService botService;
    @Mock private MpSubscribeService subscribeService;
    @Mock private NotifyPreferenceService preferenceService;
    @Mock private NotifyScenePolicyService policyService;

    private MockedStatic<LoginHelper> loginHelper;
    private NotifyCenterController controller;

    @BeforeEach
    void setUp() {
        loginHelper = mockStatic(LoginHelper.class);
        loginHelper.when(LoginHelper::getTenantId).thenReturn("100001");
        controller = new NotifyCenterController(directoryService, receiverService,
            deliveryService, botService, subscribeService, preferenceService,
            policyService, new NotifySceneCatalog());
    }

    @AfterEach
    void tearDown() {
        loginHelper.close();
    }

    @Test
    void principalOptionsOnlyExposeTenantSysUsers() {
        controller.principals("SALESPERSON", "张");

        verify(directoryService).options("100001", "SYS_USER", "张");
    }

    @Test
    void sendWithoutReceiversOrBotsReturnsFailure() {
        var result = controller.send(new NotifyCenterController.SendBody(
            List.of(), List.of(), "标题", "正文", null));

        assertEquals(500, result.getCode());
        verifyNoInteractions(deliveryService, botService);
    }

    @Test
    void botOnlySendStillUsesOneBatch() {
        when(deliveryService.sendManual(eq("100001"), anyList(), anyString(), anyString(), any()))
            .thenReturn(new java.util.LinkedHashMap<>(Map.of(
                "batchNo", "BATCH-1", "success", 0, "failed", 0)));

        controller.send(new NotifyCenterController.SendBody(
            List.of(), List.of(4L), "标题", "正文", "/fawrs/notify"));

        verify(botService).sendSelected(eq("100001"), eq(List.of(4L)),
            eq("标题"), eq("正文"), eq("BATCH-1"));
    }
}

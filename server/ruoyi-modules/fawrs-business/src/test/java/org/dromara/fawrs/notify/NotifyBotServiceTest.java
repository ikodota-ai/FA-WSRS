package org.dromara.fawrs.notify;

import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyBot;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.mapper.NotifyBotMapper;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.service.NotifyBotService;
import org.dromara.fawrs.notify.service.WecomBotClient;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyBotServiceTest {

    @Mock private NotifyBotMapper botMapper;
    @Mock private NotifyLogMapper logMapper;
    @Mock private WechatOpenCrypto crypto;
    @Mock private WecomBotClient botClient;

    private MockedStatic<TenantHelper> tenantHelper;
    private NotifyBotService botService;

    @BeforeEach
    void setUp() {
        tenantHelper = mockStatic(TenantHelper.class);
        tenantHelper.when(() -> TenantHelper.ignore(any(Supplier.class)))
            .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        botService = new NotifyBotService(botMapper, logMapper, crypto, botClient);
    }

    @AfterEach
    void tearDown() {
        tenantHelper.close();
    }

    @Test
    void listDoesNotReturnCipherOrPlainWebhook() {
        NotifyBot bot = new NotifyBot();
        bot.setId(1L);
        bot.setTenantId("100001");
        bot.setName("售后群");
        bot.setWebhookCipher("cipher-text");
        when(botMapper.selectList(any())).thenReturn(List.of(bot));
        when(crypto.mask("cipher-text")).thenReturn("https****abcd");

        NotifyBot view = botService.list("100001").get(0);

        assertNull(view.getWebhookCipher());
        assertNull(view.getWebhook());
        verify(crypto).mask("cipher-text");
    }

    @Test
    void sceneMatchingIgnoresWhitespaceAroundConfiguredValues() {
        NotifyBot bot = new NotifyBot();
        bot.setId(3L);
        bot.setTenantId("100001");
        bot.setName("售后群");
        bot.setScenes("risk_alert, after_sale");
        bot.setWebhookCipher("cipher-text");
        when(botMapper.selectList(any())).thenReturn(List.of(bot));
        when(crypto.decrypt("cipher-text")).thenReturn("https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=k");

        int sent = botService.sendScene("100001", "after_sale", "标题", "正文", "BATCH-1");

        assertEquals(1, sent);
        verify(botClient).sendText(anyString(), contains("标题"));
    }

    @Test
    void resendUsesOriginalBotAndUpdatesOriginalLog() {
        NotifyBot bot = new NotifyBot();
        bot.setId(3L);
        bot.setTenantId("100001");
        bot.setName("售后群");
        bot.setWebhookCipher("cipher-text");
        when(botMapper.selectOne(any())).thenReturn(bot);
        when(crypto.decrypt("cipher-text")).thenReturn("https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=k");
        NotifyLog row = new NotifyLog();
        row.setId(8L);
        row.setTenantId("100001");
        row.setTarget("bot:3");
        row.setTitle("标题");
        row.setContent("正文");
        row.setStatus(NotifyLog.STATUS_FAIL);

        botService.resend(row);

        assertEquals(NotifyLog.STATUS_SUCCESS, row.getStatus());
        verify(logMapper).updateById(row);
        verify(logMapper, never()).insert(row);
    }
}

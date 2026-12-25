package org.dromara.fawrs;

import com.sun.net.httpserver.HttpServer;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.dromara.fawrs.qrcode.service.WeworkExternalContact;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class WeworkExternalContactClientTest {

    @Mock
    private TenantWeworkConfigService configService;

    private HttpServer server;
    private WeworkApiClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/cgi-bin/externalcontact/get", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            String body;
            if (query != null && query.contains("wm-error")) {
                body = "{\"errcode\":40003,\"errmsg\":\"invalid external userid\"}";
            } else {
                body = "{\"errcode\":0,\"external_contact\":{\"external_userid\":\"wm-ok\","
                    + "\"unionid\":\"union-001\"},\"follow_user\":[{\"userid\":\"STAFF_B\"},"
                    + "{\"userid\":\"STAFF_A\"}]}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json;charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();

        IntegrationProperties properties = new IntegrationProperties();
        properties.getQrcode().setWeworkApiBase(
            "http://127.0.0.1:" + server.getAddress().getPort());
        client = spy(new WeworkApiClient(configService, properties));
        doReturn("stub-token").when(client).accessToken(any(), anyBoolean());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void parsesUnionidAndFollowUsers() {
        WeworkExternalContact contact = client.getExternalContact(config(), "wm-ok");

        assertEquals("wm-ok", contact.externalUserid());
        assertEquals("union-001", contact.unionid());
        assertEquals(java.util.Set.of("STAFF_A", "STAFF_B"), contact.followUserIds());
    }

    @Test
    void apiErrorIsNotTreatedAsMissingFollow() {
        ServiceException error = assertThrows(ServiceException.class,
            () -> client.getExternalContact(config(), "wm-error"));
        assertTrue(error.getMessage().contains("40003"), error.getMessage());
    }

    private TenantWeworkConfig config() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setTenantId("100001");
        config.setCorpId("ww-test");
        return config;
    }
}

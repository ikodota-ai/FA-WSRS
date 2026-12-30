package org.dromara.fawrs.notify;

import com.sun.net.httpserver.HttpServer;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.notify.service.WecomBotClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class WecomBotClientTest {

    @Test
    void sendsWecomTextPayloadOverHttpBoundary() throws IOException {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/webhook", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = "{\"errcode\":0,\"errmsg\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            String webhook = "http://127.0.0.1:" + server.getAddress().getPort() + "/webhook?key=test";
            new WecomBotClient().sendText(webhook, "通知标题\n正文");

            assertTrue(requestBody.get().contains("\"msgtype\":\"text\""));
            assertTrue(requestBody.get().contains("通知标题\\n正文"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void wechatErrorCodeBecomesServiceException() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/webhook", exchange -> {
            byte[] response = "{\"errcode\":93000,\"errmsg\":\"invalid webhook\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            String webhook = "http://127.0.0.1:" + server.getAddress().getPort() + "/webhook";
            assertThrows(ServiceException.class, () -> new WecomBotClient().sendText(webhook, "测试"));
        } finally {
            server.stop(0);
        }
    }
}

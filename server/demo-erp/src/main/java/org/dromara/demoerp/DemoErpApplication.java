package org.dromara.demoerp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Demo ERP 模拟服务端（FA-WSRS 首批联调对象）
 * 实现《ERP 对接标准接口文档》三接口 + HMAC-SHA256 签名校验 + 内置商品库 + 故障注入
 */
@SpringBootApplication
public class DemoErpApplication {

    public static void main(String[] args) {
        SpringApplication.run(DemoErpApplication.class, args);
    }
}

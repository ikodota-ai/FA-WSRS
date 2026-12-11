package org.dromara.fawrs.qrcode.gateway;

import cn.hutool.core.util.RandomUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Mock 红包通道（默认）：即返 MOCK 单号并记日志，不触网
 */
@Slf4j
@Component
public class MockRedpackGateway implements RedpackGateway {

    @Override
    public String channel() {
        return "mock";
    }

    @Override
    public RedpackResult send(RedpackCommand command) {
        String orderNo = "MOCK" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
            + RandomUtil.randomNumbers(4);
        log.info("[活码领奖] Mock 发放 tenant={} uid={} amountFen={} activity={} orderNo={}",
            command.tenantId(), command.externalUserid(), command.amountFen(),
            command.activityName(), orderNo);
        return new RedpackResult(RedpackStatus.SUCCESS, orderNo, null, null);
    }

    @Override
    public RedpackResult query(RedpackCommand command) {
        return new RedpackResult(RedpackStatus.SUCCESS, "MOCK-QUERY-" + command.mchBillNo(), null, null);
    }
}

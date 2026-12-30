package org.dromara.fawrs.sales.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Data
public class AfterSaleQuery {

    private String returnNo;
    private String orderNo;
    private String codeValue;
    private Long storeId;
    private Long merchantId;
    private Long staffId;
    private String rewardOutcome;
    private String businessChannel;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;
}

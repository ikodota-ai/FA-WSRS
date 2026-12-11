package org.dromara.fawrs.qrcode.dto;

import lombok.Data;

import java.util.List;

@Data
public class QrcodeGenerateBody {

    private Long activityId;
    private String batchName;
    private Boolean traceEnabled;
    private Boolean itemEnabled;
    private String tracePrefix;
    private List<Item> items;

    @Data
    public static class Item {
        private Long barcodeId;
        private Long skuId;
        private Integer quantity;
        private Integer seqLen;
        private String batchName;
    }
}

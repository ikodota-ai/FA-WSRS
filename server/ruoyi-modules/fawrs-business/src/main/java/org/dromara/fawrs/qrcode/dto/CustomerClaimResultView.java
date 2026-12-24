package org.dromara.fawrs.qrcode.dto;

public record CustomerClaimResultView(Long codeId, String status, String statusText,
                                      String channelStatus, Integer amountFen,
                                      String packageInfo) {
}

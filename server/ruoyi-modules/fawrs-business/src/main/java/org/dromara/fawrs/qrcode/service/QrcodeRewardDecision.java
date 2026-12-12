package org.dromara.fawrs.qrcode.service;

public record QrcodeRewardDecision(Long prizeId, String prizeName, int amountFen, boolean fallback) {
}

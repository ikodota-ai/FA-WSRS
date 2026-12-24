package org.dromara.fawrs.qrcode.domain;

/**
 * 顾客与后台共用的单码派生展示状态。
 */
public enum QrcodeDisplayStatus {
    WAIT_REPORT,
    RETURNED,
    WAIT_CLAIM,
    CLAIMING,
    CLAIMED,
    CLAIMED_RETURNED
}

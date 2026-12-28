package org.dromara.fawrs.qrcode.dto;

import java.time.LocalDateTime;
import java.util.List;

public final class WeworkStaffModels {

    private WeworkStaffModels() {
    }

    public record MemberView(
        String userid,
        String name,
        String avatar,
        boolean detailAvailable,
        Long boundSalespersonId,
        String boundSalespersonName,
        String boundSalespersonStoreName,
        Long suggestedSalespersonId,
        String suggestedSalespersonName,
        String suggestionReason,
        boolean bindingDuplicate
    ) {
    }

    public record SyncResult(
        LocalDateTime syncedAt,
        int detailFailureCount,
        Integer firstDetailErrorCode,
        List<MemberView> members
    ) {
    }

    public record StaffView(
        Long salespersonId,
        String staffName,
        Long storeId,
        String storeName,
        Long merchantId,
        String merchantName,
        String status,
        String wecomUserid,
        String wecomQrUrl,
        boolean bindingDuplicate
    ) {
    }

    public record BindBody(String wecomUserid) {
    }

    public record QrBody(Boolean forceRefresh) {
    }

    public record QrView(Long salespersonId, String wecomUserid, String qrUrl) {
    }
}

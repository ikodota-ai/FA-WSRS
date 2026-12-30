package org.dromara.fawrs.qrcode.service;

import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;

import java.util.Set;

public final class QrcodeStaffWecomPolicy {

    private QrcodeStaffWecomPolicy() {
    }

    public static StaffCheckResult evaluate(QrcodeActivity activity, QrcodeUniqueCode code,
                                            Salesperson staff, String externalUserid,
                                            WeworkExternalContact contact) {
        if (activity == null || !"1".equals(activity.getWecomStaffCheck())) {
            return pass("DISABLED", staff);
        }
        if (code == null || code.getClaimSalespersonId() == null) {
            return reject("OWNER_MISSING", "该商品尚未登记领奖归属员工，请联系门店处理", staff);
        }
        if (staff == null || StringUtils.isBlank(staff.getWecomUserid())) {
            return reject("STAFF_MAPPING_MISSING", "领奖归属员工尚未配置企业微信，请联系门店处理", staff);
        }
        if (StringUtils.isBlank(externalUserid)) {
            return reject("IDENTITY_MISSING", "未识别到企业微信顾客身份，请重新扫码进入", staff);
        }
        if (contact == null) {
            return reject("IDENTITY_ERROR", "暂时无法核验企业微信关系，请稍后重试", staff);
        }
        Set<String> followUserIds = contact.followUserIds();
        if (followUserIds == null || !followUserIds.contains(staff.getWecomUserid())) {
            return reject("NOT_FOLLOWING", "请先添加本次领奖归属员工的企业微信", staff);
        }
        return pass("PASS", staff);
    }

    public static StaffCheckResult evaluateWarehouse(QrcodeActivity activity,
                                                     String configuredUserIds,
                                                     String externalUserid,
                                                     WeworkExternalContact contact) {
        if (activity == null || !"1".equals(activity.getWecomStaffCheck())) {
            return pass("DISABLED", null);
        }
        Set<String> configured = splitUserIds(configuredUserIds);
        if (configured.isEmpty()) {
            return reject("WAREHOUSE_CONTACT_MISSING",
                "企业尚未配置仓库领奖接待成员，请联系企业管理员", null);
        }
        if (StringUtils.isBlank(externalUserid)) {
            return reject("IDENTITY_MISSING", "未识别到企业微信顾客身份，请重新扫码进入", null);
        }
        if (contact == null) {
            return reject("IDENTITY_ERROR", "暂时无法核验企业微信关系，请稍后重试", null);
        }
        Set<String> followUserIds = contact.followUserIds();
        if (followUserIds == null || followUserIds.stream().noneMatch(configured::contains)) {
            return reject("NOT_FOLLOWING", "请先添加企业指定的接待成员企业微信", null);
        }
        return pass("PASS", null);
    }

    private static Set<String> splitUserIds(String configuredUserIds) {
        if (StringUtils.isBlank(configuredUserIds)) {
            return Set.of();
        }
        return java.util.Arrays.stream(configuredUserIds.split("[,，]"))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .collect(java.util.stream.Collectors.toSet());
    }

    private static StaffCheckResult pass(String result, Salesperson staff) {
        return new StaffCheckResult(true, result, null, staff);
    }

    private static StaffCheckResult reject(String result, String reason, Salesperson staff) {
        return new StaffCheckResult(false, result, reason, staff);
    }
}

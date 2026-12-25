package org.dromara.fawrs;

import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.service.StaffCheckResult;
import org.dromara.fawrs.qrcode.service.WeworkExternalContact;
import org.dromara.fawrs.qrcode.service.QrcodeStaffWecomPolicy;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class StaffWecomPolicyTest {

    @Test
    void disabledSkipsOwnerAndFollowCheck() {
        QrcodeActivity activity = activity("0");
        StaffCheckResult result = QrcodeStaffWecomPolicy.evaluate(
            activity, new QrcodeUniqueCode(), null, "wm-customer", null);
        assertTrue(result.passed());
        assertEquals("DISABLED", result.result());
    }

    @Test
    void enabledRequiresOwnerAndWecomUseridBeforeCallingRelation() {
        QrcodeActivity activity = activity("1");
        QrcodeUniqueCode code = new QrcodeUniqueCode();

        StaffCheckResult missingOwner = QrcodeStaffWecomPolicy.evaluate(
            activity, code, null, "wm-customer", null);
        assertFalse(missingOwner.passed());
        assertEquals("OWNER_MISSING", missingOwner.result());

        code.setClaimSalespersonId(11L);
        Salesperson owner = new Salesperson();
        StaffCheckResult missingMapping = QrcodeStaffWecomPolicy.evaluate(
            activity, code, owner, "wm-customer", null);
        assertFalse(missingMapping.passed());
        assertEquals("STAFF_MAPPING_MISSING", missingMapping.result());
    }

    @Test
    void onlyFollowingCurrentOwnerPasses() {
        QrcodeActivity activity = activity("1");
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setClaimSalespersonId(11L);
        Salesperson owner = new Salesperson();
        owner.setId(11L);
        owner.setWecomUserid("STAFF_A");

        StaffCheckResult otherStaff = QrcodeStaffWecomPolicy.evaluate(activity, code, owner,
            "wm-customer", new WeworkExternalContact("wm-customer", "union-1", Set.of("STAFF_B")));
        assertFalse(otherStaff.passed());
        assertEquals("NOT_FOLLOWING", otherStaff.result());

        StaffCheckResult following = QrcodeStaffWecomPolicy.evaluate(activity, code, owner,
            "wm-customer", new WeworkExternalContact("wm-customer", "union-1",
                Set.of("STAFF_B", "STAFF_A")));
        assertTrue(following.passed());
        assertEquals("PASS", following.result());
    }

    @Test
    void missingExternalIdentityAndMissingApiProfileAreDistinctBlockers() {
        QrcodeActivity activity = activity("1");
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setClaimSalespersonId(11L);
        Salesperson owner = new Salesperson();
        owner.setWecomUserid("STAFF_A");

        assertEquals("IDENTITY_MISSING", QrcodeStaffWecomPolicy.evaluate(
            activity, code, owner, " ", null).result());
        assertEquals("IDENTITY_ERROR", QrcodeStaffWecomPolicy.evaluate(
            activity, code, owner, "wm-customer", null).result());
    }

    private QrcodeActivity activity(String enabled) {
        QrcodeActivity activity = new QrcodeActivity();
        activity.setWecomStaffCheck(enabled);
        return activity;
    }
}

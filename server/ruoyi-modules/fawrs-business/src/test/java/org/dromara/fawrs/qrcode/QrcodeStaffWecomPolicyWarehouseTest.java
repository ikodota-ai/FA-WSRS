package org.dromara.fawrs.qrcode;

import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.service.QrcodeStaffWecomPolicy;
import org.dromara.fawrs.qrcode.service.StaffCheckResult;
import org.dromara.fawrs.qrcode.service.WeworkExternalContact;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class QrcodeStaffWecomPolicyWarehouseTest {

    @Test
    void evaluatesGlobalWarehouseReceptionMembers() {
        QrcodeActivity activity = new QrcodeActivity();
        activity.setWecomStaffCheck("1");

        assertTrue(QrcodeStaffWecomPolicy.evaluateWarehouse(activity, "u1,u2",
            "external", new WeworkExternalContact("external", null, Set.of("u2"))).passed());
        assertEquals("PASS", QrcodeStaffWecomPolicy.evaluateWarehouse(activity, "u1,u2",
            "external", new WeworkExternalContact("external", null, Set.of("u2"))).result());

        assertResult(activity, null, "external", null, "WAREHOUSE_CONTACT_MISSING");
        assertResult(activity, "u1", " ", null, "IDENTITY_MISSING");
        assertResult(activity, "u1", "external", null, "IDENTITY_ERROR");
        assertResult(activity, "u1", "external",
            new WeworkExternalContact("external", null, Set.of("u2")), "NOT_FOLLOWING");

        activity.setWecomStaffCheck("0");
        StaffCheckResult disabled = QrcodeStaffWecomPolicy.evaluateWarehouse(
            activity, null, null, null);
        assertTrue(disabled.passed());
        assertEquals("DISABLED", disabled.result());
    }

    private void assertResult(QrcodeActivity activity, String configured, String external,
                              WeworkExternalContact contact, String expected) {
        StaffCheckResult result = QrcodeStaffWecomPolicy.evaluateWarehouse(
            activity, configured, external, contact);
        assertFalse(result.passed());
        assertEquals(expected, result.result());
    }
}

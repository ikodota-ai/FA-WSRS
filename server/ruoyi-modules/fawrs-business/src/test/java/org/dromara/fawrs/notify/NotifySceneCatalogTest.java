package org.dromara.fawrs.notify;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.catalog.NotifySceneDefinition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class NotifySceneCatalogTest {

    private final NotifySceneCatalog catalog = new NotifySceneCatalog();

    @Test
    void onlyWiredTenantScenesAreConfigurable() {
        assertTrue(catalog.requireConfigurable("low_balance", NotifyOwnerScope.TENANT).configurable());
        assertTrue(catalog.find("risk_alert").orElseThrow().configurable());
        assertTrue(catalog.find("sale_reported").orElseThrow().configurable());
        assertTrue(catalog.find("sale_returned").orElseThrow().configurable());
        assertTrue(catalog.find("commission_payout_result").orElseThrow().configurable());
        assertTrue(catalog.find("warehouse_exception").orElseThrow().configurable());
        assertFalse(catalog.find("sales_daily_store").orElseThrow().configurable());
    }

    @Test
    void personalScenesNeverAllowSmsOrWecomBot() {
        NotifySceneDefinition sale = catalog.find("sale_reported").orElseThrow();
        assertEquals(Set.of("IN_APP", "MP_SUBSCRIBE"), new HashSet<>(sale.allowedChannels()));
        assertFalse(sale.receiverChannels().contains("WECOM_BOT"));
    }

    @Test
    void cannotSaveWrongOwnerOrPlannedScene() {
        assertThrows(ServiceException.class,
            () -> catalog.requireConfigurable("low_balance", NotifyOwnerScope.SELF));
        assertThrows(ServiceException.class,
            () -> catalog.requireConfigurable("sale_reported", NotifyOwnerScope.TENANT));
        assertThrows(ServiceException.class,
            () -> catalog.requireConfigurable("commission_daily", NotifyOwnerScope.SELF));
        assertThrows(ServiceException.class,
            () -> catalog.requireConfigurable("not_exists", NotifyOwnerScope.TENANT));
    }
}

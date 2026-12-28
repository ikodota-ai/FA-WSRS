package org.dromara.fawrs.risk;

import org.dromara.fawrs.risk.service.RiskTokenService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@Tag("dev")
class RiskTokenServiceTest {

    private final RiskTokenService tokenService = new RiskTokenService();

    @Test
    void generatesRandomRawTokenAndOnlyStoresSha256Hash() {
        String first = tokenService.generate();
        String second = tokenService.generate();

        assertFalse(first.isBlank());
        assertNotEquals(first, second);
        assertEquals(64, tokenService.hash(first).length());
        assertEquals(tokenService.hash(first), tokenService.hash(first));
        assertNotEquals(first, tokenService.hash(first));
    }
}

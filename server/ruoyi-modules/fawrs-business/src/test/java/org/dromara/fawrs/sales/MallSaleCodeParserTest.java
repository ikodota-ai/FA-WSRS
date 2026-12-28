package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.service.MallSaleCodeParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class MallSaleCodeParserTest {

    @Test
    void acceptsRawTraceValue() {
        MallSaleCodeParser.ParsedCode parsed = MallSaleCodeParser.parse(" BTXXD010002601 ");
        assertEquals("BTXXD010002601", parsed.value());
        assertNull(parsed.sign());
    }

    @Test
    void extractsValueAndSignFromUrl() {
        MallSaleCodeParser.ParsedCode parsed = MallSaleCodeParser.parse(
            "https://fawrs.example.com/fawrs/qrcode/claim?c=SY-0001%2F01&s=0123456789abcdef");
        assertEquals("SY-0001/01", parsed.value());
        assertEquals("0123456789abcdef", parsed.sign());
    }

    @Test
    void rejectsBlankAndUrlWithoutCode() {
        assertThrows(ServiceException.class, () -> MallSaleCodeParser.parse(" "));
        assertThrows(ServiceException.class, () -> MallSaleCodeParser.parse(
            "https://fawrs.example.com/claim?s=0123456789abcdef"));
    }
}

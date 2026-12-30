package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.service.WarehouseCodeInputParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class WarehouseCodeInputParserTest {

    private final WarehouseCodeInputParser parser = new WarehouseCodeInputParser();

    @Test
    void parsesUrlQueryAndBareCode() {
        WarehouseCodeInputParser.Parsed url = parser.parse(
            "https://host/fawrs/qrcode/landing?c=ABC001&s=SIG001");
        assertEquals("ABC001", url.uniqueValue());
        assertEquals("SIG001", url.sign());

        WarehouseCodeInputParser.Parsed query = parser.parse("c=ABC002&s=SIG002");
        assertEquals("ABC002", query.uniqueValue());
        assertEquals("SIG002", query.sign());

        WarehouseCodeInputParser.Parsed bare = parser.parse(" ABC003 ");
        assertEquals("ABC003", bare.uniqueValue());
        assertNull(bare.sign());
    }

    @Test
    void rejectsIncompleteOrMalformedInput() {
        assertMessage("https://host/x?c=ABC001", "参数不完整");
        assertMessage("s=ONLYSIG", "参数不完整");
        assertMessage(" ", "不能为空");
        assertMessage("https://host/x?c=%E0%A4%A&s=SIG", "编码无效");
    }

    private void assertMessage(String content, String expected) {
        ServiceException error = assertThrows(ServiceException.class, () -> parser.parse(content));
        assertTrue(error.getMessage().contains(expected), error.getMessage());
    }
}

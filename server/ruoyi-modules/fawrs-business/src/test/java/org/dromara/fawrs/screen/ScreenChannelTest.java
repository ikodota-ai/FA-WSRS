package org.dromara.fawrs.screen;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class ScreenChannelTest {

    @Test
    void blankDefaultsToAllAndNormalizesCase() {
        assertEquals(ScreenChannel.ALL, ScreenChannel.normalize(null));
        assertEquals(ScreenChannel.ALL, ScreenChannel.normalize("  "));
        assertEquals(ScreenChannel.MALL, ScreenChannel.normalize(" mall "));
    }

    @Test
    void allContainsThreeSaleChannels() {
        assertEquals(java.util.List.of("STORE", "WAREHOUSE", "MALL"),
            ScreenChannel.ALL.saleChannels());
        assertEquals(java.util.List.of("STORE"), ScreenChannel.STORE.saleChannels());
    }

    @Test
    void rejectsUnknownChannelInsteadOfSilentlyFallingBack() {
        assertThrows(ServiceException.class, () -> ScreenChannel.normalize("WHOLESALE"));
    }

    @Test
    void allQueryContainsExactlyTheThreeSaleChannels() {
        QueryWrapper<SaleOrder> wrapper = new QueryWrapper<>();

        ScreenOrderQuery.applyChannel(wrapper, ScreenChannel.ALL);

        assertTrue(wrapper.getSqlSegment().contains("business_channel IN"));
        assertEquals(3, wrapper.getParamNameValuePairs().size());
        assertTrue(wrapper.getParamNameValuePairs().containsValue("STORE"));
        assertTrue(wrapper.getParamNameValuePairs().containsValue("WAREHOUSE"));
        assertTrue(wrapper.getParamNameValuePairs().containsValue("MALL"));
    }
}

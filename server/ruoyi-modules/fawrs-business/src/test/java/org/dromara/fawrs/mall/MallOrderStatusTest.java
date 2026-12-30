package org.dromara.fawrs.mall;

import org.dromara.fawrs.mall.domain.MallOrder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dev")
class MallOrderStatusTest {

    @Test
    void derivesPartiallyAndFullyShipped() {
        assertThat(MallOrder.deriveStatus(5, 2, false)).isEqualTo(MallOrder.STATUS_PARTIAL);
        assertThat(MallOrder.deriveStatus(5, 5, false)).isEqualTo(MallOrder.STATUS_SHIPPED);
        assertThat(MallOrder.deriveStatus(5, 6, false)).isEqualTo(MallOrder.STATUS_SHIPPED);
        assertThat(MallOrder.deriveStatus(5, 2, true)).isEqualTo(MallOrder.STATUS_CLOSED);
    }
}

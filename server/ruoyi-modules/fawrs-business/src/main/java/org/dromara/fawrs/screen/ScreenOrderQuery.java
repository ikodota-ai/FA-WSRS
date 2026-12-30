package org.dromara.fawrs.screen;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.dromara.fawrs.sales.domain.SaleOrder;

final class ScreenOrderQuery {

    private ScreenOrderQuery() {
    }

    static void applyChannel(QueryWrapper<SaleOrder> wrapper, ScreenChannel channel) {
        wrapper.in("business_channel", channel.saleChannels());
    }
}

package org.dromara.fawrs.qrcode.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentEvent;

@Mapper
public interface QrcodePaymentEventMapper extends BaseMapper<QrcodePaymentEvent> {
}

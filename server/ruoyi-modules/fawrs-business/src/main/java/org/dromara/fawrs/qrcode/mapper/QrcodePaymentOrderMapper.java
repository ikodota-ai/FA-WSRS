package org.dromara.fawrs.qrcode.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;

@Mapper
public interface QrcodePaymentOrderMapper extends BaseMapper<QrcodePaymentOrder> {
}

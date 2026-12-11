package org.dromara.fawrs.qrcode.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface QrcodeItemSequenceMapper {

    @Insert("insert into qrcode_item_sequence(tenant_id, barcode, current_value, update_time) "
        + "values (#{tenantId}, #{barcode}, #{count}, now()) "
        + "on duplicate key update "
        + "current_value = current_value + #{count}, update_time = now()")
    int allocate(@Param("tenantId") String tenantId,
                 @Param("barcode") String barcode,
                 @Param("count") long count);

    @Select("select current_value from qrcode_item_sequence "
        + "where tenant_id = #{tenantId} and barcode = #{barcode}")
    Long currentValue(@Param("tenantId") String tenantId, @Param("barcode") String barcode);
}

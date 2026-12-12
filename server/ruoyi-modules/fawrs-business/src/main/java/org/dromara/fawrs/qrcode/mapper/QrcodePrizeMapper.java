package org.dromara.fawrs.qrcode.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.dromara.fawrs.qrcode.domain.QrcodePrize;

@Mapper
public interface QrcodePrizeMapper extends BaseMapper<QrcodePrize> {

    @Update("""
        update qrcode_prize
        set occupied_qty = occupied_qty + 1,
            update_time = now()
        where id = #{id}
          and tenant_id = #{tenantId}
          and status = '0'
          and occupied_qty < total_qty
        """)
    int occupy(@Param("tenantId") String tenantId, @Param("id") Long id);

    @Update("""
        update qrcode_prize
        set occupied_qty = greatest(occupied_qty - 1, 0),
            update_time = now()
        where id = #{id}
          and tenant_id = #{tenantId}
        """)
    int release(@Param("tenantId") String tenantId, @Param("id") Long id);
}

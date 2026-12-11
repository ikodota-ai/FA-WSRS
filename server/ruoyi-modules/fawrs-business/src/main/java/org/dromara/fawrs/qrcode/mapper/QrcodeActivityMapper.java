package org.dromara.fawrs.qrcode.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;

/**
 * QrcodeActivity Mapper
 */
@Mapper
public interface QrcodeActivityMapper extends BaseMapper<QrcodeActivity> {

    @Select("select id from qrcode_activity where id = #{id} for update")
    Long lockById(@Param("id") Long id);
}

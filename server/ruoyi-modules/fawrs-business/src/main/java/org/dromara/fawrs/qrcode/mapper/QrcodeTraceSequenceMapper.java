package org.dromara.fawrs.qrcode.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface QrcodeTraceSequenceMapper {

    @Update("update qrcode_trace_sequence "
        + "set current_value = last_insert_id(current_value + #{count}), update_time = now() where id = 1")
    int allocate(@Param("count") long count);

    @Select("select last_insert_id()")
    Long lastAllocatedEnd();
}

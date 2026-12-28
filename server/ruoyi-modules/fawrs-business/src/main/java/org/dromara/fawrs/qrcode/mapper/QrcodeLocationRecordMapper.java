package org.dromara.fawrs.qrcode.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.dromara.fawrs.qrcode.domain.QrcodeLocationRecord;

import java.time.LocalDateTime;

@Mapper
public interface QrcodeLocationRecordMapper extends BaseMapper<QrcodeLocationRecord> {

    @Select("""
        select * from qrcode_location_record
        where tenant_id = #{tenantId}
          and code_id = #{codeId}
          and cycle_id = #{cycleId}
          and bind_id = #{bindId}
          and status = 'AUTHORIZED'
          and create_time >= #{since}
        order by id desc
        limit 1
        """)
    QrcodeLocationRecord selectLatestAuthorized(@Param("tenantId") String tenantId,
                                                 @Param("codeId") Long codeId,
                                                 @Param("cycleId") Long cycleId,
                                                 @Param("bindId") Long bindId,
                                                 @Param("since") LocalDateTime since);
}

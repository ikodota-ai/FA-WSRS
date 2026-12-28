package org.dromara.fawrs.commission.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;

import java.util.List;

@Mapper
public interface StaffCommissionRecordMapper extends BaseMapper<StaffCommissionRecord> {

    @Select("select distinct tenant_id from staff_commission_record "
        + "where status in ('PENDING', 'AVAILABLE', 'FROZEN')")
    List<String> selectActiveTenantIds();
}

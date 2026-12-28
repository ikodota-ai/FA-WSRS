package org.dromara.fawrs.commission;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.fawrs.commission.domain.StaffCommissionRecovery;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecoveryMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutOrderMapper;
import org.dromara.fawrs.commission.service.CommissionQueryService;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class CommissionQueryServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecovery.class);
        TableInfoHelper.initTableInfo(assistant, Salesperson.class);
    }

    @Mock private StaffCommissionRecordMapper recordMapper;
    @Mock private StaffCommissionRecoveryMapper recoveryMapper;
    @Mock private StaffPayoutOrderMapper payoutMapper;
    @Mock private SalespersonMapper salespersonMapper;
    @InjectMocks private CommissionQueryService queryService;

    @Test
    void staffNameLookupAlwaysIncludesTenantPredicate() {
        StaffCommissionRecovery recovery = new StaffCommissionRecovery();
        recovery.setId(1L);
        recovery.setSalespersonId(55L);
        Page<StaffCommissionRecovery> page = new Page<>(1, 10);
        page.setRecords(List.of(recovery));
        page.setTotal(1);
        when(recoveryMapper.selectPage(any(), any())).thenReturn(page);
        Salesperson staff = new Salesperson();
        staff.setId(55L);
        staff.setName("王小花");
        when(salespersonMapper.selectList(any())).thenReturn(List.of(staff));

        queryService.recoveries("100001", null, null, new PageQuery(10, 1));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<Salesperson>> captor =
            ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(salespersonMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("tenant_id"));
    }
}

package org.dromara.fawrs.commission;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecord.class);
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecovery.class);
        TableInfoHelper.initTableInfo(assistant, Salesperson.class);
    }

    static Stream<Arguments> recordDateCombinations() {
        LocalDate startDate = LocalDate.of(2027, 1, 1);
        LocalDate endDate = LocalDate.of(2027, 1, 31);
        return Stream.of(
            Arguments.of("no dates", null, null, false, false),
            Arguments.of("start date only", startDate, null, true, false),
            Arguments.of("end date only", null, endDate, false, true),
            Arguments.of("both dates", startDate, endDate, true, true)
        );
    }

    @Mock private StaffCommissionRecordMapper recordMapper;
    @Mock private StaffCommissionRecoveryMapper recoveryMapper;
    @Mock private StaffPayoutOrderMapper payoutMapper;
    @Mock private SalespersonMapper salespersonMapper;
    @InjectMocks private CommissionQueryService queryService;

    @ParameterizedTest(name = "records supports {0}")
    @MethodSource("recordDateCombinations")
    void recordsSupportsEveryDateCombination(String caseName, LocalDate startDate, LocalDate endDate,
                                              boolean expectsStartBound, boolean expectsEndBound) {
        when(recordMapper.selectPage(any(), any()))
            .thenReturn(new Page<StaffCommissionRecord>(1, 10));

        var result = queryService.records("100001", 55L, null, null, null,
            startDate, endDate, new PageQuery(10, 1));

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<StaffCommissionRecord>> captor =
            ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(recordMapper).selectPage(any(), captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertEquals(expectsStartBound, sql.contains("create_time >="), caseName + "; sql=" + sql);
        assertEquals(expectsEndBound, sql.contains("create_time <="), caseName + "; sql=" + sql);
    }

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

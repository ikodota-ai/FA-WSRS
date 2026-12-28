package org.dromara.fawrs.org.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class SalespersonMallDistributionTest {

    @Mock
    private SalespersonMapper mapper;

    @Test
    void savesTrimmedDistributionId() {
        Salesperson existing = staff();
        when(mapper.selectById(11L)).thenReturn(existing);
        when(mapper.selectCount(any())).thenReturn(0L);
        SalespersonService service = new SalespersonService(mapper);

        service.updateMallDistribution("100001", 11L, 10L, " DIST-001 ");

        ArgumentCaptor<Salesperson> captor = ArgumentCaptor.forClass(Salesperson.class);
        verify(mapper).updateById(captor.capture());
        assertEquals("DIST-001", captor.getValue().getMallDistributionId());
    }

    @Test
    void rejectsDistributionIdUsedByAnotherStaff() {
        when(mapper.selectById(11L)).thenReturn(staff());
        when(mapper.selectCount(any())).thenReturn(1L);
        SalespersonService service = new SalespersonService(mapper);

        assertThrows(ServiceException.class,
            () -> service.updateMallDistribution("100001", 11L, 10L, "DIST-001"));
        verify(mapper, never()).updateById(any(Salesperson.class));
    }

    private Salesperson staff() {
        Salesperson staff = new Salesperson();
        staff.setId(11L);
        staff.setTenantId("100001");
        staff.setStoreId(10L);
        return staff;
    }
}

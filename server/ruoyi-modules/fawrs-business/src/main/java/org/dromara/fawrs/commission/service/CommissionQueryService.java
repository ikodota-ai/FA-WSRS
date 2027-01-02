package org.dromara.fawrs.commission.service;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffCommissionRecovery;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.dto.CommissionExportView;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecoveryMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutOrderMapper;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CommissionQueryService {

    private final StaffCommissionRecordMapper recordMapper;
    private final StaffCommissionRecoveryMapper recoveryMapper;
    private final StaffPayoutOrderMapper payoutMapper;
    private final SalespersonMapper salespersonMapper;

    public TableDataInfo<StaffCommissionRecord> records(String tenantId, Long salespersonId, Long storeId,
                                                         String status, String keyword,
                                                         LocalDate startDate, LocalDate endDate,
                                                         PageQuery pageQuery) {
        Page<StaffCommissionRecord> page = recordMapper.selectPage(pageQuery.build(),
            recordWrapper(tenantId, salespersonId, storeId, status, keyword, startDate, endDate));
        return TableDataInfo.build(page);
    }

    public List<CommissionExportView> exportRows(String tenantId, Long salespersonId, Long storeId,
                                                  String status, String keyword,
                                                  LocalDate startDate, LocalDate endDate) {
        List<StaffCommissionRecord> rows = recordMapper.selectList(
            recordWrapper(tenantId, salespersonId, storeId, status, keyword, startDate, endDate)
                .orderByDesc(StaffCommissionRecord::getId));
        return rows.stream().map(row -> {
            CommissionExportView view = BeanUtil.copyProperties(row, CommissionExportView.class);
            view.setTagPrice(row.getTagPrice() == null ? "0.00" : row.getTagPrice().toPlainString());
            view.setRate(row.getRate() == null ? null : row.getRate().toPlainString());
            view.setAmountYuan(fenToYuan(row.getAmountFen()));
            view.setDeductedYuan(fenToYuan(row.getDeductedFen()));
            return view;
        }).toList();
    }

    public TableDataInfo<StaffCommissionRecovery> recoveries(String tenantId, Long salespersonId,
                                                              String status, PageQuery pageQuery) {
        Page<StaffCommissionRecovery> page = recoveryMapper.selectPage(pageQuery.build(),
            new LambdaQueryWrapper<StaffCommissionRecovery>()
                .eq(StaffCommissionRecovery::getTenantId, tenantId)
                .eq(salespersonId != null, StaffCommissionRecovery::getSalespersonId, salespersonId)
                .eq(StringUtils.isNotBlank(status), StaffCommissionRecovery::getStatus, status)
                .orderByDesc(StaffCommissionRecovery::getId));
        fillStaffNames(tenantId, page.getRecords());
        return TableDataInfo.build(page);
    }

    public TableDataInfo<StaffPayoutOrder> payouts(String tenantId, Long salespersonId, String channel,
                                                    String status, PageQuery pageQuery) {
        Page<StaffPayoutOrder> page = payoutMapper.selectPage(pageQuery.build(),
            new LambdaQueryWrapper<StaffPayoutOrder>()
                .eq(StaffPayoutOrder::getTenantId, tenantId)
                .eq(salespersonId != null, StaffPayoutOrder::getSalespersonId, salespersonId)
                .eq(StringUtils.isNotBlank(channel), StaffPayoutOrder::getChannel, channel)
                .eq(StringUtils.isNotBlank(status), StaffPayoutOrder::getStatus, status)
                .orderByDesc(StaffPayoutOrder::getId));
        return TableDataInfo.build(page);
    }

    public List<Map<String, Object>> staffOptions(String tenantId) {
        List<Salesperson> staff = salespersonMapper.selectList(new LambdaQueryWrapper<Salesperson>()
            .eq(Salesperson::getTenantId, tenantId)
            .eq(Salesperson::getStatus, "0")
            .select(Salesperson::getId, Salesperson::getName, Salesperson::getStoreId)
            .orderByAsc(Salesperson::getId));
        return staff.stream().map(row -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", row.getId());
            item.put("name", row.getName());
            item.put("storeId", row.getStoreId());
            return item;
        }).toList();
    }

    private LambdaQueryWrapper<StaffCommissionRecord> recordWrapper(
        String tenantId, Long salespersonId, Long storeId, String status, String keyword,
        LocalDate startDate, LocalDate endDate) {
        LambdaQueryWrapper<StaffCommissionRecord> wrapper = new LambdaQueryWrapper<StaffCommissionRecord>()
            .eq(StaffCommissionRecord::getTenantId, tenantId)
            .eq(salespersonId != null, StaffCommissionRecord::getSalespersonId, salespersonId)
            .eq(storeId != null, StaffCommissionRecord::getStoreId, storeId)
            .eq(StringUtils.isNotBlank(status), StaffCommissionRecord::getStatus, status)
            .orderByDesc(StaffCommissionRecord::getId);
        if (startDate != null) {
            wrapper.ge(StaffCommissionRecord::getCreateTime, startDate.atStartOfDay());
        }
        if (endDate != null) {
            wrapper.le(StaffCommissionRecord::getCreateTime, endDate.atTime(23, 59, 59));
        }
        if (StringUtils.isNotBlank(keyword)) {
            wrapper.and(query -> query
                .like(StaffCommissionRecord::getOrderNo, keyword)
                .or().like(StaffCommissionRecord::getUniqueValue, keyword)
                .or().like(StaffCommissionRecord::getSalespersonName, keyword)
                .or().like(StaffCommissionRecord::getProductCode, keyword));
        }
        return wrapper;
    }

    private void fillStaffNames(String tenantId, List<StaffCommissionRecovery> rows) {
        Set<Long> ids = rows.stream().map(StaffCommissionRecovery::getSalespersonId)
            .filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, String> names = salespersonMapper.selectList(new LambdaQueryWrapper<Salesperson>()
                .eq(Salesperson::getTenantId, tenantId)
                .in(Salesperson::getId, ids))
            .stream()
            .collect(Collectors.toMap(Salesperson::getId, Salesperson::getName, (left, right) -> left));
        rows.forEach(row -> row.setSalespersonName(names.get(row.getSalespersonId())));
    }

    private String fenToYuan(Integer fen) {
        if (fen == null) {
            return "0.00";
        }
        return BigDecimal.valueOf(fen).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
            .toPlainString();
    }
}

package org.dromara.fawrs.sales.service;

import cn.hutool.core.util.RandomUtil;
import cn.idev.excel.FastExcel;
import cn.idev.excel.context.AnalysisContext;
import cn.idev.excel.event.AnalysisEventListener;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.sales.domain.SaleImportBatch;
import org.dromara.fawrs.sales.domain.SaleImportError;
import org.dromara.fawrs.sales.dto.MallSaleImportResult;
import org.dromara.fawrs.sales.dto.MallSaleImportRow;
import org.dromara.fawrs.sales.mapper.SaleImportBatchMapper;
import org.dromara.fawrs.sales.mapper.SaleImportErrorMapper;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.mapper.SysTenantMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class MallSaleImportService {

    private static final String[] HEADERS = {
        "外部订单号", "店员账号或分销员ID", "门店编码", "销售时间", "溯源码URL或码值", "备注"
    };
    private static final int MAX_ROWS = 10000;

    private final SaleImportBatchMapper batchMapper;
    private final SaleImportErrorMapper errorMapper;
    private final SysTenantMapper tenantMapper;
    private final MallSaleImportValidator validator;
    private final MallSaleOrderWriter writer;

    public MallSaleImportResult importExcel(InputStream inputStream, String fileName) {
        String tenantId = LoginHelper.getTenantId();
        String mchId = resolveMchId(tenantId);
        LocalDateTime now = LocalDateTime.now();
        SaleImportBatch batch = createBatch(tenantId, fileName, now);
        MallSaleImportResult result = baseResult(batch);
        try {
            List<MallSaleImportRow> rows = readRows(inputStream);
            batch.setTotalRows(rows.size());
            result.setTotalRows(rows.size());
            if (rows.isEmpty()) {
                throw new ServiceException("Excel 中没有销售数据");
            }
            validatorOutcomeAndWrite(tenantId, mchId, batch, result, rows, now);
        } catch (Exception exception) {
            log.warn("商城销售补报失败 batchId={}", batch.getId(), exception);
            String message = friendlyMessage(exception);
            markFailed(batch, result, message);
            addBatchError(tenantId, batch.getId(), message, now);
            result.setMessage(message);
        }
        batch.setUpdateTime(LocalDateTime.now());
        batchMapper.updateById(batch);
        return result;
    }

    private void validatorOutcomeAndWrite(String tenantId, String mchId, SaleImportBatch batch,
                                          MallSaleImportResult result, List<MallSaleImportRow> rows,
                                          LocalDateTime now) {
        MallSaleImportValidator.Outcome outcome = validator.validate(tenantId, mchId, rows, now);
        int duplicateCount = (int) outcome.groups().stream().filter(MallSaleImportValidator.OrderGroup::duplicate).count();
        result.setDuplicateCount(duplicateCount);
        batch.setDuplicateCount(duplicateCount);
        if (!outcome.issues().isEmpty()) {
            saveIssues(tenantId, batch.getId(), outcome.issues(), now);
            int errorCount = outcome.issues().size();
            result.setErrorCount(errorCount);
            result.setOrderCount(0);
            result.setStatus(SaleImportBatch.STATUS_FAILED);
            result.setMessage("校验失败，未生成任何销售单；请按错误行修正后重新导入");
            batch.setStatus(SaleImportBatch.STATUS_FAILED);
            batch.setErrorCount(errorCount);
            batch.setOrderCount(0);
            batch.setErrorMessage(StringUtils.left(result.getMessage(), 2000));
            result.setErrors(outcome.issues().stream().map(issue -> new MallSaleImportResult.RowError(
                issue.rowNumber(), issue.externalOrderNo(), issue.traceCode(), issue.message())).toList());
            return;
        }

        writer.write(tenantId, batch.getId(), mchId, outcome.groups(),
            LoginHelper.getUserId(), operatorName());
        int newOrderCount = outcome.groups().size() - duplicateCount;
        result.setOrderCount(newOrderCount);
        result.setErrorCount(0);
        result.setStatus(SaleImportBatch.STATUS_SUCCESS);
        result.setMessage(duplicateCount > 0
            ? "导入完成，新增 " + newOrderCount + " 单，幂等跳过 " + duplicateCount + " 单"
            : "导入完成，新增 " + newOrderCount + " 单");
        batch.setStatus(SaleImportBatch.STATUS_SUCCESS);
        batch.setOrderCount(newOrderCount);
        batch.setErrorCount(0);
        batch.setErrorMessage(null);
    }

    private List<MallSaleImportRow> readRows(InputStream inputStream) {
        List<MallSaleImportRow> rows = new ArrayList<>();
        FastExcel.read(inputStream, MallSaleImportRow.class, new AnalysisEventListener<MallSaleImportRow>() {
            @Override
            public void invoke(MallSaleImportRow row, AnalysisContext context) {
                if (rows.size() >= MAX_ROWS) {
                    throw new ServiceException("单次最多导入 " + MAX_ROWS + " 行，请拆分文件");
                }
                row.setRowNumber(context.readRowHolder().getRowIndex() + 1);
                rows.add(row);
            }

            @Override
            public void doAfterAllAnalysed(AnalysisContext context) {
            }
        }).sheet().doRead();
        return rows;
    }

    private String resolveMchId(String tenantId) {
        SysTenant tenant = tenantMapper.selectOne(new LambdaQueryWrapper<SysTenant>()
            .eq(SysTenant::getTenantId, tenantId)
            .last("limit 1"));
        if (tenant == null || StringUtils.isBlank(tenant.getMallMchId())) {
            throw new ServiceException("当前企业尚未绑定商城商户号，请联系平台在企业管理中配置");
        }
        return tenant.getMallMchId().trim();
    }

    private SaleImportBatch createBatch(String tenantId, String fileName, LocalDateTime now) {
        SaleImportBatch batch = new SaleImportBatch();
        batch.setTenantId(tenantId);
        batch.setBatchNo("MS" + now.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
            + RandomUtil.randomNumbers(4));
        batch.setFileName(StringUtils.left(fileName, 255));
        batch.setStatus(SaleImportBatch.STATUS_PROCESSING);
        batch.setTotalRows(0);
        batch.setOrderCount(0);
        batch.setDuplicateCount(0);
        batch.setErrorCount(0);
        batch.setOperatorId(LoginHelper.getUserId());
        batch.setOperatorName(StringUtils.left(operatorName(), 64));
        batch.setCreateTime(now);
        batch.setUpdateTime(now);
        batchMapper.insert(batch);
        return batch;
    }

    private String operatorName() {
        var loginUser = LoginHelper.getLoginUser();
        if (loginUser == null) {
            return LoginHelper.getUsername();
        }
        return StringUtils.defaultIfBlank(loginUser.getNickname(), loginUser.getUsername());
    }

    private MallSaleImportResult baseResult(SaleImportBatch batch) {
        MallSaleImportResult result = new MallSaleImportResult();
        result.setBatchId(batch.getId());
        result.setBatchNo(batch.getBatchNo());
        result.setStatus(batch.getStatus());
        return result;
    }

    private void saveIssues(String tenantId, Long batchId, List<MallSaleImportValidator.Issue> issues,
                            LocalDateTime now) {
        for (MallSaleImportValidator.Issue issue : issues) {
            insertError(tenantId, batchId, issue.rowNumber(), issue.externalOrderNo(),
                issue.traceCode(), issue.message(), now);
        }
    }

    private void addBatchError(String tenantId, Long batchId, String message, LocalDateTime now) {
        insertError(tenantId, batchId, null, null, null, StringUtils.left(message, 1000), now);
    }

    private void insertError(String tenantId, Long batchId, Integer rowNo, String orderNo,
                             String code, String message, LocalDateTime now) {
        SaleImportError error = new SaleImportError();
        error.setTenantId(tenantId);
        error.setBatchId(batchId);
        error.setRowNo(rowNo);
        error.setExternalOrderNo(StringUtils.left(orderNo, 80));
        error.setUniqueValue(StringUtils.left(code, 512));
        error.setErrorMessage(StringUtils.left(message, 1000));
        error.setCreateTime(now);
        errorMapper.insert(error);
    }

    private void markFailed(SaleImportBatch batch, MallSaleImportResult result, String message) {
        batch.setStatus(SaleImportBatch.STATUS_FAILED);
        batch.setErrorMessage(StringUtils.left(message, 2000));
        batch.setErrorCount(1);
        batch.setUpdateTime(LocalDateTime.now());
        result.setStatus(SaleImportBatch.STATUS_FAILED);
        result.setErrorCount(1);
        result.setMessage(message);
    }

    private String friendlyMessage(Exception exception) {
        if (exception instanceof ServiceException serviceException) {
            return serviceException.getMessage();
        }
        return "Excel 解析或销售写入失败：" + StringUtils.left(exception.getMessage(), 500);
    }

    public TableDataInfo<SaleImportBatch> page(PageQuery pageQuery) {
        Page<SaleImportBatch> page = batchMapper.selectPage(pageQuery.build(),
            new LambdaQueryWrapper<SaleImportBatch>()
                .eq(SaleImportBatch::getTenantId, LoginHelper.getTenantId())
                .orderByDesc(SaleImportBatch::getId));
        return TableDataInfo.build(page);
    }

    public Map<String, Object> detail(Long batchId) {
        String tenantId = LoginHelper.getTenantId();
        SaleImportBatch batch = batchMapper.selectOne(new LambdaQueryWrapper<SaleImportBatch>()
            .eq(SaleImportBatch::getId, batchId)
            .eq(SaleImportBatch::getTenantId, tenantId)
            .last("limit 1"));
        if (batch == null) {
            throw new ServiceException("导入批次不存在", 404);
        }
        List<SaleImportError> errors = errorMapper.selectList(new LambdaQueryWrapper<SaleImportError>()
            .eq(SaleImportError::getBatchId, batchId)
            .eq(SaleImportError::getTenantId, tenantId)
            .orderByAsc(SaleImportError::getRowNo)
            .orderByAsc(SaleImportError::getId));
        return Map.of("batch", batch, "errors", errors);
    }

    public void downloadTemplate(OutputStream outputStream) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("商城销售补报");
            Row header = sheet.createRow(0);
            CellStyle textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
            for (int index = 0; index < HEADERS.length; index++) {
                header.createCell(index).setCellValue(HEADERS[index]);
                sheet.setColumnWidth(index, 24 * 256);
                sheet.setDefaultColumnStyle(index, textStyle);
            }
            sheet.setColumnWidth(4, 52 * 256);
            sheet.createFreezePane(0, 1);

            Sheet guide = workbook.createSheet("填写说明");
            List<String> lines = List.of(
                "1. 一行只填写一枚溯源码；同一外部订单号可有多行。",
                "2. 外部订单号必填；相同订单重复导入且内容一致时幂等跳过，内容不一致会拒绝。",
                "3. 填写店员时以店员所属门店为准；未填写店员时必须填写门店编码，且不会产生默认店员或佣金归属。",
                "4. 店员列可填店员数字ID、商城分销员ID或租户内唯一姓名；姓名重复时请改用ID。",
                "5. 同一订单的门店、店员和销售时间必须一致；销售时间支持 yyyy-MM-dd HH:mm:ss、yyyy-MM-dd HH:mm、yyyy-MM-dd。",
                "6. 溯源码可粘贴纯码值或完整领奖URL；金额、商品和SKU以系统码快照为准。",
                "7. 整批任一行校验失败时不会生成任何销售单，也不会翻转溯源码或扣费。",
                "8. 单次最多 10000 行；外部订单号最长80字符。"
            );
            for (int index = 0; index < lines.size(); index++) {
                guide.createRow(index).createCell(0).setCellValue(lines.get(index));
            }
            guide.setColumnWidth(0, 110 * 256);
            workbook.write(outputStream);
        }
    }
}

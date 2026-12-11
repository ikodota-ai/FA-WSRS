package org.dromara.fawrs.qrcode.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.excel.utils.ExcelUtil;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.dto.QrcodeGenerateBody;
import org.dromara.fawrs.qrcode.dto.QrcodeScanLogView;
import org.dromara.fawrs.qrcode.dto.QrcodeScanQuery;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchMapper;
import org.dromara.fawrs.qrcode.service.QrcodeActivityService;
import org.dromara.fawrs.qrcode.service.QrcodeExportService;
import org.dromara.fawrs.qrcode.service.QrcodeGenerateService;
import org.dromara.fawrs.qrcode.service.QrcodeImportRow;
import org.dromara.fawrs.qrcode.service.QrcodeImportService;
import org.dromara.fawrs.qrcode.service.QrcodeRecordService;
import org.dromara.fawrs.qrcode.service.QrcodeSkuService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 活码营销（企业侧）：活动管理 + Excel 导入生成 + 批次 QR 下载/码值导出
 */
@RestController
@RequestMapping("/fawrs/qrcode")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:qrcode:list")
public class QrcodeController {

    private final QrcodeActivityService activityService;
    private final QrcodeImportService importService;
    private final QrcodeGenerateService generateService;
    private final QrcodeSkuService skuService;
    private final QrcodeExportService exportService;
    private final QrcodeRecordService recordService;
    private final QrcodeBatchMapper batchMapper;

    // ---------- 活动 ----------

    @GetMapping("/activity/page")
    public TableDataInfo<QrcodeActivity> activityPage(@RequestParam(required = false) String keyword,
                                                      @RequestParam(required = false) String status,
                                                      PageQuery pageQuery) {
        return activityService.page(keyword, status, pageQuery);
    }

    @GetMapping("/activity/{id}")
    public R<QrcodeActivity> activityDetail(@PathVariable Long id) {
        return R.ok(activityService.detail(id));
    }

    @GetMapping("/activity/rule-config")
    public R<Map<String, Object>> activityRuleConfig() {
        return R.ok(Map.of("minRedpackFen", activityService.minRedpackFen()));
    }

    @PostMapping("/activity")
    public R<Long> createActivity(@RequestBody QrcodeActivity body) {
        return R.ok("创建成功", activityService.create(body));
    }

    @PutMapping("/activity/{id}")
    public R<Void> editActivity(@PathVariable Long id, @RequestBody QrcodeActivity body) {
        activityService.edit(id, body);
        return R.ok();
    }

    @PutMapping("/activity/{id}/status/{status}")
    public R<Void> changeActivityStatus(@PathVariable Long id, @PathVariable String status) {
        activityService.changeStatus(id, status);
        return R.ok();
    }

    @DeleteMapping("/activity/{id}")
    public R<Void> deleteActivity(@PathVariable Long id) {
        activityService.delete(id);
        return R.ok();
    }

    // ---------- 批次与导入 ----------

    @GetMapping("/sku/options")
    public TableDataInfo<Map<String, Object>> skuOptions(@RequestParam(required = false) String keyword,
                                                         PageQuery pageQuery) {
        return skuService.pageOptions(keyword, pageQuery);
    }

    @GetMapping("/batch/page")
    public TableDataInfo<QrcodeBatch> batchPage(@RequestParam Long activityId, PageQuery pageQuery) {
        Page<QrcodeBatch> page = batchMapper.selectPage(pageQuery.build(), new LambdaQueryWrapper<QrcodeBatch>()
            .eq(QrcodeBatch::getActivityId, activityId)
            .orderByDesc(QrcodeBatch::getId));
        return TableDataInfo.build(page);
    }

    /**
     * Excel 导入生成（列：条码/数量/序号长度/批次号名称）
     */
    @PostMapping("/batch/import")
    public R<List<QrcodeBatch>> importBatch(@RequestParam Long activityId, @RequestPart("file") MultipartFile file)
        throws Exception {
        if (file == null || file.isEmpty()) {
            return R.fail("请上传 Excel 文件");
        }
        List<QrcodeImportRow> rows = ExcelUtil.importExcel(file.getInputStream(), QrcodeImportRow.class);
        return R.ok("导入完成", importService.importRows(activityId, rows, file.getOriginalFilename()));
    }

    @PostMapping("/batch/generate")
    @SaCheckPermission("fawrs:qrcode:edit")
    public R<Long> generateBatch(@RequestBody QrcodeGenerateBody body) {
        QrcodeBatch batch = generateService.generate(LoginHelper.getTenantId(), LoginHelper.getUserId(), body, null);
        return R.ok(batch.getId());
    }

    @PostMapping("/batch/generate-rows")
    @SaCheckPermission("fawrs:qrcode:edit")
    public R<List<QrcodeBatch>> generateBatchRows(@RequestBody QrcodeGenerateBody body) {
        return R.ok("生成成功", generateService.generateRows(
            LoginHelper.getTenantId(), LoginHelper.getUserId(), body));
    }

    /**
     * 批次 QR 码 PNG 打包 zip 下载（供印刷）
     */
    @RequestMapping(value = "/batch/{id}/qrcode.zip", method = {RequestMethod.GET, RequestMethod.POST})
    public void downloadQrZip(@PathVariable Long id, HttpServletResponse response) throws Exception {
        exportService.downloadQrZip(id, response);
    }

    /**
     * 码值 Excel 导出（唯一值/条码/顺序号/批次号名称）
     */
    @RequestMapping(value = "/batch/{id}/export", method = {RequestMethod.GET, RequestMethod.POST})
    public void exportCodes(@PathVariable Long id, HttpServletResponse response) {
        exportService.exportCodes(id, response);
    }

    // ---------- 扫码记录 ----------

    /**
     * 扫码记录分页（正常+异常留痕，防伪/防窜货数据资产）
     */
    @GetMapping("/scan-log/page")
    public TableDataInfo<QrcodeScanLogView> scanLogPage(@RequestParam(required = false) String uniqueValue,
                                                        QrcodeScanQuery query,
                                                    PageQuery pageQuery) {
        if (StringUtils.isNotBlank(uniqueValue)) {
            query.setKeyword(uniqueValue);
        }
        return recordService.scanPage(query, pageQuery);
    }
}

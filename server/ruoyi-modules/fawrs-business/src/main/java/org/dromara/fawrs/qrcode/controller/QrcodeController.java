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
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchMapper;
import org.dromara.fawrs.qrcode.service.QrcodeActivityService;
import org.dromara.fawrs.qrcode.service.QrcodeExportService;
import org.dromara.fawrs.qrcode.service.QrcodeImportRow;
import org.dromara.fawrs.qrcode.service.QrcodeImportService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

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
    private final QrcodeExportService exportService;
    private final QrcodeBatchMapper batchMapper;
    private final QrcodeScanLogMapper scanLogMapper;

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

    /**
     * 批次 QR 码 PNG 打包 zip 下载（供印刷）
     */
    @GetMapping("/batch/{id}/qrcode.zip")
    public void downloadQrZip(@PathVariable Long id, HttpServletResponse response) throws Exception {
        exportService.downloadQrZip(id, response);
    }

    /**
     * 码值 Excel 导出（唯一值/条码/顺序号/批次号名称）
     */
    @GetMapping("/batch/{id}/export")
    public void exportCodes(@PathVariable Long id, HttpServletResponse response) {
        exportService.exportCodes(id, response);
    }

    // ---------- 扫码记录 ----------

    /**
     * 扫码记录分页（正常+异常留痕，防伪/防窜货数据资产）
     */
    @GetMapping("/scan-log/page")
    public TableDataInfo<QrcodeScanLog> scanLogPage(@RequestParam(required = false) String uniqueValue,
                                                    @RequestParam(required = false) String scene,
                                                    @RequestParam(required = false) String result,
                                                    PageQuery pageQuery) {
        Page<QrcodeScanLog> page = scanLogMapper.selectPage(pageQuery.build(), new LambdaQueryWrapper<QrcodeScanLog>()
            .like(StringUtils.isNotBlank(uniqueValue), QrcodeScanLog::getUniqueValue, uniqueValue)
            .eq(StringUtils.isNotBlank(scene), QrcodeScanLog::getScene, scene)
            .eq(StringUtils.isNotBlank(result), QrcodeScanLog::getResult, result)
            .orderByDesc(QrcodeScanLog::getId));
        return TableDataInfo.build(page);
    }
}

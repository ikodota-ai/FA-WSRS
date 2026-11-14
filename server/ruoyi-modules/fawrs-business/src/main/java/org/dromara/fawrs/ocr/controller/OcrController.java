package org.dromara.fawrs.ocr.controller;

import cn.hutool.core.util.IdUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.integration.ocr.OcrService;
import org.dromara.fawrs.integration.storage.FileStorage;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * 门店端-OCR 报销售（拍吊牌识别 → 草稿，不落库；确认后与扫码共用提交流程）
 */
@RestController
@RequestMapping("/store-api/ocr")
@RequiredArgsConstructor
public class OcrController {

    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    private final OcrService ocrService;
    private final FileStorage fileStorage;

    /**
     * 吊牌识别：原图留存备查 + 返回结构化草稿（全部字段可人工修改）
     */
    @PostMapping("/recognize")
    public R<Map<String, Object>> recognize(@RequestParam("file") MultipartFile file) throws IOException {
        FawrsLoginHelper.current();
        if (file == null || file.isEmpty()) {
            throw new ServiceException("识别图片不能为空");
        }
        byte[] bytes = file.getBytes();
        if (bytes.length > MAX_IMAGE_BYTES) {
            throw new ServiceException("图片不能超过 10MB");
        }
        String ext = StringUtils.substringAfterLast(StringUtils.blankToDefault(file.getOriginalFilename(), ""), ".");
        if (StringUtils.isBlank(ext) || ext.length() > 5) {
            ext = "jpg";
        }
        String path = "ocr/" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy/MM"))
            + "/" + IdUtil.fastSimpleUUID() + "." + ext;
        String imageUrl = fileStorage.store(bytes, path);

        OcrService.TagRecognition tag = ocrService.recognizeTag(bytes);
        Map<String, Object> data = new HashMap<>();
        data.put("image", path);
        data.put("imageUrl", imageUrl);
        data.put("barcode", tag.barcode());
        data.put("productCode", tag.productCode());
        data.put("productName", tag.productName());
        data.put("colorName", tag.colorName());
        data.put("sizeNames", tag.sizeNames());
        data.put("retailPrice", tag.retailPrice());
        data.put("rawText", tag.rawText());
        data.put("mock", tag.mock());
        return R.ok(data);
    }
}

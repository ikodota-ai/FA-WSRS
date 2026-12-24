package org.dromara.fawrs.qrcode.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.Writer;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.dromara.common.core.utils.StringUtils;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

public final class QrcodeQrEncoder {

    private QrcodeQrEncoder() {
    }

    public static BitMatrix encode(Writer writer, String content, int size, String level) throws WriterException {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, errorCorrectionLevel(level));
        return writer.encode(content, BarcodeFormat.QR_CODE, size, size, hints);
    }

    private static ErrorCorrectionLevel errorCorrectionLevel(String level) {
        if (StringUtils.isBlank(level)) {
            return ErrorCorrectionLevel.L;
        }
        return ErrorCorrectionLevel.valueOf(level.trim().toUpperCase(Locale.ROOT));
    }
}

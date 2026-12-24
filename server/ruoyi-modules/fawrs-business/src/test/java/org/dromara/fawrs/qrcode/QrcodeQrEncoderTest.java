package org.dromara.fawrs.qrcode;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.Writer;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.dromara.fawrs.qrcode.service.QrcodeQrEncoder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("dev")
class QrcodeQrEncoderTest {

    @Test
    void blankLevelUsesLegacyErrorCorrectionL() throws Exception {
        RecordingWriter writer = new RecordingWriter();

        QrcodeQrEncoder.encode(writer, "https://example.com/SY0001", 240, null);

        assertEquals(ErrorCorrectionLevel.L, writer.hints.get(EncodeHintType.ERROR_CORRECTION));
    }

    @Test
    void passesConfiguredErrorCorrectionLevelToZxing() throws Exception {
        RecordingWriter writer = new RecordingWriter();

        QrcodeQrEncoder.encode(writer, "https://example.com/SY0001", 240, "H");

        assertEquals(ErrorCorrectionLevel.H, writer.hints.get(EncodeHintType.ERROR_CORRECTION));
    }

    private static class RecordingWriter implements Writer {
        private Map<EncodeHintType, ?> hints;

        @Override
        public BitMatrix encode(String contents, BarcodeFormat format, int width, int height) throws WriterException {
            return encode(contents, format, width, height, null);
        }

        @Override
        public BitMatrix encode(String contents, BarcodeFormat format, int width, int height,
                                Map<EncodeHintType, ?> hints) throws WriterException {
            this.hints = hints;
            return new BitMatrix(1, 1);
        }
    }
}

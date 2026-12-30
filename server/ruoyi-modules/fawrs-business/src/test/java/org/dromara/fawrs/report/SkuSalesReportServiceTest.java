package org.dromara.fawrs.report;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dev")
class SkuSalesReportServiceTest {

    private final SkuSalesReportService service = new SkuSalesReportService(
        null, null, null, null, null);

    @Test
    void aggregatesNetTotalAndColorSizeMatrix() {
        List<SkuSalesRow> rows = List.of(
            new SkuSalesRow("A1", "鞋垫", "巴图熊", "均色", "26", "B1", 5, 2, 3),
            new SkuSalesRow("A1", "鞋垫", "巴图熊", "均色", "27", "B2", 4, 0, 4));

        Map<String, Map<String, Integer>> matrix = service.matrix(rows);

        assertThat(matrix.get("均色").get("26")).isEqualTo(3);
        assertThat(matrix.get("均色").get("27")).isEqualTo(4);
        assertThat(service.totalNet(rows)).isEqualTo(7);
    }
}

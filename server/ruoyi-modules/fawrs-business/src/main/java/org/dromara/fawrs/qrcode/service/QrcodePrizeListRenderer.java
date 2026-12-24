package org.dromara.fawrs.qrcode.service;

import org.dromara.fawrs.qrcode.dto.CustomerPrizeView;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class QrcodePrizeListRenderer {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public String render(LandingModel.Brand brand, List<CustomerPrizeView> prizes, String activeStatus) {
        String color = brand.color() == null ? "#2b6cb0" : brand.color();
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
            .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            .append("<title>我的奖品 - ").append(escape(brand.name())).append("</title></head>")
            .append("<body style=\"margin:0;background:#f5f6fa;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif\">")
            .append("<div style=\"background:").append(escape(color)).append(";color:#fff;padding:26px 20px\">")
            .append("<div style=\"font-size:20px;font-weight:600\">我的奖品</div>")
            .append("<div style=\"margin-top:6px;font-size:13px;opacity:.85\">").append(escape(brand.name()))
            .append(" · 每件商品单独领取</div></div>")
            .append("<div style=\"display:flex;gap:8px;padding:14px 16px 0;font-size:13px\">")
            .append(filter("", "全部", activeStatus, color))
            .append(filter("WAIT_CLAIM", "待领取", activeStatus, color))
            .append(filter("CLAIMED", "已领取", activeStatus, color))
            .append("</div><div style=\"padding:14px 16px 28px\">");
        if (prizes.isEmpty()) {
            html.append("<div style=\"background:#fff;border-radius:14px;padding:42px 20px;text-align:center;color:#8a8f99\">")
                .append("当前还没有关联的溯源码<br><span style=\"font-size:12px\">请扫描商品吊牌上的溯源二维码</span></div>");
        } else {
            for (CustomerPrizeView prize : prizes) {
                html.append(card(prize, color));
            }
        }
        html.append("</div><div style=\"text-align:center;color:#a0a4ab;font-size:12px;padding-bottom:24px\">")
            .append("一物一码 · 正品保障</div></body></html>");
        return html.toString();
    }

    private String filter(String value, String text, String active, String color) {
        boolean selected = value.equals(active == null ? "" : active);
        String background = selected ? color : "#fff";
        String foreground = selected ? "#fff" : "#606266";
        return "<a href=\"/fawrs/qrcode/prizes?status=" + escape(value)
            + "\" style=\"padding:7px 14px;border-radius:16px;text-decoration:none;background:"
            + escape(background) + ";color:" + escape(foreground) + "\">" + escape(text) + "</a>";
    }

    private String card(CustomerPrizeView prize, String color) {
        String product = joinProduct(prize);
        String statusColor = switch (prize.displayStatus()) {
            case "WAIT_CLAIM" -> "#1f8a4c";
            case "CLAIMED", "CLAIMED_RETURNED" -> "#6b7280";
            case "RETURNED" -> "#c0392b";
            default -> "#b96a1b";
        };
        StringBuilder card = new StringBuilder();
        card.append("<div style=\"background:#fff;border-radius:14px;padding:18px;margin-bottom:12px;box-shadow:0 3px 12px rgba(31,35,41,.05)\">")
            .append("<div style=\"display:flex;justify-content:space-between;gap:12px;align-items:flex-start\">")
            .append("<div style=\"font-size:16px;font-weight:600;color:#1f2329;line-height:1.5\">")
            .append(escape(product)).append("</div><div style=\"flex:none;font-size:12px;color:")
            .append(statusColor).append("\">").append(escape(prize.statusText())).append("</div></div>")
            .append("<div style=\"margin-top:10px;font-size:12px;color:#8a8f99;word-break:break-all\">溯源码：")
            .append(escape(prize.traceCode())).append("</div>");
        if (prize.winnerCurrentCustomer() && prize.claimAmountFen() != null) {
            card.append("<div style=\"margin-top:12px;color:#d4380d;font-size:20px;font-weight:700\">¥")
                .append(fenToYuan(prize.claimAmountFen())).append("</div>");
        }
        if (prize.claimTime() != null) {
            card.append("<div style=\"margin-top:8px;font-size:12px;color:#8a8f99\">领取时间：")
                .append(format(prize.claimTime())).append("</div>");
        }
        if (prize.returnTime() != null) {
            card.append("<div style=\"margin-top:6px;font-size:12px;color:#c0392b\">退货标记时间：")
                .append(format(prize.returnTime())).append("</div>");
        }
        card.append("<a href=\"").append(escape(prize.detailUrl()))
            .append("\" style=\"display:block;margin-top:14px;height:40px;line-height:40px;text-align:center;border-radius:20px;background:")
            .append(escape(color)).append(";color:#fff;text-decoration:none;font-size:14px\">查看详情</a>")
            .append("</div>");
        return card.toString();
    }

    private String joinProduct(CustomerPrizeView prize) {
        StringBuilder name = new StringBuilder();
        if (prize.productName() != null && !prize.productName().isBlank()) {
            name.append(prize.productName());
        } else {
            name.append("商品");
        }
        if (prize.colorName() != null && !prize.colorName().isBlank()) {
            name.append(" · ").append(prize.colorName());
        }
        if (prize.sizeName() != null && !prize.sizeName().isBlank()) {
            name.append(" · ").append(prize.sizeName());
        }
        return name.toString();
    }

    private String fenToYuan(int fen) {
        return String.format("%.2f", fen / 100.0);
    }

    private String format(LocalDateTime time) {
        return time == null ? "" : time.format(TIME_FORMAT);
    }

    private String escape(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;");
    }
}

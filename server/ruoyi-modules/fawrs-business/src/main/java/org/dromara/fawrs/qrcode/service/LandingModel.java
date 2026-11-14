package org.dromara.fawrs.qrcode.service;

import java.util.List;

/**
 * 领奖落地/领奖页模型（控制器渲染 HTML）
 *
 * @param theme       ok可领取 / warn提示 / error异常
 * @param title       主标题
 * @param detail      副文案
 * @param traceLines  溯源信息行（正品凭证感）
 * @param brandName   品牌名
 * @param logo        品牌logo URL
 * @param themeColor  主题色
 * @param actionUrl   动作链接（GET 跳转 或 表单 POST 地址）
 * @param actionText  动作按钮文案
 * @param actionPost  动作是否 POST 表单
 * @param actionHidden 表单隐藏字段（c/s/uid）
 */
public record LandingModel(String theme, String title, String detail, List<String> traceLines,
                           String brandName, String logo, String themeColor,
                           String actionUrl, String actionText, boolean actionPost,
                           List<String[]> actionHidden, String contactQrUrl) {

    public static LandingModel of(String theme, String title, String detail, List<String> traceLines,
                                  Brand brand) {
        return new LandingModel(theme, title, detail, traceLines, brand.name(), brand.logo(), brand.color(),
            null, null, false, List.of(), null);
    }

    public LandingModel withAction(String url, String text, boolean post, List<String[]> hidden) {
        return new LandingModel(theme, title, detail, traceLines, brandName, logo, themeColor, url, text, post,
            hidden, contactQrUrl);
    }

    /** 真实「联系我」二维码引导（wework 凭证就绪时替代 Mock 按钮） */
    public LandingModel withContactQr(String qrUrl) {
        return new LandingModel(theme, title, detail, traceLines, brandName, logo, themeColor, null, null, false,
            List.of(), qrUrl);
    }

    /**
     * 品牌展示（租户品牌配置，缺省兜底）
     */
    public record Brand(String name, String logo, String color) {
        public static Brand fallback() {
            return new Brand("品牌官方", null, "#2b6cb0");
        }
    }
}

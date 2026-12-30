package org.dromara.fawrs.screen;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 批发商销售大屏（批发商后台）
 */
@RestController
@RequestMapping("/fawrs/screen")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:screen:stats")
public class ScreenController {

    private final ScreenService screenService;
    private final ScreenEventService screenEventService;

    /**
     * 大屏实时聚合（5s 缓存；前端 5s 轮询）
     */
    @GetMapping("/stats")
    public R<Map<String, Object>> stats(@RequestParam(required = false) String channel) {
        return R.ok(screenService.stats(channel));
    }

    @GetMapping("/events")
    public R<List<ScreenEventView>> events(
        @RequestParam(required = false) String channel,
        @RequestParam(defaultValue = "30") int limit,
        @RequestParam(required = false) String direction) {
        return R.ok(screenEventService.recent(channel, limit, direction));
    }

    @GetMapping("/mall-events")
    public R<List<ScreenEventView>> mallEvents(
        @RequestParam(defaultValue = "20") int limit) {
        int safeLimit = Math.max(1, Math.min(100, limit));
        return R.ok(screenEventService.recent("MALL", safeLimit, "ALL"));
    }
}

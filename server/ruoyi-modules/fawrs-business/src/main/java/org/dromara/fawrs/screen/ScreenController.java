package org.dromara.fawrs.screen;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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

    /**
     * 大屏实时聚合（5s 缓存；前端 5s 轮询）
     */
    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(screenService.stats());
    }
}

package org.dromara.fawrs.notify.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.service.NotifyInboxService;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.notify.service.NotifyPreferenceService;
import org.dromara.fawrs.notify.service.NotifyPreferenceService.SaveStorePreference;
import org.dromara.fawrs.notify.service.NotifyPreferenceService.StorePreferenceView;
import org.dromara.fawrs.notify.service.NotifyPrincipalResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/store-api/notify")
public class StoreNotifyController {

    private final NotifyInboxService inboxService;
    private final MpSubscribeService subscribeService;
    private final NotifyPreferenceService preferenceService;

    @GetMapping("/preferences")
    public R<StorePreferenceView> preferences(@RequestParam(required = false) Long storeId) {
        return R.ok(preferenceService.storePreferences(FawrsLoginHelper.current(), storeId));
    }

    @PutMapping("/preferences")
    public R<StorePreferenceView> savePreferences(@RequestBody SaveStorePreference body) {
        return R.ok(preferenceService.saveStorePreference(FawrsLoginHelper.current(), body));
    }

    @GetMapping
    public TableDataInfo<NotifyLog> page(@RequestParam(required = false, defaultValue = "false") boolean unreadOnly,
                                         PageQuery pageQuery) {
        return inboxService.page(currentPrincipal(), unreadOnly, pageQuery);
    }

    @GetMapping("/unread-count")
    public R<Map<String, Long>> unreadCount() {
        return R.ok(Map.of("unreadCount", inboxService.unreadCount(currentPrincipal())));
    }

    @PostMapping("/{id}/read")
    public R<Void> markRead(@PathVariable Long id) {
        inboxService.markRead(currentPrincipal(), id);
        return R.ok();
    }

    @PostMapping("/read-all")
    public R<Map<String, Integer>> readAll() {
        return R.ok(Map.of("updated", inboxService.readAll(currentPrincipal())));
    }

    @PostMapping("/subscribe")
    public R<Map<String, Integer>> subscribe(@RequestBody SubscribeBody body) {
        if (body == null) {
            return R.fail("订阅结果不能为空");
        }
        return R.ok(subscribeService.bindAndAccept(currentPrincipal().tenantId(), currentPrincipal(),
            body.code(), body.scenes() == null ? Map.of() : body.scenes()));
    }

    @GetMapping("/subscribe-templates")
    public R<List<MpSubscribeService.SubscribeOption>> subscribeTemplates() {
        return R.ok(subscribeService.subscriptionOptions(currentPrincipal().tenantId()));
    }

    public record SubscribeBody(String code, Map<String, String> scenes) {
    }

    private NotifyPrincipal currentPrincipal() {
        NotifyPrincipal principal = NotifyPrincipalResolver.fromStore(FawrsLoginHelper.current());
        if (principal == null) {
            throw new IllegalStateException("通知主体解析失败");
        }
        return principal;
    }
}

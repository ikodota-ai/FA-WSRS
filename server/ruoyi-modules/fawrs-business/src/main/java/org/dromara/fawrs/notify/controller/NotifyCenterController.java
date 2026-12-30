package org.dromara.fawrs.notify.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.domain.NotifyBot;
import org.dromara.fawrs.notify.domain.NotifyMpTemplate;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.notify.service.NotifyBotService;
import org.dromara.fawrs.notify.service.NotifyDeliveryService;
import org.dromara.fawrs.notify.service.NotifyDirectoryService;
import org.dromara.fawrs.notify.service.NotifyReceiverService;
import org.dromara.fawrs.notify.service.NotifySensitive;
import org.dromara.common.satoken.utils.LoginHelper;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/notify")
public class NotifyCenterController {

    private final NotifyDirectoryService directoryService;
    private final NotifyReceiverService receiverService;
    private final NotifyDeliveryService deliveryService;
    private final NotifyBotService botService;
    private final MpSubscribeService subscribeService;

    @SaCheckPermission("fawrs:notify:list")
    @GetMapping("/principals")
    public R<List<NotifyDirectoryService.ResolvedPrincipal>> principals(
        @RequestParam(required = false) String type,
        @RequestParam(required = false) String keyword) {
        return R.ok(directoryService.options(LoginHelper.getTenantId(), type, keyword));
    }

    @SaCheckPermission("fawrs:notify:list")
    @GetMapping("/receivers")
    public R<List<NotifyReceiver>> receivers() {
        return R.ok(receiverService.list(LoginHelper.getTenantId()));
    }

    @SaCheckPermission("fawrs:notify:config")
    @PostMapping("/receivers")
    public R<NotifyReceiver> saveReceiver(@RequestBody NotifyReceiver body) {
        NotifyReceiver saved = receiverService.save(LoginHelper.getTenantId(), body);
        saved.setMpOpenid(NotifySensitive.maskOpenid(saved.getMpOpenid()));
        return R.ok(saved);
    }

    @SaCheckPermission("fawrs:notify:config")
    @DeleteMapping("/receivers/{id}")
    public R<Void> deleteReceiver(@PathVariable Long id) {
        receiverService.delete(LoginHelper.getTenantId(), id);
        return R.ok();
    }

    @SaCheckPermission("fawrs:notify:send")
    @PostMapping("/send")
    public R<Map<String, Object>> send(@RequestBody SendBody body) {
        if (body == null) {
            return R.fail("通知内容不能为空");
        }
        if ((body.receiverIds() == null || body.receiverIds().isEmpty())
            && (body.botIds() == null || body.botIds().isEmpty())) {
            return R.fail("请至少选择一个接收人或机器人群");
        }
        String tenantId = LoginHelper.getTenantId();
        Map<String, Object> result = new java.util.LinkedHashMap<>(deliveryService.sendManual(
            tenantId, body.receiverIds(), body.title(), body.content(), body.link()));
        if (body.botIds() != null && !body.botIds().isEmpty()) {
            botService.sendSelected(tenantId, body.botIds(), body.title(), body.content(),
                (String) result.get("batchNo"));
            result.put("bots", body.botIds().size());
        }
        return R.ok(result);
    }

    @SaCheckPermission("fawrs:notify:list")
    @GetMapping("/bots")
    public R<List<NotifyBot>> bots() {
        return R.ok(botService.list(LoginHelper.getTenantId()));
    }

    @SaCheckPermission("fawrs:notify:config")
    @PostMapping("/bots")
    public R<NotifyBot> saveBot(@RequestBody NotifyBot body) {
        return R.ok(botService.save(LoginHelper.getTenantId(), body));
    }

    @SaCheckPermission("fawrs:notify:config")
    @DeleteMapping("/bots/{id}")
    public R<Void> deleteBot(@PathVariable Long id) {
        botService.delete(LoginHelper.getTenantId(), id);
        return R.ok();
    }

    @SaCheckPermission("fawrs:notify:send")
    @PostMapping("/bots/{id}/test")
    public R<Void> testBot(@PathVariable Long id) {
        botService.testSend(LoginHelper.getTenantId(), id);
        return R.ok();
    }

    @SaCheckPermission("fawrs:notify:list")
    @GetMapping("/mp-templates")
    public R<List<NotifyMpTemplate>> templates() {
        return R.ok(subscribeService.templates(LoginHelper.getTenantId()));
    }

    @SaCheckPermission("fawrs:notify:config")
    @PostMapping("/mp-templates")
    public R<NotifyMpTemplate> saveTemplate(@RequestBody NotifyMpTemplate body) {
        return R.ok(subscribeService.saveTemplate(LoginHelper.getTenantId(), body));
    }

    public record SendBody(List<Long> receiverIds, List<Long> botIds,
                           String title, String content, String link) {
    }
}

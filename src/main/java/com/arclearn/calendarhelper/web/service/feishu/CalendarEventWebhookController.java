package com.arclearn.calendarhelper.web.controller.feishu;

import com.arclearn.calendarhelper.application.calendar.CalendarIncrementalSyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 飞书日历相关事件订阅回调入口（增量同步链路占位）。
 * <p>
 * 在飞书开放平台配置「请求地址」指向 {@code POST /feishu/webhook/calendar/events}；首次保存订阅时会下发 challenge，
 * 由 {@link CalendarIncrementalSyncService} 回显。
 */
@RestController
@RequestMapping("/feishu/webhook/calendar")
@RequiredArgsConstructor
@Tag(name = "飞书日历 Webhook", description = "日历事件订阅回调（增量同步占位）")
public class CalendarEventWebhookController {

    private final CalendarIncrementalSyncService calendarIncrementalSyncService;

    /**
     * 接收飞书推送的日历事件或 URL 校验载荷。
     *
     * @param rawBody 原始 JSON 字符串
     * @return 校验场景下返回 {@code {"challenge":"..."}}；普通事件可为空 JSON
     * 异常处理：由应用服务内部兜底日志并返回空 map，接口保持 200 响应。
     */
    @PostMapping(value = "/events", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "日历事件订阅回调", description = "飞书事件订阅 HTTP 推送；含 challenge 时回显")
    public Map<String, String> onCalendarEvent(@RequestBody String rawBody) {
        return calendarIncrementalSyncService.handleRawEventPayload(rawBody);
    }
}

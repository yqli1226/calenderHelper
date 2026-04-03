package com.arclearn.calendarhelper.tools.feishu;

import com.arclearn.calendarhelper.application.calendar.CalendarApplicationService;
import com.arclearn.calendarhelper.application.calendar.CalendarQueryException;
import com.arclearn.calendarhelper.common.dto.CalendarEventDTO;
import com.arclearn.calendarhelper.infrastructure.feishu.context.LarkContextHolder;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 飞书日历 LangChain4j 工具：仅做参数归一化并委托 {@link CalendarApplicationService}。
 * <p>
 * 本类仅在飞书 IM 消息处理链路中、{@link LarkContextHolder} 已为当前请求设置用户 {@code open_id} 时行为正确；
 * 上下文由 {@link com.arclearn.calendarhelper.infrastructure.feishu.FeishuMessageHandler} 在调用 Agent 前后 set/clear。
 * 端到端分层与时序见项目文档 {@code docs/Tool实现约定.md}；已提供按日/按范围查询、创建、删除、更新、单条查询、闲忙与循环创建等工具方法。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FeishuCalendarTool {

    private static final DateTimeFormatter LOCAL_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter LOCAL_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final CalendarApplicationService calendarApplicationService;

    /**
     * 查询指定日期的日程列表；日期为空则查询今天（上海时区）。
     *
     * @param date 查询日期，格式 {@code YYYY-MM-DD}；可空
     * @return 结构化日程列表
     * @throws CalendarQueryException 当日期格式非法或下游查询失败时抛出
     */
    @Tool("查询指定日期的日历日程列表。日期参数可为空，空则表示今天，格式为 YYYY-MM-DD。")
    public List<CalendarEventDTO> listEvents(@P("查询日期 YYYY-MM-DD，可留空表示今天") String date) {
        String openId = LarkContextHolder.getOpenId();
        var localDate = calendarApplicationService.resolveLocalDateOrToday(
                date == null ? "" : date);
        log.info("Agent Tool listEvents openId={} date={}", openId, localDate);
        return calendarApplicationService.listEventsByLocalDate(openId, localDate);
    }

    /**
     * 创建日程（最小字段：标题 + 起止本地时间，时区为 Asia/Shanghai）。
     *
     * @param title     日程标题
     * @param startTime 开始时间，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @param endTime   结束时间，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @return 创建成功文案（含 eventId）
     * @throws CalendarQueryException 当时间格式非法或创建失败时抛出
     */
    @Tool("在飞书日历中创建一个新日程。时间格式为 yyyy-MM-dd HH:mm:ss（上海时区）。")
    public String createEvent(
            @P("日程标题") String title,
            @P("开始时间，示例：2026-01-19 14:00:00") String startTime,
            @P("结束时间，示例：2026-01-19 15:00:00") String endTime) {
        String openId = LarkContextHolder.getOpenId();
        LocalDateTime start = parseDateTime(startTime);
        LocalDateTime end = parseDateTime(endTime);
        log.info("Agent Tool createEvent openId={} title={}", openId, title);
        return calendarApplicationService.createMinimalEvent(openId, title, start, end);
    }

    /**
     * 删除主日历中的日程。
     *
     * @param eventId         日程 ID（飞书 event_id）
     * @param notifyAttendees 是否通知参与者，可填 true/false
     * @return 删除成功文案
     * @throws CalendarQueryException 当参数非法或删除失败时抛出
     */
    @Tool("删除飞书主日历中的一条日程。需要提供日程 event_id。notifyAttendees 为 true 时会通知参与者。")
    public String deleteEvent(
            @P("日程 event_id，例如 xxx_0") String eventId,
            @P("是否通知参与者，true 或 false") String notifyAttendees) {
        String openId = LarkContextHolder.getOpenId();
        boolean notify = notifyAttendees != null
                && ("true".equalsIgnoreCase(notifyAttendees.trim()) || "yes".equalsIgnoreCase(notifyAttendees.trim()));
        log.info("Agent Tool deleteEvent openId={} eventId={} notify={}", openId, eventId, notify);
        return calendarApplicationService.deleteCalendarEvent(openId, eventId, notify);
    }

    /**
     * 更新主日历日程的标题与/或起止时间。
     * <p>
     * 若只改标题，时间与标题参数可传空字符串；若改时间须同时提供开始与结束时间字符串。
     *
     * @param eventId   日程 ID（飞书 event_id）
     * @param title     新标题，不改可传空
     * @param startTime 新开始时间，格式 {@code yyyy-MM-dd HH:mm:ss}，不改可传空
     * @param endTime   新结束时间，格式 {@code yyyy-MM-dd HH:mm:ss}，不改可传空
     * @return 更新成功文案
     * @throws CalendarQueryException 当参数组合非法、时间格式非法或更新失败时抛出
     */
    @Tool("更新飞书主日历中的一条日程。event_id 必填。title 可空表示不改标题。"
            + "startTime/endTime 使用 yyyy-MM-dd HH:mm:ss（上海），若改时间则两者都要填；都不改时间可传空字符串。")
    public String updateEvent(
            @P("日程 event_id") String eventId,
            @P("新标题，不改则传空字符串") String title,
            @P("新开始时间 yyyy-MM-dd HH:mm:ss，不改则空字符串") String startTime,
            @P("新结束时间 yyyy-MM-dd HH:mm:ss，不改则空字符串") String endTime) {
        String openId = LarkContextHolder.getOpenId();
        String t = blankToNull(title);
        LocalDateTime start = blankToNull(startTime) == null ? null : parseDateTime(startTime.trim());
        LocalDateTime end = blankToNull(endTime) == null ? null : parseDateTime(endTime.trim());
        log.info("Agent Tool updateEvent openId={} eventId={}", openId, eventId);
        return calendarApplicationService.patchCalendarEvent(openId, eventId, t, start, end);
    }

    /**
     * 按 event_id 获取单条日程详情。
     *
     * @param eventId 日程 ID（飞书 event_id）
     * @return 日程详情 DTO
     * @throws CalendarQueryException 当 eventId 为空或查询失败时抛出
     */
    @Tool("根据 event_id 获取单条飞书日程详情（标题、时间等）。")
    public CalendarEventDTO getEvent(@P("日程 event_id") String eventId) {
        String openId = LarkContextHolder.getOpenId();
        log.info("Agent Tool getEvent openId={} eventId={}", openId, eventId);
        return calendarApplicationService.getCalendarEvent(openId, eventId);
    }

    /**
     * 按日期范围列出日程（含起止日，上海时区）。
     *
     * @param startDate 开始日期，格式 {@code YYYY-MM-DD}
     * @param endDate   结束日期，格式 {@code YYYY-MM-DD}
     * @return 区间内日程列表
     * @throws CalendarQueryException 当日期格式非法或范围查询失败时抛出
     */
    @Tool("查询从 startDate 到 endDate（含）之间的飞书主日历日程列表，格式均为 YYYY-MM-DD。")
    public List<CalendarEventDTO> listEventsInDateRange(
            @P("开始日期 YYYY-MM-DD") String startDate,
            @P("结束日期 YYYY-MM-DD") String endDate) {
        String openId = LarkContextHolder.getOpenId();
        LocalDate start = LocalDate.parse(startDate.trim(), LOCAL_DATE);
        LocalDate end = LocalDate.parse(endDate.trim(), LOCAL_DATE);
        log.info("Agent Tool listEventsInDateRange openId={} {}..{}", openId, start, end);
        return calendarApplicationService.listEventsByLocalDateRange(openId, start, end);
    }

    /**
     * 查询当前用户在时间窗内的闲忙信息（返回 JSON 字符串）。
     *
     * @param startTime 开始时间，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @param endTime   结束时间，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @return 闲忙响应 JSON 字符串
     * @throws CalendarQueryException 当时间格式非法、跨度超限或查询失败时抛出
     */
    @Tool("查询当前用户在给定时间范围内的闲忙（忙闲块），时间格式为 yyyy-MM-dd HH:mm:ss（上海时区）。跨度不宜超过约两周。")
    public String queryFreeBusy(
            @P("开始时间 yyyy-MM-dd HH:mm:ss") String startTime,
            @P("结束时间 yyyy-MM-dd HH:mm:ss") String endTime) {
        String openId = LarkContextHolder.getOpenId();
        LocalDateTime start = parseDateTime(startTime);
        LocalDateTime end = parseDateTime(endTime);
        log.info("Agent Tool queryFreeBusy openId={}", openId);
        return calendarApplicationService.queryFreeBusyForOpenUser(openId, start, end);
    }

    /**
     * 创建带循环规则（RRULE）的日程；若不循环可将 recurrence 留空，行为同最小创建。
     *
     * @param title      日程标题
     * @param startTime  开始时间，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @param endTime    结束时间，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @param recurrence RRULE 规则，空表示不重复
     * @return 创建成功文案（含 eventId）
     * @throws CalendarQueryException 当参数非法或创建失败时抛出
     */
    @Tool("创建飞书日程，可带循环规则 recurrence（RRULE，如 FREQ=WEEKLY;BYDAY=MO）。"
            + "时间与 createEvent 相同，为 yyyy-MM-dd HH:mm:ss（上海）。recurrence 可留空表示不重复。")
    public String createRecurringEvent(
            @P("日程标题") String title,
            @P("开始时间 yyyy-MM-dd HH:mm:ss") String startTime,
            @P("结束时间 yyyy-MM-dd HH:mm:ss") String endTime,
            @P("RRULE 循环规则，不重复则留空") String recurrence) {
        String openId = LarkContextHolder.getOpenId();
        LocalDateTime start = parseDateTime(startTime);
        LocalDateTime end = parseDateTime(endTime);
        log.info("Agent Tool createRecurringEvent openId={} title={}", openId, title);
        return calendarApplicationService.createEventWithOptionalRecurrence(openId, title, start, end, recurrence);
    }

    /**
     * 将空字符串标准化为 {@code null}。
     *
     * @param s 原始字符串
     * @return 去空白后非空字符串或 {@code null}
     */
    private static String blankToNull(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        return s;
    }

    /**
     * 解析本地时间字符串（上海时区语义，由上层统一解释）。
     *
     * @param raw 时间字符串，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @return 解析后的本地时间对象
     * @throws CalendarQueryException 当输入为空或格式非法时抛出
     */
    private static LocalDateTime parseDateTime(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new CalendarQueryException("[参数错误] 开始/结束时间不能为空，格式为 yyyy-MM-dd HH:mm:ss");
        }
        try {
            return LocalDateTime.parse(raw.trim(), LOCAL_DATE_TIME);
        } catch (DateTimeParseException e) {
            throw new CalendarQueryException(
                    "[参数错误] 时间格式应为 yyyy-MM-dd HH:mm:ss，收到: " + raw);
        }
    }
}

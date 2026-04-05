package com.arclearn.calendarhelper.tools.feishu;

import com.arclearn.calendarhelper.application.calendar.CalendarApplicationService;
import com.arclearn.calendarhelper.application.calendar.CalendarBatchCreateItem;
import com.arclearn.calendarhelper.application.calendar.CalendarBatchPatchItem;
import com.arclearn.calendarhelper.application.calendar.CalendarQueryException;
import com.arclearn.calendarhelper.common.config.FeishuImUxProperties;
import com.arclearn.calendarhelper.common.dto.CalendarEventDTO;
import com.arclearn.calendarhelper.core.agent.trace.AgentTraceContext;
import com.arclearn.calendarhelper.core.agent.trace.AgentTraceContextHolder;
import com.arclearn.calendarhelper.infrastructure.feishu.FeishuMessageNotifier;
import com.arclearn.calendarhelper.infrastructure.feishu.context.ImChatSessionContext;
import com.arclearn.calendarhelper.infrastructure.feishu.context.ImChatSessionContextHolder;
import com.arclearn.calendarhelper.infrastructure.feishu.context.LarkContextHolder;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 飞书日历 LangChain4j 工具：仅做参数归一化并委托 {@link CalendarApplicationService}。
 * <p>
 * 本类仅在飞书 IM 消息处理链路中、{@link LarkContextHolder} 已为当前请求设置用户 {@code open_id} 时行为正确；
 * 上下文由 {@link com.arclearn.calendarhelper.infrastructure.feishu.FeishuImAsyncChatWorker} 在单次异步对话中 set/clear。
 * 端到端分层与时序见项目文档 {@code docs/Tool实现约定.md}；已提供按日/按范围查询、创建、批量创建、删除、批量删除、更新、批量更新、单条查询、闲忙与循环创建等工具方法。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FeishuCalendarTool {

    private static final DateTimeFormatter LOCAL_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter LOCAL_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private static final Map<String, String> TOOL_PROGRESS_TEXT = Map.ofEntries(
            Map.entry("listEvents", "正在查询日程列表…"),
            Map.entry("listEventsInDateRange", "正在按日期范围查询日程…"),
            Map.entry("getEvent", "正在获取日程详情…"),
            Map.entry("queryFreeBusy", "正在查询闲忙…"),
            Map.entry("createEvent", "正在创建日程…"),
            Map.entry("createEventsBatch", "正在批量创建日程…"),
            Map.entry("deleteEvent", "正在删除日程…"),
            Map.entry("deleteEventsBatch", "正在批量删除日程…"),
            Map.entry("updateEvent", "正在更新日程…"),
            Map.entry("updateEventsBatch", "正在批量更新日程…"),
            Map.entry("createRecurringEvent", "正在创建重复日程…"));

    private final CalendarApplicationService calendarApplicationService;
    private final FeishuMessageNotifier feishuMessageNotifier;
    private final FeishuImUxProperties feishuImUxProperties;

    /**
     * 查询指定日期的日程列表；日期为空则查询今天（上海时区）。
     *
     * @param date 查询日期，格式 {@code YYYY-MM-DD}；可空
     * @return 结构化日程列表
     * @throws CalendarQueryException 当日期格式非法或下游查询失败时抛出
     */
    @Tool("查询指定日期的日历日程列表（读操作）。日期可为空表示今天，格式 YYYY-MM-DD；时区语义与系统一致（Asia/Shanghai）。"
            + "若 API 失败会抛出错误，不会用空列表冒充失败。")
    public List<CalendarEventDTO> listEvents(@P("查询日期 YYYY-MM-DD，可留空表示今天") String date) {
        List<CalendarEventDTO> result = traceTool("listEvents", () -> {
            String openId = LarkContextHolder.getOpenId();
            var localDate = calendarApplicationService.resolveLocalDateOrToday(
                    date == null ? "" : date);
            return calendarApplicationService.listEventsByLocalDate(openId, localDate);
        });
        AgentTraceContext ctx = AgentTraceContextHolder.current();
        if (ctx != null) {
            ctx.registerListedEvents(result);
        }
        return result;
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
    @Tool("在飞书日历中创建一个新日程（写操作）。时间格式 yyyy-MM-dd HH:mm:ss（上海）。创建前应先查闲忙或列表以预判冲突。")
    public String createEvent(
            @P("日程标题") String title,
            @P("开始时间，示例：2026-01-19 14:00:00") String startTime,
            @P("结束时间，示例：2026-01-19 15:00:00") String endTime) {
        return traceTool("createEvent", () -> {
            String openId = LarkContextHolder.getOpenId();
            LocalDateTime start = parseDateTime(startTime);
            LocalDateTime end = parseDateTime(endTime);
            return calendarApplicationService.createMinimalEvent(openId, title, start, end);
        });
    }

    /**
     * 批量创建日程：多行文本，每行 {@code 标题|yyyy-MM-dd HH:mm:ss|yyyy-MM-dd HH:mm:ss}（上海）；标题勿含 {@code |}。
     *
     * @param eventsSpec 多行规格，参见 {@link CalendarBatchCreateItem}
     * @return 汇总文案（成功/失败条数及逐条说明；单条创建失败也会在汇总中体现，一般不抛异常）
     * @throws CalendarQueryException 当 eventsSpec 格式非法、超长或 openId 无效时抛出
     */
    @Tool("一次创建多个飞书日程（写操作），减少 ReAct 工具轮次。参数 eventsSpec 为多行文本，每行「标题|yyyy-MM-dd HH:mm:ss|yyyy-MM-dd HH:mm:ss」"
            + "（上海），标题中不要含竖线 |。单次最多约 20 条。创建前仍建议先 queryFreeBusy 或 list 预判冲突。")
    public String createEventsBatch(
            @P("多行，每行示例：早会|2026-04-04 09:00:00|2026-04-04 09:30:00") String eventsSpec) {
        List<CalendarBatchCreateItem> items = parseBatchCreateLines(eventsSpec);
        return traceTool("createEventsBatch", () -> {
            String openId = LarkContextHolder.getOpenId();
            return calendarApplicationService.createMinimalEventsBatch(openId, items);
        });
    }

    /**
     * 删除主日历中的日程。
     *
     * @param eventId         日程 ID（飞书 event_id）
     * @param notifyAttendees 是否通知参与者，可填 true/false
     * @return 删除成功文案
     * @throws CalendarQueryException 当参数非法或删除失败时抛出
     */
    @Tool("删除飞书主日历中的一条日程（写操作）。必须先使用 listEvents、listEventsInDateRange 或 getEvent 获取 event_id（服务端将校验 id 属于本轮查询结果）。notifyAttendees 为 true 时会通知参与者。")
    public String deleteEvent(
            @P("日程 event_id，例如 xxx_0") String eventId,
            @P("是否通知参与者，true 或 false") String notifyAttendees) {
        AgentTraceContext ctx = AgentTraceContextHolder.current();
        if (ctx != null) {
            ctx.requireMutationAllowed(eventId, "deleteEvent");
        }
        return traceTool("deleteEvent", () -> {
            String openId = LarkContextHolder.getOpenId();
            boolean notify = notifyAttendees != null
                    && ("true".equalsIgnoreCase(notifyAttendees.trim())
                    || "yes".equalsIgnoreCase(notifyAttendees.trim()));
            return calendarApplicationService.deleteCalendarEvent(openId, eventId, notify);
        });
    }

    /**
     * 批量删除日程：id 列表由逗号、分号或换行分隔；写守门与 {@link #deleteEvent} 一致。
     *
     * @param eventIds        多个 event_id
     * @param notifyAttendees 是否通知参与者（true/false/yes）
     * @return 汇总文案
     * @throws CalendarQueryException 当白名单未通过、列表为空或超长时抛出
     */
    @Tool("一次删除多条飞书主日历日程（写操作）。eventIds 为多个 event_id，可用逗号、分号或换行分隔；必须先 listEvents、listEventsInDateRange 或 getEvent，"
            + "白名单规则同 deleteEvent。notifyAttendees 为 true 时会通知参与者。单次最多约 20 条。")
    public String deleteEventsBatch(
            @P("event_id 列表，逗号/分号/换行分隔") String eventIds,
            @P("是否通知参与者，true 或 false") String notifyAttendees) {
        List<String> ids = splitEventIdsList(eventIds);
        AgentTraceContext ctx = AgentTraceContextHolder.current();
        if (ctx != null) {
            ctx.requireAllMutationsAllowed(ids, "deleteEventsBatch");
        }
        boolean notify = notifyAttendees != null
                && ("true".equalsIgnoreCase(notifyAttendees.trim())
                || "yes".equalsIgnoreCase(notifyAttendees.trim()));
        return traceTool("deleteEventsBatch", () -> {
            String openId = LarkContextHolder.getOpenId();
            return calendarApplicationService.deleteCalendarEventsBatch(openId, ids, notify);
        });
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
    @Tool("更新飞书主日历日程（写操作）。必须先使用 listEvents、listEventsInDateRange 或 getEvent 获取 event_id（服务端将校验）。title 可空表示不改。"
            + "startTime/endTime 为 yyyy-MM-dd HH:mm:ss（上海），改时间须同时给齐；闲时可先用 queryFreeBusy / listEventsInDateRange 看冲突。")
    public String updateEvent(
            @P("日程 event_id") String eventId,
            @P("新标题，不改则传空字符串") String title,
            @P("新开始时间 yyyy-MM-dd HH:mm:ss，不改则空字符串") String startTime,
            @P("新结束时间 yyyy-MM-dd HH:mm:ss，不改则空字符串") String endTime) {
        AgentTraceContext ctx = AgentTraceContextHolder.current();
        if (ctx != null) {
            ctx.requireMutationAllowed(eventId, "updateEvent");
        }
        return traceTool("updateEvent", () -> {
            String openId = LarkContextHolder.getOpenId();
            String t = blankToNull(title);
            LocalDateTime start = blankToNull(startTime) == null ? null : parseDateTime(startTime.trim());
            LocalDateTime end = blankToNull(endTime) == null ? null : parseDateTime(endTime.trim());
            return calendarApplicationService.patchCalendarEvent(openId, eventId, t, start, end);
        });
    }

    /**
     * 批量更新日程：多行 {@code event_id|标题|开始|结束}；不写标题可放空，不改时间则开始与结束都放空（至少改一项）。
     *
     * @param updatesSpec 多行规格
     * @return 汇总文案
     * @throws CalendarQueryException 当格式非法、白名单未通过或超长时抛出
     */
    @Tool("一次更新多条飞书主日历日程（写操作），减少 ReAct 轮次。updatesSpec 为多行，每行四段以竖线分隔："
            + "event_id|新标题|开始时间|结束时间（yyyy-MM-dd HH:mm:ss，上海）。不标题则第二段留空；不改时间则第三、四段都留空；须至少改标题或时间之一。"
            + "必须先 list/get；白名单同 updateEvent。单次最多约 20 条。event_id 与标题勿含多余的竖线。")
    public String updateEventsBatch(
            @P("多行；仅改标题示例：event_id|新标题||（后两段空）；仅改时间：event_id||yyyy-MM-dd HH:mm:ss|yyyy-MM-dd HH:mm:ss") String updatesSpec) {
        List<CalendarBatchPatchItem> items = parseBatchPatchLines(updatesSpec);
        List<String> ids = new ArrayList<>(items.size());
        for (CalendarBatchPatchItem it : items) {
            ids.add(it.eventId());
        }
        AgentTraceContext ctx = AgentTraceContextHolder.current();
        if (ctx != null) {
            ctx.requireAllMutationsAllowed(ids, "updateEventsBatch");
        }
        return traceTool("updateEventsBatch", () -> {
            String openId = LarkContextHolder.getOpenId();
            return calendarApplicationService.patchCalendarEventsBatch(openId, items);
        });
    }

    /**
     * 按 event_id 获取单条日程详情。
     *
     * @param eventId 日程 ID（飞书 event_id）
     * @return 日程详情 DTO
     * @throws CalendarQueryException 当 eventId 为空或查询失败时抛出
     */
    @Tool("根据 event_id 获取单条飞书日程详情（读操作）。")
    public CalendarEventDTO getEvent(@P("日程 event_id") String eventId) {
        CalendarEventDTO result = traceTool("getEvent", () -> {
            String openId = LarkContextHolder.getOpenId();
            return calendarApplicationService.getCalendarEvent(openId, eventId);
        });
        AgentTraceContext ctx = AgentTraceContextHolder.current();
        if (ctx != null && result != null) {
            ctx.registerSingleEvent(result);
        }
        return result;
    }

    /**
     * 按日期范围列出日程（含起止日，上海时区）。
     *
     * @param startDate 开始日期，格式 {@code YYYY-MM-DD}
     * @param endDate   结束日期，格式 {@code YYYY-MM-DD}
     * @return 区间内日程列表
     * @throws CalendarQueryException 当日期格式非法或范围查询失败时抛出
     */
    @Tool("按日期范围列出主日历日程（读操作），startDate/endDate 为 YYYY-MM-DD（含边界）。")
    public List<CalendarEventDTO> listEventsInDateRange(
            @P("开始日期 YYYY-MM-DD") String startDate,
            @P("结束日期 YYYY-MM-DD") String endDate) {
        List<CalendarEventDTO> result = traceTool("listEventsInDateRange", () -> {
            String openId = LarkContextHolder.getOpenId();
            LocalDate start = LocalDate.parse(startDate.trim(), LOCAL_DATE);
            LocalDate end = LocalDate.parse(endDate.trim(), LOCAL_DATE);
            return calendarApplicationService.listEventsByLocalDateRange(openId, start, end);
        });
        AgentTraceContext ctx = AgentTraceContextHolder.current();
        if (ctx != null) {
            ctx.registerListedEvents(result);
        }
        return result;
    }

    /**
     * 查询当前用户在时间窗内的闲忙信息（返回 JSON 字符串）。
     *
     * @param startTime 开始时间，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @param endTime   结束时间，格式 {@code yyyy-MM-dd HH:mm:ss}
     * @return 闲忙响应 JSON 字符串
     * @throws CalendarQueryException 当时间格式非法、跨度超限或查询失败时抛出
     */
    @Tool("查询当前用户在时间窗内的闲忙块（读操作），时间 yyyy-MM-dd HH:mm:ss（上海）。跨度不宜超过约两周；返回 JSON 字符串。")
    public String queryFreeBusy(
            @P("开始时间 yyyy-MM-dd HH:mm:ss") String startTime,
            @P("结束时间 yyyy-MM-dd HH:mm:ss") String endTime) {
        return traceTool("queryFreeBusy", () -> {
            String openId = LarkContextHolder.getOpenId();
            LocalDateTime start = parseDateTime(startTime);
            LocalDateTime end = parseDateTime(endTime);
            return calendarApplicationService.queryFreeBusyForOpenUser(openId, start, end);
        });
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
    @Tool("创建飞书日程（写操作），可带 RRULE；时间 yyyy-MM-dd HH:mm:ss（上海）。recurrence 可留空则同单日程创建。")
    public String createRecurringEvent(
            @P("日程标题") String title,
            @P("开始时间 yyyy-MM-dd HH:mm:ss") String startTime,
            @P("结束时间 yyyy-MM-dd HH:mm:ss") String endTime,
            @P("RRULE 循环规则，不重复则留空") String recurrence) {
        return traceTool("createRecurringEvent", () -> {
            String openId = LarkContextHolder.getOpenId();
            LocalDateTime start = parseDateTime(startTime);
            LocalDateTime end = parseDateTime(endTime);
            return calendarApplicationService.createEventWithOptionalRecurrence(openId, title, start, end, recurrence);
        });
    }

    /**
     * 记录工具调用耗时与 traceId（若 MDC 已设置），失败或成功均打日志。
     *
     * @param toolName 工具逻辑名，与飞书方法名对齐便于检索
     * @param action   实际调用
     * @param <T>      返回类型
     * @return 工具返回值
     */
    private <T> T traceTool(String toolName, Supplier<T> action) {
        String traceId = MDC.get("traceId");
        String openId = LarkContextHolder.getOpenId();
        notifyImToolProgressIfNeeded(toolName);
        long t0 = System.nanoTime();
        try {
            T result = action.get();
            long durationMs = (System.nanoTime() - t0) / 1_000_000L;
            log.info("agent_tool_ok name={} traceId={} openId={} durationMs={}",
                    toolName, traceId, openId, durationMs);
            recordTraceStep(toolName, true, durationMs, describeResultPreview(result));
            return result;
        } catch (RuntimeException e) {
            long durationMs = (System.nanoTime() - t0) / 1_000_000L;
            log.warn("agent_tool_fail name={} traceId={} openId={} durationMs={} error={}",
                    toolName, traceId, openId, durationMs, e.toString());
            recordTraceStep(toolName, false, durationMs, truncatePreview(e.getMessage(), 400));
            throw e;
        }
    }

    /**
     * 将工具步写入当前 {@link AgentTraceContext}（若存在），供 Redis 工作区与回合摘要使用。
     */
    private static void recordTraceStep(String toolName, boolean ok, long durationMs, String outcomePreview) {
        AgentTraceContext ctx = AgentTraceContextHolder.current();
        if (ctx != null) {
            ctx.recordTool(toolName, ok, durationMs, outcomePreview);
        }
    }

    /**
     * 在 IM 链路且开启配置时，向用户会话发送短时工具进度（同轮同一 toolName 仅首次触发）。
     *
     * @param toolName LangChain 工具名
     */
    private void notifyImToolProgressIfNeeded(String toolName) {
        if (!feishuImUxProperties.isToolProgressEnabled()) {
            return;
        }
        ImChatSessionContext im = ImChatSessionContextHolder.current();
        if (im == null || !im.markToolProgressIfFirstTime(toolName)) {
            return;
        }
        String text = TOOL_PROGRESS_TEXT.getOrDefault(toolName, "正在访问飞书日历…");
        feishuMessageNotifier.sendShortImText(im.chatType(), im.chatId(), im.messageId(), text);
    }

    private static String describeResultPreview(Object result) {
        if (result == null) {
            return "null";
        }
        if (result instanceof List<?> list) {
            return "count=" + list.size();
        }
        if (result instanceof String s) {
            return truncatePreview(s, 500);
        }
        if (result instanceof CalendarEventDTO dto) {
            String id = dto.getBizId() == null ? "" : dto.getBizId();
            String title = dto.getTitle() == null ? "" : dto.getTitle();
            return truncatePreview(id + " | " + title, 500);
        }
        return truncatePreview(result.toString(), 500);
    }

    private static String truncatePreview(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, max) + "…";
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

    /**
     * 解析批量创建多行规格。
     *
     * @param spec 原始多行文本
     * @return 非空的 {@link CalendarBatchCreateItem} 列表
     * @throws CalendarQueryException 当无任何有效行或某行格式非法时抛出
     */
    private static List<CalendarBatchCreateItem> parseBatchCreateLines(String spec) {
        if (spec == null || spec.isBlank()) {
            throw new CalendarQueryException(
                    "[参数错误] eventsSpec 不能为空，每行：标题|yyyy-MM-dd HH:mm:ss|yyyy-MM-dd HH:mm:ss");
        }
        List<CalendarBatchCreateItem> items = new ArrayList<>();
        for (String line : spec.split("\\R")) {
            String ln = line.trim();
            if (ln.isEmpty()) {
                continue;
            }
            String[] parts = ln.split("\\|", 3);
            if (parts.length != 3) {
                throw new CalendarQueryException(
                        "[参数错误] 每行须为「标题|开始时间|结束时间」三段，非法行: " + ln);
            }
            String title = parts[0].trim();
            if (title.isEmpty()) {
                throw new CalendarQueryException("[参数错误] 标题不能为空，行: " + ln);
            }
            LocalDateTime start = parseDateTime(parts[1].trim());
            LocalDateTime end = parseDateTime(parts[2].trim());
            items.add(new CalendarBatchCreateItem(title, start, end));
        }
        if (items.isEmpty()) {
            throw new CalendarQueryException("[参数错误] 批量创建至少需要一行有效日程。");
        }
        if (items.size() > CalendarApplicationService.BATCH_MUTATION_MAX) {
            throw new CalendarQueryException(
                    "[参数错误] 单次批量创建不得超过 " + CalendarApplicationService.BATCH_MUTATION_MAX + " 条。");
        }
        return items;
    }

    /**
     * 将分隔的 id 字符串解析为有序去重列表。
     *
     * @param raw 逗号、分号或换行分隔的 event_id
     * @return 非空列表
     * @throws CalendarQueryException 当解析结果为空或超过批量上限时抛出
     */
    private static List<String> splitEventIdsList(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new CalendarQueryException("[参数错误] eventIds 不能为空。");
        }
        String[] parts = raw.split("[,;\n\r]+");
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                set.add(p.trim());
            }
        }
        if (set.isEmpty()) {
            throw new CalendarQueryException("[参数错误] 未解析到任何 event_id。");
        }
        if (set.size() > CalendarApplicationService.BATCH_MUTATION_MAX) {
            throw new CalendarQueryException(
                    "[参数错误] 单次批量删除不得超过 " + CalendarApplicationService.BATCH_MUTATION_MAX + " 条。");
        }
        return new ArrayList<>(set);
    }

    /**
     * 解析批量更新多行规格：四段 {@code event_id|title|start|end}，允许空段表示「不改」。
     *
     * @param spec 原始多行文本
     * @return 非空列表
     * @throws CalendarQueryException 当行数、段数或各段组合非法时抛出
     */
    private static List<CalendarBatchPatchItem> parseBatchPatchLines(String spec) {
        if (spec == null || spec.isBlank()) {
            throw new CalendarQueryException(
                    "[参数错误] updatesSpec 不能为空，每行：event_id|标题|开始时间|结束时间（不改的段留空）");
        }
        List<CalendarBatchPatchItem> items = new ArrayList<>();
        for (String line : spec.split("\\R")) {
            String ln = line.trim();
            if (ln.isEmpty()) {
                continue;
            }
            String[] parts = ln.split("\\|", -1);
            if (parts.length != 4) {
                throw new CalendarQueryException(
                        "[参数错误] 每行须恰好四段（event_id|标题|开始|结束），非法行: " + ln);
            }
            String eventId = parts[0].trim();
            if (eventId.isEmpty()) {
                throw new CalendarQueryException("[参数错误] event_id 不能为空，行: " + ln);
            }
            String titleRaw = parts[1].trim();
            String title = titleRaw.isEmpty() ? null : titleRaw;
            String startRaw = parts[2].trim();
            String endRaw = parts[3].trim();
            LocalDateTime start = null;
            LocalDateTime end = null;
            if (!startRaw.isEmpty() || !endRaw.isEmpty()) {
                if (startRaw.isEmpty() || endRaw.isEmpty()) {
                    throw new CalendarQueryException(
                            "[参数错误] 更新起止时间须同时提供开始与结束，行: " + ln);
                }
                start = parseDateTime(startRaw);
                end = parseDateTime(endRaw);
            }
            if (title == null && start == null) {
                throw new CalendarQueryException(
                        "[参数错误] 每行至少修改标题或起止时间中的一项，行: " + ln);
            }
            items.add(new CalendarBatchPatchItem(eventId, title, start, end));
        }
        if (items.isEmpty()) {
            throw new CalendarQueryException("[参数错误] 批量更新至少需要一行有效记录。");
        }
        if (items.size() > CalendarApplicationService.BATCH_MUTATION_MAX) {
            throw new CalendarQueryException(
                    "[参数错误] 单次批量更新不得超过 " + CalendarApplicationService.BATCH_MUTATION_MAX + " 条。");
        }
        return items;
    }
}

package com.arclearn.calendarhelper.core.agent.trace;

import com.arclearn.calendarhelper.application.calendar.CalendarQueryException;
import com.arclearn.calendarhelper.common.dto.CalendarEventDTO;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 单次 IM 异步对话（一条用户消息）内的 ReAct 追踪上下文：写操作白名单、工具步观测。
 * <p>
 * 生命周期由 {@link AgentTraceContextHolder} 与 {@link com.arclearn.calendarhelper.infrastructure.feishu.FeishuImAsyncChatWorker}
 * 成对开启/清理；非 IM 线程无上下文时工具层跳过守门逻辑。
 */
public final class AgentTraceContext {

    private final String traceId;
    private final String messageId;
    private final String openId;
    private final boolean writeGuardEnabled;
    private final Instant startedAt;

    private final LinkedHashSet<String> allowedMutationEventIds = new LinkedHashSet<>();
    private final LinkedHashMap<String, String> registeredIdTitles = new LinkedHashMap<>();
    private final List<ToolTraceStep> toolSteps = new ArrayList<>();

    /**
     * @param traceId           链路 ID（MDC）
     * @param messageId         飞书消息 ID（工作区 Redis 键后缀之一）
     * @param openId            用户 open_id
     * @param writeGuardEnabled 是否对 delete/update 启用「先查后写」白名单校验
     * @param startedAt         追踪开始时间
     */
    public AgentTraceContext(String traceId, String messageId, String openId, boolean writeGuardEnabled,
                             Instant startedAt) {
        this.traceId = traceId;
        this.messageId = messageId;
        this.openId = openId;
        this.writeGuardEnabled = writeGuardEnabled;
        this.startedAt = startedAt;
    }

    /**
     * 将列表查询结果中的日程 ID 纳入本轮可变更白名单。
     *
     * @param events 查询结果，可为空
     */
    public void registerListedEvents(List<CalendarEventDTO> events) {
        if (events == null) {
            return;
        }
        for (CalendarEventDTO e : events) {
            if (e == null) {
                continue;
            }
            String id = e.getBizId();
            if (id == null || id.isBlank()) {
                continue;
            }
            id = id.trim();
            allowedMutationEventIds.add(id);
            if (e.getTitle() != null && !e.getTitle().isBlank()) {
                registeredIdTitles.put(id, e.getTitle());
            }
        }
    }

    /**
     * 将单条 {@code getEvent} 结果的 ID 纳入本轮可变更白名单。
     *
     * @param event 单条日程，可为空
     */
    public void registerSingleEvent(CalendarEventDTO event) {
        if (event == null) {
            return;
        }
        String id = event.getBizId();
        if (id == null || id.isBlank()) {
            return;
        }
        id = id.trim();
        allowedMutationEventIds.add(id);
        if (event.getTitle() != null && !event.getTitle().isBlank()) {
            registeredIdTitles.put(id, event.getTitle());
        }
    }

    /**
     * 校验 {@code eventId} 是否允许执行写操作；未通过时抛出 {@link CalendarQueryException}（模型可见）。
     *
     * @param eventId   飞书 event_id
     * @param toolLabel 工具名（用于错误文案）
     * @throws CalendarQueryException 当守门开启且 id 缺失、尚未查询或不在白名单时
     */
    public void requireMutationAllowed(String eventId, String toolLabel) throws CalendarQueryException {
        if (!writeGuardEnabled) {
            return;
        }
        String id = eventId == null ? "" : eventId.trim();
        if (id.isEmpty()) {
            throw new CalendarQueryException("[安全策略] event_id 不能为空（" + toolLabel + "）。");
        }
        if (allowedMutationEventIds.isEmpty()) {
            throw new CalendarQueryException(
                    "[安全策略] 请先用 listEvents、listEventsInDateRange 或 getEvent 查询到日程后，再执行 " + toolLabel + "。");
        }
        if (!allowedMutationEventIds.contains(id)) {
            throw new CalendarQueryException(
                    "[安全策略] 该 event_id 不在本轮已查询结果中，请先列出或获取包含该日程的时间段后再执行 "
                            + toolLabel + "。");
        }
    }

    /**
     * 批量写操作前校验：所有 {@code event_id} 均须非空且（在守门开启时）落在本轮 list/get 白名单内。
     *
     * @param eventIds  待删除或更新的 id 集合，顺序仅影响展示；重复 id 由调用方去重
     * @param toolLabel 工具名（错误文案）
     * @throws CalendarQueryException 当存在空 id、未先查询或部分 id 不在白名单时
     */
    public void requireAllMutationsAllowed(Iterable<String> eventIds, String toolLabel)
            throws CalendarQueryException {
        if (!writeGuardEnabled) {
            return;
        }
        if (eventIds == null) {
            throw new CalendarQueryException("[安全策略] event_id 列表不能为 null（" + toolLabel + "）。");
        }
        List<String> normalized = new ArrayList<>();
        for (String raw : eventIds) {
            if (raw == null || raw.isBlank()) {
                throw new CalendarQueryException("[安全策略] event_id 不能为空（" + toolLabel + "）。");
            }
            normalized.add(raw.trim());
        }
        if (normalized.isEmpty()) {
            throw new CalendarQueryException("[安全策略] event_id 列表不能为空（" + toolLabel + "）。");
        }
        if (allowedMutationEventIds.isEmpty()) {
            throw new CalendarQueryException(
                    "[安全策略] 请先用 listEvents、listEventsInDateRange 或 getEvent 查询到日程后，再执行 "
                            + toolLabel + "。");
        }
        List<String> notAllowed = new ArrayList<>();
        for (String id : normalized) {
            if (!allowedMutationEventIds.contains(id)) {
                notAllowed.add(id);
            }
        }
        if (!notAllowed.isEmpty()) {
            throw new CalendarQueryException(
                    "[安全策略] 以下 event_id 不在本轮已查询结果中，请先列出或获取后再执行 "
                            + toolLabel + ": " + String.join(", ", notAllowed));
        }
    }

    /**
     * 追加一条工具观测记录（供工作区与摘要使用）。
     *
     * @param toolName       工具名
     * @param ok             是否成功
     * @param durationMs     耗时
     * @param outcomePreview 结果或错误摘要
     */
    public void recordTool(String toolName, boolean ok, long durationMs, String outcomePreview) {
        toolSteps.add(new ToolTraceStep(
                toolName,
                ok,
                durationMs,
                outcomePreview == null ? "" : outcomePreview));
    }

    public String traceId() {
        return traceId;
    }

    public String messageId() {
        return messageId;
    }

    public String openId() {
        return openId;
    }

    public boolean writeGuardEnabled() {
        return writeGuardEnabled;
    }

    public Instant startedAt() {
        return startedAt;
    }

    /**
     * @return 本轮允许 delete/update 的 event_id 不可变视图
     */
    public Set<String> allowedMutationEventIdsView() {
        return Collections.unmodifiableSet(allowedMutationEventIds);
    }

    /**
     * @return 注册过的 id → 标题（若有）快照，顺序与首次登记一致
     */
    public Map<String, String> registeredIdTitlesView() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(registeredIdTitles));
    }

    /**
     * @return 工具步不可变列表
     */
    public List<ToolTraceStep> toolStepsView() {
        return List.copyOf(toolSteps);
    }
}

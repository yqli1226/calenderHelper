package com.arclearn.calendarhelper.application.agent;

import com.arclearn.calendarhelper.core.agent.trace.AgentTraceContext;
import com.arclearn.calendarhelper.core.agent.trace.ToolTraceStep;
import com.arclearn.calendarhelper.infrastructure.feishu.ImTextChatTask;
import com.arclearn.calendarhelper.infrastructure.memory.repository.AgentTraceRedisRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 单轮 IM 结束时：将工具链与回合级元数据写入 Redis 工作区快照（{@code calendar:wm:trace:*}）。
 * <p>
 * 不再向 LangChain 会话（{@code calendar:wm:session:*}）追加「回合结构化摘要」类 {@code AiMessage}，避免模型在后续轮次复述到飞书用户；
 * 排障与轻量统计请以快照内 {@code turnSummary}、{@code toolSteps} 为准。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AgentTurnTraceService {

    private static final int MAX_IDS_IN_SNAPSHOT = 64;

    private final ObjectMapper objectMapper;
    private final AgentTraceRedisRepository agentTraceRedisRepository;

    /**
     * 将本轮追踪上下文序列化为 JSON 并写入工作区；不在会话记忆中追加任何摘要消息。
     *
     * @param ctx                     当前追踪上下文，为 null 时直接返回
     * @param task                    IM 任务，为 null 时直接返回
     * @param assistantReplyPreview   模型最终回复预览（写入快照；可为 null）
     */
    public void flushTraceSnapshot(AgentTraceContext ctx, ImTextChatTask task,
                                   String assistantReplyPreview) {
        if (ctx == null || task == null) {
            return;
        }
        try {
            String json = buildSnapshotJson(ctx, task, assistantReplyPreview);
            agentTraceRedisRepository.saveSnapshot(task.openId(), task.messageId(), json);
        } catch (Exception e) {
            log.warn("agent_trace_snapshot_fail traceId={} messageId={}", task.traceId(), task.messageId(), e);
        }
    }

    private String buildSnapshotJson(AgentTraceContext ctx, ImTextChatTask task, String assistantReply)
            throws JsonProcessingException {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("traceId", ctx.traceId());
        root.put("messageId", task.messageId());
        root.put("openId", task.openId());
        root.put("startedAt", ctx.startedAt().toString());
        root.put("writeGuardEnabled", ctx.writeGuardEnabled());
        root.put("allowedMutationEventCount", ctx.allowedMutationEventIdsView().size());
        root.put("allowedMutationEventIds", truncateIdList(ctx));
        root.put("registeredIdTitles", ctx.registeredIdTitlesView());
        root.put("toolSteps", ctx.toolStepsView().stream().map(this::stepToMap).toList());
        root.put("turnSummary", buildTurnSummary(ctx));
        root.put("assistantReplyPreview", preview(assistantReply, 2000));
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
    }

    /**
     * 与历史会话侧「CAL_TURN_SUMMARY」语义对齐的轻量块，仅存在于工作区快照，不进入 LangChain 记忆。
     *
     * @param ctx 当前追踪上下文
     * @return kind + toolStepCount
     */
    private static Map<String, Object> buildTurnSummary(AgentTraceContext ctx) {
        Map<String, Object> turnSummary = new LinkedHashMap<>();
        turnSummary.put("kind", "CAL_TURN_SUMMARY_V1");
        turnSummary.put("toolStepCount", Integer.valueOf(ctx.toolStepsView().size()));
        return turnSummary;
    }

    private List<String> truncateIdList(AgentTraceContext ctx) {
        List<String> ids = new ArrayList<>(ctx.allowedMutationEventIdsView());
        if (ids.size() <= MAX_IDS_IN_SNAPSHOT) {
            return ids;
        }
        return ids.subList(0, MAX_IDS_IN_SNAPSHOT);
    }

    private Map<String, Object> stepToMap(ToolTraceStep s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tool", s.toolName());
        m.put("ok", s.ok());
        m.put("durationMs", s.durationMs());
        m.put("outcomePreview", s.outcomePreview());
        return m;
    }

    private static String preview(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, max) + "…";
    }
}

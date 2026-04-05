package com.arclearn.calendarhelper.infrastructure.feishu;

import com.arclearn.calendarhelper.application.agent.AgentTurnTraceService;
import com.arclearn.calendarhelper.application.calendar.CalendarQueryException;
import com.arclearn.calendarhelper.common.config.FeishuImUxProperties;
import com.arclearn.calendarhelper.common.config.ReactAgentProperties;
import com.arclearn.calendarhelper.core.agent.CalendarAgent;
import com.arclearn.calendarhelper.core.agent.chatmemory.ReactChatMemoryFlags;
import com.arclearn.calendarhelper.core.agent.chatmemory.TurnSummaryChatHygiene;
import com.arclearn.calendarhelper.core.agent.trace.AgentTraceContext;
import com.arclearn.calendarhelper.core.agent.trace.AgentTraceContextHolder;
import com.arclearn.calendarhelper.infrastructure.feishu.context.ImChatSessionContext;
import com.arclearn.calendarhelper.infrastructure.feishu.context.ImChatSessionContextHolder;
import com.arclearn.calendarhelper.infrastructure.feishu.context.LarkContextHolder;
import com.arclearn.calendarhelper.web.service.UserTokenService;
import com.google.common.util.concurrent.Striped;
import dev.langchain4j.service.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.locks.Lock;

/**
 * 在专用线程池上执行 {@link CalendarAgent} 与飞书回复，避免阻塞飞书长连接事件分发线程。
 * <p>
 * 同一 {@code openId} 使用 {@link Striped} 串行化，降低同一会话并发 {@code chat} 导致记忆损坏的风险
 * （见 LangChain4j 对 {@code @MemoryId} 的并发说明）。
 * <p>
 * 入口处启停 {@link AgentTraceContextHolder}，结束时经 {@link AgentTurnTraceService} 将本轮 trace 写入 Redis 工作区快照（不写入 LangChain 会话摘要）。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class FeishuImAsyncChatWorker {

    private static final Striped<Lock> OPEN_ID_STRIPES = Striped.lock(256);

    private final CalendarAgent calendarAgent;
    private final UserTokenService userTokenService;
    private final FeishuMessageNotifier feishuMessageNotifier;
    private final FeishuImTypingHeartbeat feishuImTypingHeartbeat;
    private final FeishuImUxProperties feishuImUxProperties;
    private final ReactAgentProperties reactAgentProperties;
    private final AgentTurnTraceService agentTurnTraceService;

    /**
     * 异步处理用户文本：校验令牌、调用 Agent、发送飞书回复。
     *
     * @param task 任务载荷
     */
    @Async("feishuImExecutor")
    public void processTextMessageAsync(ImTextChatTask task) {
        Lock lock = OPEN_ID_STRIPES.get(task.openId());
        lock.lock();
        try {
            MDC.put("traceId", task.traceId());
            MDC.put("openId", task.openId());
            ImChatSessionContextHolder.set(new ImChatSessionContext(
                    task.chatType(), task.chatId(), task.messageId(), task.traceId()));
            long t0 = System.nanoTime();
            log.info("im_chat_async_start messageId={} chatType={}", task.messageId(), task.chatType());
            AgentTraceContextHolder.start(task, reactAgentProperties.isWriteGuardEnabled());
            FeishuImTypingHeartbeat.TypingSession typingSession = feishuImTypingHeartbeat.start(task.messageId());
            String aiReply = null;
            long prepMs = 0L;
            long chatMs = 0L;
            try {
                if (feishuImUxProperties.isProcessingAckEnabled()) {
                    feishuMessageNotifier.sendShortImText(
                            task.chatType(),
                            task.chatId(),
                            task.messageId(),
                            feishuImUxProperties.getProcessingAckText());
                }
                long tPrep0 = System.nanoTime();
                userTokenService.getValidAccessToken(task.openId());
                prepMs = (System.nanoTime() - tPrep0) / 1_000_000L;
                LarkContextHolder.setOpenId(task.openId());
                ReactChatMemoryFlags.setImAgentReactInProgress(true);
                long tChat0 = System.nanoTime();
                try {
                    Result<String> agentResult = calendarAgent.chat(
                            task.openId(), task.userInput(), LocalDateTime.now().toString());
                    aiReply = agentResult.content();
                } finally {
                    ReactChatMemoryFlags.setImAgentReactInProgress(false);
                    chatMs = (System.nanoTime() - tChat0) / 1_000_000L;
                }
            } catch (CalendarQueryException e) {
                log.warn("im_chat_async_calendar Biz messageId={} msg={}", task.messageId(), e.getMessage());
                if (needReAuth(e.getMessage())) {
                    feishuMessageNotifier.notifyReauthNeeded(task.openId());
                    aiReply = "检测到您的飞书授权已失效，已为您推送【立即激活】授权卡片，请点击完成授权后继续。";
                } else {
                    aiReply = e.getMessage();
                }
            } catch (Exception e) {
                Throwable cause = e.getCause();
                if (cause instanceof CalendarQueryException cq) {
                    String msg = cq.getMessage();
                    if (needReAuth(msg)) {
                        feishuMessageNotifier.notifyReauthNeeded(task.openId());
                        aiReply = "检测到您的飞书授权已失效，已为您推送【立即激活】授权卡片，请点击完成授权后继续。";
                    } else {
                        aiReply = msg;
                    }
                } else if (needReAuth(e.getMessage())) {
                    feishuMessageNotifier.notifyReauthNeeded(task.openId());
                    aiReply = "检测到您的飞书授权已失效，已为您推送【立即激活】授权卡片，请点击完成授权后继续。";
                } else {
                    log.error("im_chat_async_fail messageId={}", task.messageId(), e);
                    aiReply = "AI 助手暂时不可用，请稍后再试。";
                }
            } finally {
                typingSession.close();
                LarkContextHolder.clear();
                aiReply = TurnSummaryChatHygiene.stripTrailingStructuredSummaryBlock(aiReply);
                AgentTraceContext traceCtx = AgentTraceContextHolder.current();
                agentTurnTraceService.flushTraceSnapshot(traceCtx, task, aiReply);
                AgentTraceContextHolder.clear();
            }
            long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
            log.info("im_chat_async_done messageId={} elapsedMs={} prepMs={} chatMs={} replyLen={}",
                    task.messageId(), elapsedMs, prepMs, chatMs, aiReply == null ? 0 : aiReply.length());
            feishuMessageNotifier.sendAssistantReply(
                    task.chatType(), task.chatId(), task.messageId(), aiReply, task.userInput());
        } finally {
            ImChatSessionContextHolder.clear();
            lock.unlock();
            MDC.remove("traceId");
            MDC.remove("openId");
        }
    }

    /**
     * 判断异常文案是否属于需重新授权场景。
     *
     * @param message 异常或错误文案
     * @return true 表示应推送激活卡片
     */
    private static boolean needReAuth(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        return message.contains("重新进行飞书授权")
                || message.contains("先完成授权")
                || message.contains("登录状态已过期")
                || message.contains("上下文缺失");
    }

}

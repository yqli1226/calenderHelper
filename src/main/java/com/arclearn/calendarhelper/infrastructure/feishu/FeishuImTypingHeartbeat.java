package com.arclearn.calendarhelper.infrastructure.feishu;

import com.arclearn.calendarhelper.common.config.FeishuImUxProperties;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 在长耗时 Agent 回合内维护飞书消息「正在输入」状态：首次开启并按配置间隔续期，结束显式关闭。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class FeishuImTypingHeartbeat {

    private final FeishuMessageNotifier feishuMessageNotifier;
    private final FeishuImUxProperties feishuImUxProperties;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "feishu-im-typing");
        t.setDaemon(true);
        return t;
    });

    /**
     * 若启用 typing，则立即对用户消息开启状态并调度续期；返回的会话须在 Agent 完成后 {@link TypingSession#close()}。
     *
     * @param messageId 用户消息的 message_id
     * @return 非 null；未启用时 {@link TypingSession#close()} 为 no-op
     */
    public TypingSession start(String messageId) {
        if (!feishuImUxProperties.isTypingEnabled()) {
            return TypingSession.noop();
        }
        feishuMessageNotifier.setMessageTypingStatus(messageId, true);
        int renew = feishuImUxProperties.getTypingRenewalSeconds();
        renew = Math.min(Math.max(renew, 3), 9);
        int renewFinal = renew;
        ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(
                () -> feishuMessageNotifier.setMessageTypingStatus(messageId, true),
                renewFinal,
                renewFinal,
                TimeUnit.SECONDS);
        return new TypingSessionImpl(messageId, future);
    }

    @PreDestroy
    void shutdownScheduler() {
        scheduler.shutdownNow();
    }

    /**
     * 与一次 typing 续期任务绑定的句柄；关闭时取消续期并请求清除 typing。
     */
    public interface TypingSession extends AutoCloseable {
        /**
         * 无操作的会话（未开启 typing 时使用）。
         *
         * @return 关闭时无副作用的实例
         */
        static TypingSession noop() {
            return new TypingSession() {
                @Override
                public void close() {
                    // no-op
                }
            };
        }

        /**
         * 结束续期并清除 typing。
         */
        @Override
        void close();
    }

    private final class TypingSessionImpl implements TypingSession {

        private final String messageId;
        private final ScheduledFuture<?> renewFuture;
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private TypingSessionImpl(String messageId, ScheduledFuture<?> renewFuture) {
            this.messageId = messageId;
            this.renewFuture = renewFuture;
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            renewFuture.cancel(false);
            feishuMessageNotifier.setMessageTypingStatus(messageId, false);
        }
    }
}

package com.arclearn.calendarhelper.application.calendar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 日历增量同步辅助：处理飞书事件订阅 HTTP 回调中的 URL 校验（challenge），并将最近一次事件载荷摘要写入 Redis，
 * 便于后续扩展「对账游标」或与本地影子表对接。
 * <p>
 * 生产环境应在入口处校验 {@code X-Lark-Signature} 等头（见飞书「事件与回调」文档），本类仅做业务占位与可观测性。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CalendarIncrementalSyncService {

    private static final String REDIS_KEY_LAST = "calendar:sync:webhook:last";
    private static final String REDIS_KEY_LAST_BODY_HASH = "calendar:sync:webhook:lastHash";
    private static final long KEY_TTL_DAYS = 30;

    private final ObjectMapper objectMapper;
    private final RedisTemplate<String, String> redisTemplate;

    /**
     * 处理飞书推送的原始 JSON：若为订阅 URL 校验则返回待回显的 challenge；否则记录日志并写入 Redis 时间戳。
     *
     * @param rawBody HTTP 请求体字符串
     * @return 若需回显 challenge 则返回单键 map；否则返回空 map（HTTP 200 即可）
     * 异常处理：解析失败时记录告警日志并降级返回空 map，不向上抛出异常。
     */
    public Map<String, String> handleRawEventPayload(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            JsonNode root = objectMapper.readTree(rawBody);
            if (root.has("challenge")) {
                String ch = root.get("challenge").asText();
                log.info("Calendar webhook URL verification challenge received");
                return Collections.singletonMap("challenge", ch);
            }
            String type = root.path("header").path("event_type").asText("");
            log.info("Calendar webhook event type={} payloadLen={}", type, rawBody.length());
            String now = Instant.now().toString();
            redisTemplate.opsForValue().set(REDIS_KEY_LAST, now, KEY_TTL_DAYS, TimeUnit.DAYS);
            int hash = rawBody.hashCode();
            redisTemplate.opsForValue().set(REDIS_KEY_LAST_BODY_HASH, String.valueOf(hash), KEY_TTL_DAYS, TimeUnit.DAYS);
        } catch (Exception e) {
            log.warn("Calendar webhook parse failed: {}", e.getMessage());
        }
        return Collections.emptyMap();
    }
}

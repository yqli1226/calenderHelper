package com.arclearn.calendarhelper.common.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.SuperBuilder;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Data
@SuperBuilder
@EqualsAndHashCode(callSuper = true)
public class CalendarEventDTO extends BaseStructuredDTO{

    private String title;
    // 人类友好时间描述
    private String timeDescription;
    private String location;
    private String attendeesSummary;

    public static CalendarEventDTO fromJsonNode(JsonNode node) {
        long startTs = node.path("start_time").path("timestamp").asLong();
        long endTs = node.path("end_time").path("timestamp").asLong();
        String summary = node.path("summary").asText("无标题日程");
//        String loc = node.path("location").path("name").asText("未设置地点");
        String eventId = node.path("event_id").asText();

        return CalendarEventDTO.builder()
                .bizId(eventId)
                .title(summary)
                .timeDescription(formatToTimeDescription(startTs, endTs))
                .statusLabel("confirmed".equalsIgnoreCase(node.path("status").asText()) ? "✅ 已确认" : "⏳ 待定")
                .build();
    }

    /**
     * 格式化时间描述 转为人类友好格式
     * @param startTs 开始时间
     * @param endTs 结束时间
     * @return 时间表述
     */
    private static String formatToTimeDescription(long startTs, long endTs) {
        LocalDateTime start = LocalDateTime.ofInstant(Instant.ofEpochSecond(startTs), ZoneId.of("Asia/Shanghai"));
        LocalDateTime end = LocalDateTime.ofInstant(Instant.ofEpochSecond(endTs), ZoneId.of("Asia/Shanghai"));

        String date = start.format(DateTimeFormatter.ofPattern("M月d日(E)"));
        String timeRange = String.format("%s-%s",
                start.format(DateTimeFormatter.ofPattern("HH:mm")),
                end.format(DateTimeFormatter.ofPattern("HH:mm")));

        long duration = Duration.between(start, end).toMinutes();
        String durationStr = duration >= 60 ? (duration / 60.0) + "h" : duration + "min";

        return String.format("%s %s [%s]", date, timeRange, durationStr);
    }
}

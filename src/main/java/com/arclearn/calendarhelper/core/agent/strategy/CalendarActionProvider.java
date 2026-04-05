package com.arclearn.calendarhelper.core.agent.strategy;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Component
public class CalendarActionProvider {

    public List<String> getAvailableActions(JsonNode node) {
        List<String> actions = new ArrayList<>();
        actions.add("getEventDetail");

        if (!node.path("is_exception").asBoolean()) {
            actions.add("updateEventTime");
            actions.add("deleteEvent");
        }
        return actions;
    }

    public String getInsight(JsonNode node) {
        // 逻辑：如果日程在过去，提醒已结束
        long endTs = node.path("end_time").path("timestamp").asLong();
        if (endTs < Instant.now().getEpochSecond()) {
            return "🌑 该日程已结束。";
        }
        return "📅 准备就绪。";
    }
}

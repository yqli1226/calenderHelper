package com.arclearn.calendarhelper.tools.feishu;

import com.arclearn.calendarhelper.common.dto.CalendarEventDTO;
import com.arclearn.calendarhelper.core.agent.strategy.CalendarActionProvider;
import com.arclearn.calendarhelper.infrastructure.feishu.context.LarkContextHolder;
import com.arclearn.calendarhelper.web.controller.feishu.CalendarController;
import com.arclearn.calendarhelper.web.controller.feishu.ScheduleControllor;
import com.arclearn.calendarhelper.web.service.UserTokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;


/**
 * 飞书日历工具
 * agent调用飞书日历能力
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FeishuCalendarTool{

    @Autowired
    private ScheduleControllor scheduleService;

    @Autowired
    private CalendarController calendarService;

    @Autowired
    private UserTokenService userTokenService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final CalendarActionProvider actionProvider;


    /**
     *
     * @param date
     * @return
     * @throws Exception
     */
    @Tool("查询指定日期的日历日程列表。如果不指定日期，则查询今天的日程。")
    public List<CalendarEventDTO> listEvents(@P("查询日期，格式：YYYY-MM-DD") String date) throws Exception {
        // 1. 实体填充：从 LLM 提取的内容 (date) 转换为 Service 需要的格式
        long startTs = LocalDate.parse(date).atStartOfDay(ZoneId.of("Asia/Shanghai")).toEpochSecond();
        long endTs = LocalDate.parse(date).plusDays(1).atStartOfDay(ZoneId.of("Asia/Shanghai")).toEpochSecond();

        // 2. 环境参数填充：从上下文自动获取 OpenId 进而查询token 以获取calendarId
        String openId = LarkContextHolder.getOpenId();
        String userAccessToken =  userTokenService.getValidAccessToken(openId);
        String calendarId = calendarService.queryCalendarIdByOpenId(userAccessToken);

        log.info("Agent 触发工具：正在调用现有 Service 查询用户 {} 日历 {} 在 {} 的日程", openId, calendarId, date);

        try {
            // 3. 直接调用你已有的 Service 方法
            String jsonResult = scheduleService.getScheduleListForRobot(
                    userAccessToken,
                    calendarId,         // calendarId: 传入当前用户的 openId
                    String.valueOf(startTs),
                    String.valueOf(endTs)
            );

            JsonNode root = objectMapper.readTree(jsonResult);
            JsonNode items = root.path("items");

            List<CalendarEventDTO> results = new ArrayList<>();
            if (items.isArray()) {
                for (JsonNode item : items) {
                    // 3. JSON 转 DTO (语义化转换)
                    CalendarEventDTO dto = CalendarEventDTO.fromJsonNode(item);

                    // 4. 策略注入 (能力与决策)
                    dto.setAvailableActions(actionProvider.getAvailableActions(item));
                    dto.setInsight(actionProvider.getInsight(item));

                    results.add(dto);
                }
            }
            // 4. (可选) 结果脱敏或简化
            // 如果 Service 返回的 JSON 太大，可以在这里简单解析后只返回 summary 给 AI
            return results;

        } catch (Exception e) {
            log.error("调用 Service 查询日程失败", e);
            return List.of();
        }
    }

//    /**
//     *
//     * @return
//     */
//    @Tool("在飞书日历中创建一个新日程。")
//    public String createEvent() {
//
//    }


    @Tool("在飞书日历中创建一个新日程。")
    public String createEvent(
            @P("日程标题") String title,
            @P("开始时间，示例：2026-01-19 14:00:00") String startTime,
            @P("结束时间，示例：2026-01-19 15:00:00") String endTime) {

        log.info("Agent 正在调用飞书 API 创建日程: {}", title);

        // 此处参考交接文档中的“创建日程”接口逻辑，使用 larkApiClient.calendar().calendarEvent().create(...) 实现
        // 需注意飞书的 TimeInfo 结构体构造
        return "模拟创建成功（具体代码需根据交接文档字段对齐）";
    }

}

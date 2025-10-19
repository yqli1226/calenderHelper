package com.arclearn.calendarhelper.tool.feishu;

import com.alibaba.fastjson.JSONObject;
import com.arclearn.calendarhelper.service.UserTokenService;
import com.lark.oapi.core.request.RequestOptions;
import com.lark.oapi.service.calendar.CalendarService;
import com.lark.oapi.service.calendar.v4.model.Calendar;
import com.lark.oapi.service.calendar.v4.model.ListCalendarReq;
import com.lark.oapi.service.calendar.v4.model.ListCalendarResp;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.util.List;

/**
 * 飞书日历工具
 * agent调用飞书日历能力
 */
@Component
@RequiredArgsConstructor
public class FeishuCalendarTool{

    private final CalendarService calendarService;
    private final UserTokenService userTokenService; // 自定义的token管理服务


    @Tool(
            name = "feishu_calendar",
            description = "飞书日历工具，支持创建、查询、更新和删除日程"
    )
    public String execute(@ToolParam(description = "操作类型：CREATE(创建), QUERY(查询), UPDATE(更新), DELETE(删除)") String action,
                          @ToolParam(description = "参数JSON字符串") String params) {
        try{
            JSONObject jsonParams = JSONObject.parseObject(params);

            return switch (action) {
                case "create" -> createEvent(jsonParams);
//                case "query" -> queryEvent(jsonParams);
//                case "update" -> updateEvent(jsonParams);
//                case "delete" -> deleteEvent(jsonParams);
                default -> "未知操作";
            };
        } catch (Exception e) {
            return "操作失败：" + e.getMessage();
        }
    }

    @Tool(
            name = "create_calendar_event",
            description = "在飞书日历中创建新日程"
    )
    public String createEvent(
            @ToolParam(description = "日程标题") String summary,
            @ToolParam(description = "日程描述") String description,
            @ToolParam(description = "开始时间戳") Long startTime,
            @ToolParam(description = "结束时间戳") Long endTime,
            @ToolParam(description = "参与人列表") List<String> attendees
    ) throws Exception {
        String calendarId = getDefaultCalendarId();
        return null;
    }



    // 从用户上下文获取当前用户的token（示例：假设当前用户ID存在ThreadLocal中）
    private String getCurrentUserAccessToken() throws Exception {
        String userId = UserContext.getCurrentUserId(); // 自定义方法：获取当前操作的用户ID
        return userTokenService.getValidAccessToken(userId); // 从token管理服务获取有效token
    }

    /**
     * 获取用户默认日历ID
     */
    private String getDefaultCalendarId() throws Exception {
        // 1. 构造请求（可指定分页大小，确保能取到主日历）
        ListCalendarReq req = ListCalendarReq.newBuilder()
                .pageSize(20) // 一次最多取20个日历，足够覆盖用户常用日历
                .build();

        // 2. 关键：传递用户认证信息（必须包含userAccessToken，否则无权限）
        RequestOptions options = RequestOptions.newBuilder()
                .userAccessToken(getCurrentUserAccessToken()) // 从工具类的成员变量获取用户token
                .build();

        // 3. 调用接口获取日历列表
        ListCalendarResp resp = calendarService.v4().calendar().list(req, options); // v4版本需显式指定v4()

        // 4. 处理接口调用失败的情况（包含具体错误信息）
        if (!resp.success()) {
            throw new Exception(String.format("获取日历列表失败：code=%s, msg=%s, reqId=%s",
                    resp.getCode(), resp.getMsg(), resp.getRequestId()));
        }

        // 5. 处理日历列表为空的情况
        Calendar[] calendars = resp.getData().getItems(); // v4版本用getItems()获取列表
        if (calendars == null || calendars.length == 0) {
            throw new Exception("用户暂无日历，请先在飞书客户端创建至少一个日历");
        }

        // 6. 优先选择“主日历”（isPrimary=true），无则取第一个
        for (Calendar calendar : calendars) {
            if (calendar.getIsPrimary() != null && calendar.getIsPrimary()) {
                return calendar.getCalendarId();
            }
        }
        return calendars[0].getCalendarId();


//        ListCalendarReq request = ListCalendarReq.newBuilder().build();
//        ListCalendarResp response = calendarService.calendar().list(request);
//
//        if (!response.success() || response.getData().getCalendarList() == null ||
//                response.getData().getCalendarList().length == 0) {
//            throw new Exception("未找到日历，请先在飞书创建日历");
//        }
//        return response.getData().getCalendarList()[0].getCalendarId();
    }

    /**
     * 重载的createEvent方法，用于支持JSON参数
     */
    private String createEvent(JSONObject params) throws Exception {
        return createEvent(
                params.getString("summary"),
                params.getString("description"),
                params.getLong("startTime"),
                params.getLong("endTime"),
                params.getJSONArray("attendees").toJavaList(String.class)
        );
    }

//    /**
//     * 重载的queryEvents方法，用于支持JSON参数
//     */
//    private String queryEvent(JSONObject params) throws Exception {
//        return queryEvent(
//                params.getLong("startTime"),
//                params.getLong("endTime")
//        );
//    }
//
//    /**
//     * 重载的updateEvent方法，用于支持JSON参数
//     */
//    private String updateEvent(JSONObject params) throws Exception {
//        return updateEvent(
//                params.getString("eventId"),
//                params.getString("summary"),
//                params.getString("description")
//        );
//    }
//
//    /**
//     * 重载的deleteEvent方法，用于支持JSON参数
//     */
//    private String deleteEvent(JSONObject params) throws Exception {
//        return deleteEvent(params.getString("eventId"));
//    }


    // TODO 下面两个方法目前只会返回execute的内容，具体如何修改需要看测试结果
    // 添加getName方法
    public String getName() {
        try {
            Field field = this.getClass().getMethod("execute").getAnnotation(Tool.class).getClass().getDeclaredField("name");
            field.setAccessible(true);
            return (String) field.get(this.getClass().getMethod("execute").getAnnotation(Tool.class));
        } catch (NoSuchFieldException | NoSuchMethodException | IllegalAccessException e) {
            return "unknown";
        }
    }

    // 添加getDescription方法
    public String getDescription() {
        try {
            Field field = this.getClass().getMethod("execute").getAnnotation(Tool.class).getClass().getDeclaredField("description");
            field.setAccessible(true);
            return (String) field.get(this.getClass().getMethod("execute").getAnnotation(Tool.class));
        } catch (NoSuchFieldException | NoSuchMethodException | IllegalAccessException e) {
            return "unknown";
        }
    }
}

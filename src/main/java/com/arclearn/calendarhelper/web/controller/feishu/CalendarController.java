package com.arclearn.calendarhelper.web.controller.feishu;

import com.arclearn.calendarhelper.application.calendar.CalendarApplicationService;
import com.arclearn.calendarhelper.application.calendar.CalendarQueryException;
import com.arclearn.calendarhelper.common.config.FeishuWebConfig;
import com.arclearn.calendarhelper.web.entity.feishu.CreatedCalenderReq;
import com.google.gson.JsonParser;
import com.lark.oapi.core.request.RequestOptions;
import com.lark.oapi.core.utils.Jsons;
import com.lark.oapi.service.calendar.v4.model.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.nio.charset.StandardCharsets;

@Service
@Tag(name = "日历", description = "日历增删改查接口")
public class CalendarController {
    // 构建client
    @Resource
    private FeishuWebConfig feishuWebConfig;

    @Resource
    private CalendarApplicationService calendarApplicationService;

    @Operation(summary = "创建共享日历", description = "创建共享日历")
    public String createdCalender(@Parameter(description = "用户token", example = "t-g1044qeGEDXTB6NDJOGV4JQCYDGHRBARFTGT123") @RequestParam String userAccessToken,
                                  @RequestBody CreatedCalenderReq createdCalenderReq) {
        // 创建请求对象
        CreateCalendarReq req = CreateCalendarReq.newBuilder()
                .calendar(Calendar.newBuilder()
                        .summary(createdCalenderReq.getSummary())
                        .description(createdCalenderReq.getDescription())
                        .permissions(createdCalenderReq.getPermissions())
                        .color(createdCalenderReq.getColor())
                        .summaryAlias(createdCalenderReq.getSummaryAlias())
                        .build())
                .build();
        // 发起请求
        CreateCalendarResp resp = null;
        try {
            resp = feishuWebConfig.getClient().calendar().v4().calendar().create(req, RequestOptions.newBuilder()
                    .userAccessToken(userAccessToken)
                    .build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // 处理服务端错误
        if(!resp.success()) {
            System.out.println(String.format("code:%s,msg:%s,reqId:%s, resp:%s",
                    resp.getCode(), resp.getMsg(), resp.getRequestId(), Jsons.createGSON(true, false).toJson(JsonParser.parseString(new String(resp.getRawResponse().getBody(), StandardCharsets.UTF_8)))));
            return Jsons.DEFAULT.toJson(resp.getData());
        }else {
            System.out.println(Jsons.DEFAULT.toJson(resp.getData()));
            return "成功";
        }
    }
    @Operation(summary = "删除共享日历", description = "删除共享日历")
    public String deleteCalender(@Parameter(description = "用户token", example = "t-g1044qeGEDXTB6NDJOGV4JQCYDGHRBARFTGT123") @RequestParam String userAccessToken,
                                 @Parameter(description = "日历 ID", example = "feishu.cn_xxxxxxxxxx@group.calendar.feishu.cn") @RequestParam String calendarId) {
        // 创建请求对象
        DeleteCalendarReq req = DeleteCalendarReq.newBuilder()
                .calendarId(calendarId)
                .build();
        // 发起请求
        DeleteCalendarResp resp = null;
        try {
            resp = feishuWebConfig.getClient().calendar().v4().calendar().delete(req, RequestOptions.newBuilder()
                    .userAccessToken(userAccessToken)
                    .build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // 处理服务端错误
        if(!resp.success()) {
            System.out.println(String.format("code:%s,msg:%s,reqId:%s, resp:%s",
                    resp.getCode(), resp.getMsg(), resp.getRequestId(), Jsons.createGSON(true, false).toJson(JsonParser.parseString(new String(resp.getRawResponse().getBody(), StandardCharsets.UTF_8)))));
            return Jsons.DEFAULT.toJson(resp.getData());
        }else {
            System.out.println(Jsons.DEFAULT.toJson(resp.getData()));
            return "成功";
        }
    }
    @Operation(summary = "查询日历列表", description = "查询日历列表")
    public String getCalenderList(@Parameter(description = "用户token", example = "t-g1044qeGEDXTB6NDJOGV4JQCYDGHRBARFTGT123") @RequestParam String userAccessToken,
            @Parameter(description = "页面大小", example = "500") @RequestParam int pageSize ) {
        // 创建请求对象
        ListCalendarReq req = ListCalendarReq.newBuilder()
                .pageSize(pageSize)
                .build();
        ListCalendarResp resp = null;

        try {
            // 发起请求
            resp = feishuWebConfig.getClient().calendar().v4().calendar().list(req, RequestOptions.newBuilder()
                    .userAccessToken(userAccessToken)
                    .build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // 处理服务端错误
        if(!resp.success()) {
            System.out.println(String.format("code:%s,msg:%s,reqId:%s, resp:%s",
                    resp.getCode(), resp.getMsg(), resp.getRequestId(), Jsons.createGSON(true, false).toJson(JsonParser.parseString(new String(resp.getRawResponse().getBody(), StandardCharsets.UTF_8)))));
            return Jsons.DEFAULT.toJson(resp.getData());
        }else {
            System.out.println(Jsons.DEFAULT.toJson(resp.getData()));
            return Jsons.DEFAULT.toJson(resp.getData());
        }
    }
    @Operation(summary = "修改日历列表", description = "修改日历列表")
    public String updataCalender(@Parameter(description = "用户token", example = "t-g1044qeGEDXTB6NDJOGV4JQCYDGHRBARFTGT123") @RequestParam String userAccessToken
            ,@RequestBody CreatedCalenderReq createdCalenderReq) {
        // 创建请求对象
        PatchCalendarReq req = PatchCalendarReq.newBuilder()
                .calendar(Calendar.newBuilder()
                        .summary(createdCalenderReq.getSummary())
                        .description(createdCalenderReq.getDescription())
                        .permissions(createdCalenderReq.getPermissions())
                        .color(createdCalenderReq.getColor())
                        .summaryAlias(createdCalenderReq.getSummaryAlias())
                        .build())
                .build();

        // 发起请求
        PatchCalendarResp resp = null;
        try {
            resp = feishuWebConfig.getClient().calendar().v4().calendar().patch(req, RequestOptions.newBuilder()
                    .userAccessToken(userAccessToken)
                    .build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        // 处理服务端错误
        if(!resp.success()) {
            System.out.println(String.format("code:%s,msg:%s,reqId:%s, resp:%s",
                    resp.getCode(), resp.getMsg(), resp.getRequestId(), Jsons.createGSON(true, false).toJson(JsonParser.parseString(new String(resp.getRawResponse().getBody(), StandardCharsets.UTF_8)))));
            return Jsons.DEFAULT.toJson(resp.getData());
        }else {
            System.out.println(Jsons.DEFAULT.toJson(resp.getData()));
            return "成功";
        }
    }
    // TODO 主日历与用户强绑定正常使用是不会变的，所以持久化下来加入缓存中查询提速
    /**
     * 委托 {@link CalendarApplicationService#queryPrimaryCalendarId(String)}，供遗留 HTTP/Swagger 调试调用。
     */
    public String queryCalendarIdByOpenId(String userAccessToken) throws Exception {
        try {
            return calendarApplicationService.queryPrimaryCalendarId(userAccessToken);
        } catch (CalendarQueryException e) {
            throw new Exception(e.getMessage(), e);
        }
    }
}

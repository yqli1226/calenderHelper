package com.arclearn.calendarhelper.application.calendar;

import com.arclearn.calendarhelper.common.config.FeishuWebConfig;
import com.arclearn.calendarhelper.common.dto.CalendarEventDTO;
import com.arclearn.calendarhelper.core.agent.strategy.CalendarActionProvider;
import com.arclearn.calendarhelper.web.service.UserTokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lark.oapi.core.request.RequestOptions;
import com.lark.oapi.core.utils.Jsons;
import com.lark.oapi.service.calendar.v4.enums.BatchFreebusyUserIdTypeEnum;
import com.lark.oapi.service.calendar.v4.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * 飞书日历应用服务：SDK 强类型调用、DTO 映射、统一时区与错误语义，供 HTTP 演示接口与 LangChain4j Tool 共用。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CalendarApplicationService {

    public static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final String USER_ID_TYPE_OPEN_ID = "open_id";
    private static final int ROBOT_LIST_PAGE_SIZE = 50;
    /** 列表接口允许的最大 pageSize（飞书文档常见上限 1000，此处取 500 以平衡单次负载） */
    private static final int LIST_PAGE_SIZE_RANGE = 500;
    /** 飞书 batch freebusy 单次查询时间跨度上限约 14 天，此处按 13 天留余量 */
    private static final int FREEBUSY_MAX_DAYS = 13;

    private final FeishuWebConfig feishuWebConfig;
    private final UserTokenService userTokenService;
    private final CalendarActionProvider actionProvider;
    private final ObjectMapper objectMapper;

    /**
     * 解析用户主日历 ID（与原先 {@code CalendarController#queryCalendarIdByOpenId} 行为一致）。
     *
     * @param userAccessToken 用户级访问令牌（user_access_token）
     * @return 主日历 ID（calendar_id）
     * @throws CalendarQueryException 当飞书接口失败、无主日历或调用异常时抛出
     */
    public String queryPrimaryCalendarId(String userAccessToken) {
        PrimaryCalendarReq req = PrimaryCalendarReq.newBuilder()
                .userIdType(USER_ID_TYPE_OPEN_ID)
                .build();
        RequestOptions options = RequestOptions.newBuilder()
                .userAccessToken(userAccessToken)
                .build();
        try {
            PrimaryCalendarResp resp = feishuWebConfig.getClient().calendar().v4().calendar().primary(req, options);
            if (!resp.success()) {
                String detail = feishuErrorBody(resp);
                throw new CalendarQueryException("[日历] 获取主日历失败: code=" + resp.getCode() + " msg=" + resp.getMsg() + detail);
            }
            if (resp.getData() == null || resp.getData().getCalendars() == null || resp.getData().getCalendars().length == 0) {
                throw new CalendarQueryException("[日历] 未找到主日历，请检查飞书日历权限。");
            }
            return resp.getData().getCalendars()[0].getCalendar().getCalendarId();
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            throw new CalendarQueryException("[日历] 获取主日历异常: " + e.getMessage(), e);
        }
    }

    /**
     * 按本地日查询日程（供 Agent Tool）；空列表表示当日无日程，与失败区分。
     *
     * @param openId 飞书用户 open_id
     * @param date   目标日期（上海时区本地日）
     * @return 当日日程 DTO 列表，无数据时返回空列表
     * @throws CalendarQueryException 当上下文缺失、鉴权失败或飞书查询异常时抛出
     */
    public List<CalendarEventDTO> listEventsByLocalDate(String openId, LocalDate date) {
        if (openId == null || openId.isBlank()) {
            throw new CalendarQueryException("[上下文缺失] 无法识别当前飞书用户，请先完成授权。");
        }
        try {
            String userAccessToken = userTokenService.getValidAccessToken(openId);
            String calendarId = queryPrimaryCalendarId(userAccessToken);
            long startTs = date.atStartOfDay(SHANGHAI).toEpochSecond();
            long endTs = date.plusDays(1).atStartOfDay(SHANGHAI).toEpochSecond();
            ListCalendarEventResp resp = listCalendarEvents(
                    userAccessToken, calendarId,
                    String.valueOf(startTs), String.valueOf(endTs),
                    null, ROBOT_LIST_PAGE_SIZE, USER_ID_TYPE_OPEN_ID);
            if (!resp.success()) {
                throw new CalendarQueryException(
                        String.format("[日历查询失败] code=%s msg=%s", resp.getCode(), resp.getMsg()));
            }
            return mapResponseToDtos(resp);
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("listEventsByLocalDate failed openId={}", openId, e);
            throw new CalendarQueryException("[日历查询失败] " + e.getMessage(), e);
        }
    }

    /**
     * 将自然语言日期规范化：空/空白则今天；否则解析 YYYY-MM-DD。
     *
     * @param dateParam 日期字符串（可空）
     * @return 解析后的本地日期（上海时区）
     * @throws CalendarQueryException 当日期格式非法时抛出
     */
    public LocalDate resolveLocalDateOrToday(String dateParam) {
        if (dateParam == null || dateParam.isBlank()) {
            return LocalDate.now(SHANGHAI);
        }
        try {
            return LocalDate.parse(dateParam.trim(), DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (DateTimeParseException e) {
            throw new CalendarQueryException(
                    "[参数错误] 日期需为 YYYY-MM-DD，收到: " + dateParam);
        }
    }

    /**
     * 底层列表接口，供 HTTP 层保持与原 Feishu JSON 一致；不抛业务异常时由调用方判断 {@code success}。
     *
     * @param userAccessToken 用户 access token
     * @param calendarId      日历 ID
     * @param startTime       起始时间戳（秒）
     * @param endTime         结束时间戳（秒）
     * @param pageToken       分页 token，可空
     * @param pageSize        每页大小
     * @param userIdType      用户 ID 类型（如 open_id）
     * @return 飞书原始列表响应对象
     * @throws Exception SDK 调用异常时透传
     */
    public ListCalendarEventResp listCalendarEvents(String userAccessToken, String calendarId,
                                                    String startTime, String endTime, String pageToken,
                                                    int pageSize, String userIdType) throws Exception {
        ListCalendarEventReq.Builder builder = ListCalendarEventReq.newBuilder()
                .calendarId(calendarId)
                .pageSize(pageSize)
                .startTime(startTime)
                .endTime(endTime)
                .userIdType(userIdType);
        if (pageToken != null && !pageToken.isBlank()) {
            builder.pageToken(pageToken);
        }
        ListCalendarEventReq req = builder.build();
        return feishuWebConfig.getClient().calendar().v4().calendarEvent().list(req,
                RequestOptions.newBuilder().userAccessToken(userAccessToken).build());
    }

    /**
     * 机器人拉列表（单页），内部供兼容旧调用。
     *
     * @param userAccessToken 用户 access token
     * @param calendarId      日历 ID
     * @param startTime       起始时间戳（秒）
     * @param endTime         结束时间戳（秒）
     * @return 飞书原始列表响应对象
     * @throws Exception SDK 调用异常时透传
     */
    public ListCalendarEventResp listCalendarEventsForRobot(String userAccessToken, String calendarId,
                                                            String startTime, String endTime) throws Exception {
        return listCalendarEvents(userAccessToken, calendarId, startTime, endTime,
                null, ROBOT_LIST_PAGE_SIZE, USER_ID_TYPE_OPEN_ID);
    }

    private List<CalendarEventDTO> mapResponseToDtos(ListCalendarEventResp resp) throws Exception {
        if (resp.getData() == null) {
            return List.of();
        }
        String dataJson = Jsons.DEFAULT.toJson(resp.getData());
        JsonNode root = objectMapper.readTree(dataJson);
        JsonNode items = root.path("items");
        List<CalendarEventDTO> results = new ArrayList<>();
        if (!items.isArray()) {
            return results;
        }
        for (JsonNode item : items) {
            CalendarEventDTO dto = CalendarEventDTO.fromJsonNode(item);
            dto.setAvailableActions(actionProvider.getAvailableActions(item));
            dto.setInsight(actionProvider.getInsight(item));
            results.add(dto);
        }
        return results;
    }

    private String feishuErrorBody(PrimaryCalendarResp resp) {
        try {
            if (resp.getRawResponse() != null && resp.getRawResponse().getBody() != null) {
                return " body=" + new String(resp.getRawResponse().getBody(), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /**
     * 最小创建日程：标题 + 上海时区起止本地时间（供 Agent Tool）。
     *
     * @param openId 飞书用户 open_id
     * @param title  日程标题
     * @param start  开始时间（上海本地）
     * @param end    结束时间（上海本地）
     * @return 创建成功文案（包含 eventId）
     * @throws CalendarQueryException 当参数非法、鉴权失败或创建调用异常时抛出
     */
    public String createMinimalEvent(String openId, String title, LocalDateTime start, LocalDateTime end) {
        if (openId == null || openId.isBlank()) {
            throw new CalendarQueryException("[上下文缺失] 无法识别当前飞书用户，请先完成授权。");
        }
        if (title == null || title.isBlank()) {
            throw new CalendarQueryException("[参数错误] 日程标题不能为空。");
        }
        if (start == null || end == null || !end.isAfter(start)) {
            throw new CalendarQueryException("[参数错误] 结束时间必须晚于开始时间。");
        }
        try {
            String userAccessToken = userTokenService.getValidAccessToken(openId);
            String calendarId = queryPrimaryCalendarId(userAccessToken);
            String startTs = String.valueOf(start.atZone(SHANGHAI).toEpochSecond());
            String endTs = String.valueOf(end.atZone(SHANGHAI).toEpochSecond());
            CalendarEvent event = CalendarEvent.newBuilder()
                    .summary(title)
                    .description("")
                    .needNotification(false)
                    .visibility("default")
                    .attendeeAbility("can_see_others")
                    .freeBusyStatus("busy")
                    .startTime(TimeInfo.newBuilder()
                            .timestamp(startTs)
                            .timezone(SHANGHAI.getId())
                            .build())
                    .endTime(TimeInfo.newBuilder()
                            .timestamp(endTs)
                            .timezone(SHANGHAI.getId())
                            .build())
                    .build();
            CreateCalendarEventReq req = CreateCalendarEventReq.newBuilder()
                    .calendarId(calendarId)
                    .userIdType(USER_ID_TYPE_OPEN_ID)
                    .calendarEvent(event)
                    .build();
            CreateCalendarEventResp resp = feishuWebConfig.getClient().calendar().v4().calendarEvent().create(req,
                    RequestOptions.newBuilder().userAccessToken(userAccessToken).build());
            if (!resp.success()) {
                throw new CalendarQueryException(
                        String.format("[创建日程失败] code=%s msg=%s", resp.getCode(), resp.getMsg()));
            }
            String eventId = resp.getData() != null && resp.getData().getEvent() != null
                    ? resp.getData().getEvent().getEventId() : "";
            return "[创建成功] eventId=" + eventId;
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("createMinimalEvent failed openId={}", openId, e);
            throw new CalendarQueryException("[创建日程失败] " + e.getMessage(), e);
        }
    }

    /**
     * 删除主日历下的日程（供 Agent / HTTP 共用）。
     *
     * @param openId           飞书用户 open_id
     * @param eventId          日程 ID
     * @param needNotification 是否通知参与者
     * @return 删除成功文案
     * @throws CalendarQueryException 当参数非法、鉴权失败或删除调用异常时抛出
     */
    public String deleteCalendarEvent(String openId, String eventId, boolean needNotification) {
        requireOpenId(openId);
        if (eventId == null || eventId.isBlank()) {
            throw new CalendarQueryException("[参数错误] eventId 不能为空。");
        }
        try {
            String userAccessToken = userTokenService.getValidAccessToken(openId);
            String calendarId = queryPrimaryCalendarId(userAccessToken);
            return deleteCalendarEventWithUserToken(userAccessToken, calendarId, eventId, needNotification);
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("deleteCalendarEvent failed openId={} eventId={}", openId, eventId, e);
            throw new CalendarQueryException("[删除日程失败] " + e.getMessage(), e);
        }
    }

    /**
     * 使用已持有的 user_access_token 删除日程（供 HTTP 演示层传入显式 calendarId 时使用）。
     *
     * @param userAccessToken  用户 access token
     * @param calendarId       日历 ID
     * @param eventId          日程 ID
     * @param needNotification 是否通知参与者
     * @return 删除成功文案
     * @throws CalendarQueryException 当参数非法或删除调用异常时抛出
     */
    public String deleteCalendarEventWithUserToken(String userAccessToken, String calendarId, String eventId,
                                                   boolean needNotification) {
        if (userAccessToken == null || userAccessToken.isBlank()) {
            throw new CalendarQueryException("[参数错误] user_access_token 不能为空。");
        }
        if (calendarId == null || calendarId.isBlank() || eventId == null || eventId.isBlank()) {
            throw new CalendarQueryException("[参数错误] calendarId 与 eventId 不能为空。");
        }
        try {
            DeleteCalendarEventReq req = DeleteCalendarEventReq.newBuilder()
                    .calendarId(calendarId)
                    .eventId(eventId)
                    .needNotification(Boolean.toString(needNotification))
                    .build();
            DeleteCalendarEventResp resp = feishuWebConfig.getClient().calendar().v4().calendarEvent().delete(req,
                    RequestOptions.newBuilder().userAccessToken(userAccessToken).build());
            if (!resp.success()) {
                throw new CalendarQueryException(
                        String.format("[删除日程失败] code=%s msg=%s", resp.getCode(), resp.getMsg()));
            }
            return "[删除成功] eventId=" + eventId;
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("deleteCalendarEventWithUserToken failed calendarId={} eventId={}", calendarId, eventId, e);
            throw new CalendarQueryException("[删除日程失败] " + e.getMessage(), e);
        }
    }

    /**
     * 更新主日历日程：可更新标题与/或起止时间（至少提供一项变更）。
     *
     * @param openId  飞书用户 open_id
     * @param eventId 日程 ID
     * @param title   新标题，{@code null} 表示不改
     * @param start   新开始时间（上海），{@code null} 表示不改
     * @param end     新结束时间（上海），{@code null} 表示不改
     * @return 更新成功文案
     * @throws CalendarQueryException 当参数非法、鉴权失败或更新调用异常时抛出
     */
    public String patchCalendarEvent(String openId, String eventId, String title,
                                     LocalDateTime start, LocalDateTime end) {
        requireOpenId(openId);
        if (eventId == null || eventId.isBlank()) {
            throw new CalendarQueryException("[参数错误] eventId 不能为空。");
        }
        if (title == null && start == null && end == null) {
            throw new CalendarQueryException("[参数错误] 请至少提供标题或开始/结束时间中的一项用于更新。");
        }
        if (start != null && end != null && !end.isAfter(start)) {
            throw new CalendarQueryException("[参数错误] 结束时间必须晚于开始时间。");
        }
        try {
            String userAccessToken = userTokenService.getValidAccessToken(openId);
            String calendarId = queryPrimaryCalendarId(userAccessToken);
            CalendarEvent.Builder patchBuilder = CalendarEvent.newBuilder();
            if (title != null && !title.isBlank()) {
                patchBuilder.summary(title);
            }
            if (start != null && end != null) {
                String startTs = String.valueOf(start.atZone(SHANGHAI).toEpochSecond());
                String endTs = String.valueOf(end.atZone(SHANGHAI).toEpochSecond());
                patchBuilder
                        .startTime(TimeInfo.newBuilder()
                                .timestamp(startTs)
                                .timezone(SHANGHAI.getId())
                                .build())
                        .endTime(TimeInfo.newBuilder()
                                .timestamp(endTs)
                                .timezone(SHANGHAI.getId())
                                .build());
            } else if (start != null || end != null) {
                throw new CalendarQueryException("[参数错误] 更新起止时间时请同时提供开始与结束时间。");
            }
            PatchCalendarEventReq req = PatchCalendarEventReq.newBuilder()
                    .calendarId(calendarId)
                    .eventId(eventId)
                    .userIdType(USER_ID_TYPE_OPEN_ID)
                    .calendarEvent(patchBuilder.build())
                    .build();
            PatchCalendarEventResp resp = feishuWebConfig.getClient().calendar().v4().calendarEvent().patch(req,
                    RequestOptions.newBuilder().userAccessToken(userAccessToken).build());
            if (!resp.success()) {
                throw new CalendarQueryException(
                        String.format("[更新日程失败] code=%s msg=%s", resp.getCode(), resp.getMsg()));
            }
            return "[更新成功] eventId=" + eventId;
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("patchCalendarEvent failed openId={} eventId={}", openId, eventId, e);
            throw new CalendarQueryException("[更新日程失败] " + e.getMessage(), e);
        }
    }

    /**
     * 按 eventId 获取单条日程（主日历），映射为 {@link CalendarEventDTO}。
     *
     * @param openId  飞书用户 open_id
     * @param eventId 日程 ID
     * @return 单条日程 DTO；与列表项结构一致时注入策略文案
     * @throws CalendarQueryException 当参数非法、鉴权失败、接口失败或响应缺失事件时抛出
     */
    public CalendarEventDTO getCalendarEvent(String openId, String eventId) {
        requireOpenId(openId);
        if (eventId == null || eventId.isBlank()) {
            throw new CalendarQueryException("[参数错误] eventId 不能为空。");
        }
        try {
            String userAccessToken = userTokenService.getValidAccessToken(openId);
            String calendarId = queryPrimaryCalendarId(userAccessToken);
            GetCalendarEventReq req = GetCalendarEventReq.newBuilder()
                    .calendarId(calendarId)
                    .eventId(eventId)
                    .userIdType(USER_ID_TYPE_OPEN_ID)
                    .build();
            GetCalendarEventResp resp = feishuWebConfig.getClient().calendar().v4().calendarEvent().get(req,
                    RequestOptions.newBuilder().userAccessToken(userAccessToken).build());
            if (!resp.success()) {
                throw new CalendarQueryException(
                        String.format("[获取日程失败] code=%s msg=%s", resp.getCode(), resp.getMsg()));
            }
            if (resp.getData() == null || resp.getData().getEvent() == null) {
                throw new CalendarQueryException("[获取日程失败] 响应无日程数据。");
            }
            CalendarEvent ev = resp.getData().getEvent();
            String json = Jsons.DEFAULT.toJson(ev);
            JsonNode node = objectMapper.readTree(json);
            CalendarEventDTO dto = CalendarEventDTO.fromJsonNode(node);
            dto.setAvailableActions(actionProvider.getAvailableActions(node));
            dto.setInsight(actionProvider.getInsight(node));
            return dto;
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("getCalendarEvent failed openId={} eventId={}", openId, eventId, e);
            throw new CalendarQueryException("[获取日程失败] " + e.getMessage(), e);
        }
    }

    /**
     * 按本地日起止范围查询日程（闭区间），自动翻页聚合。
     *
     * @param openId         飞书用户 open_id
     * @param startInclusive 起始日（含）
     * @param endInclusive   结束日（含）
     * @return 日程列表；无数据为空列表
     * @throws CalendarQueryException 当参数非法、鉴权失败或分页查询异常时抛出
     */
    public List<CalendarEventDTO> listEventsByLocalDateRange(String openId, LocalDate startInclusive,
                                                             LocalDate endInclusive) {
        requireOpenId(openId);
        if (startInclusive == null || endInclusive == null) {
            throw new CalendarQueryException("[参数错误] 起止日期不能为空。");
        }
        if (endInclusive.isBefore(startInclusive)) {
            throw new CalendarQueryException("[参数错误] 结束日不能早于起始日。");
        }
        try {
            String userAccessToken = userTokenService.getValidAccessToken(openId);
            String calendarId = queryPrimaryCalendarId(userAccessToken);
            long startTs = startInclusive.atStartOfDay(SHANGHAI).toEpochSecond();
            long endTs = endInclusive.plusDays(1).atStartOfDay(SHANGHAI).toEpochSecond();
            List<CalendarEventDTO> aggregated = new ArrayList<>();
            String pageToken = null;
            while (true) {
                ListCalendarEventResp resp = listCalendarEvents(
                        userAccessToken, calendarId,
                        String.valueOf(startTs), String.valueOf(endTs),
                        pageToken, LIST_PAGE_SIZE_RANGE, USER_ID_TYPE_OPEN_ID);
                if (!resp.success()) {
                    throw new CalendarQueryException(
                            String.format("[日历查询失败] code=%s msg=%s", resp.getCode(), resp.getMsg()));
                }
                aggregated.addAll(mapResponseToDtos(resp));
                if (resp.getData() == null) {
                    break;
                }
                Boolean hasMore = resp.getData().getHasMore();
                String next = resp.getData().getPageToken();
                if (Boolean.TRUE.equals(hasMore) && next != null && !next.isBlank()) {
                    pageToken = next;
                } else {
                    break;
                }
            }
            return aggregated;
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("listEventsByLocalDateRange failed openId={}", openId, e);
            throw new CalendarQueryException("[日历查询失败] " + e.getMessage(), e);
        }
    }

    /**
     * 查询当前用户在时间窗内的闲忙（主日历维度 batch freebusy），返回飞书响应 JSON 字符串供 Agent 解析。
     * <p>
     * 时间跨度不得超过约 {@value #FREEBUSY_MAX_DAYS} 天（飞书限制约两周）。
     *
     * @param openId 飞书用户 open_id（与 batch 中 user_ids 一致）
     * @param start  区间开始（上海）
     * @param end    区间结束（上海）
     * @return 闲忙查询响应体 JSON 字符串
     * @throws CalendarQueryException 当参数非法、鉴权失败或闲忙查询异常时抛出
     */
    public String queryFreeBusyForOpenUser(String openId, LocalDateTime start, LocalDateTime end) {
        requireOpenId(openId);
        if (start == null || end == null || !end.isAfter(start)) {
            throw new CalendarQueryException("[参数错误] 闲忙查询需结束时间晚于开始时间。");
        }
        if (start.plusDays(FREEBUSY_MAX_DAYS).isBefore(end)) {
            throw new CalendarQueryException(
                    "[参数错误] 闲忙查询跨度不得超过 " + FREEBUSY_MAX_DAYS + " 天，请缩小时间范围。");
        }
        try {
            String userAccessToken = userTokenService.getValidAccessToken(openId);
            ZonedDateTime zStart = start.atZone(SHANGHAI);
            ZonedDateTime zEnd = end.atZone(SHANGHAI);
            String timeMin = zStart.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            String timeMax = zEnd.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            BatchFreebusyReqBody body = BatchFreebusyReqBody.newBuilder()
                    .timeMin(timeMin)
                    .timeMax(timeMax)
                    .userIds(new String[]{openId})
                    .build();
            BatchFreebusyReq req = BatchFreebusyReq.newBuilder()
                    .userIdType(BatchFreebusyUserIdTypeEnum.OPEN_ID)
                    .batchFreebusyReqBody(body)
                    .build();
            BatchFreebusyResp resp = feishuWebConfig.getClient().calendar().v4().freebusy().batch(req,
                    RequestOptions.newBuilder().userAccessToken(userAccessToken).build());
            if (!resp.success()) {
                throw new CalendarQueryException(
                        String.format("[闲忙查询失败] code=%s msg=%s", resp.getCode(), resp.getMsg()));
            }
            return Jsons.DEFAULT.toJson(resp.getData());
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("queryFreeBusyForOpenUser failed openId={}", openId, e);
            throw new CalendarQueryException("[闲忙查询失败] " + e.getMessage(), e);
        }
    }

    /**
     * 创建日程：在 {@link #createMinimalEvent} 基础上可选传入 RRULE 循环规则（如周例会）。
     *
     * @param openId     飞书用户 open_id
     * @param title      标题
     * @param start      开始时间
     * @param end        结束时间
     * @param recurrence 循环规则，空则与最小创建一致
     * @return 创建成功说明（含 eventId）
     * @throws CalendarQueryException 当参数非法、鉴权失败或创建调用异常时抛出
     */
    public String createEventWithOptionalRecurrence(String openId, String title, LocalDateTime start, LocalDateTime end,
                                                    String recurrence) {
        if (recurrence == null || recurrence.isBlank()) {
            return createMinimalEvent(openId, title, start, end);
        }
        requireOpenId(openId);
        if (title == null || title.isBlank()) {
            throw new CalendarQueryException("[参数错误] 日程标题不能为空。");
        }
        if (start == null || end == null || !end.isAfter(start)) {
            throw new CalendarQueryException("[参数错误] 结束时间必须晚于开始时间。");
        }
        try {
            String userAccessToken = userTokenService.getValidAccessToken(openId);
            String calendarId = queryPrimaryCalendarId(userAccessToken);
            String startTs = String.valueOf(start.atZone(SHANGHAI).toEpochSecond());
            String endTs = String.valueOf(end.atZone(SHANGHAI).toEpochSecond());
            CalendarEvent event = CalendarEvent.newBuilder()
                    .summary(title)
                    .description("")
                    .needNotification(false)
                    .visibility("default")
                    .attendeeAbility("can_see_others")
                    .freeBusyStatus("busy")
                    .recurrence(recurrence.trim())
                    .startTime(TimeInfo.newBuilder()
                            .timestamp(startTs)
                            .timezone(SHANGHAI.getId())
                            .build())
                    .endTime(TimeInfo.newBuilder()
                            .timestamp(endTs)
                            .timezone(SHANGHAI.getId())
                            .build())
                    .build();
            CreateCalendarEventReq req = CreateCalendarEventReq.newBuilder()
                    .calendarId(calendarId)
                    .userIdType(USER_ID_TYPE_OPEN_ID)
                    .calendarEvent(event)
                    .build();
            CreateCalendarEventResp resp = feishuWebConfig.getClient().calendar().v4().calendarEvent().create(req,
                    RequestOptions.newBuilder().userAccessToken(userAccessToken).build());
            if (!resp.success()) {
                throw new CalendarQueryException(
                        String.format("[创建日程失败] code=%s msg=%s", resp.getCode(), resp.getMsg()));
            }
            String eventId = resp.getData() != null && resp.getData().getEvent() != null
                    ? resp.getData().getEvent().getEventId() : "";
            return "[创建成功] eventId=" + eventId;
        } catch (CalendarQueryException e) {
            throw e;
        } catch (Exception e) {
            log.error("createEventWithOptionalRecurrence failed openId={}", openId, e);
            throw new CalendarQueryException("[创建日程失败] " + e.getMessage(), e);
        }
    }

    /**
     * 统一校验 open_id 是否存在。
     *
     * @param openId 飞书用户 open_id
     * @throws CalendarQueryException 当 openId 为空时抛出
     */
    private static void requireOpenId(String openId) {
        if (openId == null || openId.isBlank()) {
            throw new CalendarQueryException("[上下文缺失] 无法识别当前飞书用户，请先完成授权。");
        }
    }
}

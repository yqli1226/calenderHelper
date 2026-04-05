package com.arclearn.calendarhelper.application.calendar;

import java.time.LocalDateTime;

/**
 * 批量更新日程的单条规格：event_id 与白名单一致；标题与起止时间至少一项有变更语义（见 {@link CalendarApplicationService#patchCalendarEventsBatch}）。
 * <p>
 * Tool 层行格式：{@code event_id|标题|开始|结束}，四段以竖线分隔；标题与各时间可留空表示不改（改时间须开始、结束同时非空）。
 *
 * @param eventId 飞书 event_id（勿含竖线）
 * @param title   新标题，{@code null} 或空白表示不改标题
 * @param start   新开始时间，与 {@code end} 成对为 null 或成对非空
 * @param end     新结束时间
 */
public record CalendarBatchPatchItem(String eventId, String title, LocalDateTime start, LocalDateTime end) {
}

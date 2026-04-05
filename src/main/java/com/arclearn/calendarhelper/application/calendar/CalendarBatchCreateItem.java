package com.arclearn.calendarhelper.application.calendar;

import java.time.LocalDateTime;

/**
 * 批量最小创建日程的单条规格：标题与上海本地起止时间，供 {@link CalendarApplicationService#createMinimalEventsBatch} 使用。
 * <p>
 * Tool 层按「每行 {@code 标题|yyyy-MM-dd HH:mm:ss|yyyy-MM-dd HH:mm:ss}」解析；标题中请勿包含竖线 {@code |}。
 *
 * @param title 日程标题
 * @param start 开始时间（上海语义，与 {@link CalendarApplicationService#createMinimalEvent} 一致）
 * @param end   结束时间
 */
public record CalendarBatchCreateItem(String title, LocalDateTime start, LocalDateTime end) {
}

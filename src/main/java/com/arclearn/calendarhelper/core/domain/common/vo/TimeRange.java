package com.arclearn.calendarhelper.core.domain.common.vo;

import java.time.Duration;
import java.time.LocalTime;
import java.util.Objects;

/**
 * 值对象： 时间范围
 * 用于表示一个时间区间
 * @param startTime
 * @param endTime
 */
public record TimeRange(LocalTime startTime, LocalTime endTime) {
    public TimeRange {
        Objects.requireNonNull(startTime, "开始时间不能为空");
        Objects.requireNonNull(endTime, "结束时间不能为空");

        if (!startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("开始时间:{" + startTime + "} 不能晚于结束时间:{" + endTime + "}。");
        }
    }

    /**
     * 判断传入时刻是否在时间范围内
     * @param time LocalTime
     * @return boolean
     */
    public boolean contains(LocalTime time) {
        return time.isAfter(startTime) && time.isBefore(endTime);
    }

    /**
     * 判断传入时段是否在时间范围内
     * @param other TimeRange
     * @return boolean
     */
    public boolean contains(TimeRange other) {
        return contains(other.startTime) && contains(other.endTime);
    }

    /**
     * 判断传入时段是否与时间范围有重叠
     * @param other TimeRange
     * @return boolean
     */
    public boolean overlaps(TimeRange other) {
        return contains(other.startTime) || contains(other.endTime) || other.contains(startTime) || other.contains(endTime);
    }

    /**
     * 获取持续时间
     * @return Duration
     */
    public Duration duration() {
        return Duration.between(startTime, endTime);
    }

    public static TimeRange of(int startHour, int startMinute, int endHour, int endMinute) {
        return of(LocalTime.of(startHour, startMinute), LocalTime.of(endHour, endMinute));
    }

    public static TimeRange of(LocalTime startTime, LocalTime endTime) {
        return new TimeRange(startTime, endTime);
    }

    public static TimeRange Parse(String range) {
        String[] parts = range.split("-");
        if (parts.length != 2) {
            throw new IllegalArgumentException("时间范围格式不正确，应为 HH:mm-HH:mm");
        }
        LocalTime startTime = LocalTime.parse(parts[0]);
        LocalTime endTime = LocalTime.parse(parts[1]);
        return new TimeRange(startTime, endTime);
    }

    @Override
    public String toString() {
        return startTime + "-" + endTime;
    }
}

package com.arclearn.calendarhelper.core.domain.user.vo.userPreference;

import com.arclearn.calendarhelper.core.domain.common.vo.TimeRange;
import lombok.Getter;

import java.time.*;
import java.util.*;

@Getter
public final class WorkingSchedule {

    private final TimeRange workingHours;

    private final Set<DayOfWeek> workingDays;

    private final String timeZone;

    private final boolean flexibleHoursEnabled;

    private final TimeRange flexibleTimeRange;

    private WorkingSchedule(TimeRange workingHours,
                            Set<DayOfWeek> workingDays,
                            String timeZone,
                            boolean flexibleHoursEnabled,
                            TimeRange flexibleTimeRange) {
        this.workingHours = Objects.requireNonNull(workingHours, "偏好工作时间不能为空");
        this.workingDays = Set.copyOf(Objects.requireNonNull(workingDays, "偏好工作日不能为空"));
        this.timeZone = validateTimeZone(timeZone);
        this.flexibleHoursEnabled = flexibleHoursEnabled;
        this.flexibleTimeRange = flexibleHoursEnabled ?
                Objects.requireNonNull(flexibleTimeRange, "偏好弹性工作时间不能为空") : null;
        validate();
    }

    private String validateTimeZone(String timeZone) {
        if (timeZone == null || timeZone.trim().isEmpty()) {
            return "UTC";
        }
        try {
            ZoneId ignored = ZoneId.of(timeZone);
            return timeZone;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid time zone: " + timeZone, e);
        }
    }

    private void validate() {
        // 工作日不能为空
        if (workingDays.isEmpty()) {
            throw new IllegalArgumentException("工作日不能为空");
        }


//        if (flexibleHoursEnabled && flexibleTimeRange != null) {
//            if (!workingHours.contains(flexibleTimeRange)) {
//                throw new IllegalArgumentException("偏好弹性工作时间必须在偏好工作时间范围内");
//            }
//        }

        if (!ZoneId.getAvailableZoneIds().contains(timeZone)) {
            throw new IllegalArgumentException("未知时区:" + timeZone);
        }
    }

    /**
     * 创建默认工作时间安排
     * @return WorkingSchedule
     */
    public static WorkingSchedule createDefault() {
        return new WorkingSchedule(
                new TimeRange(LocalTime.of(9,0), LocalTime.of(17,0)),
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
                "UTC",
                false,
                null);
    }

    /**
     * 创建标准工作时间安排
     * @param workingHours 工作时间段
     * @param workingDays 工作日
     * @param timeZone 时区
     * @return WorkingSchedule
     */
    public static WorkingSchedule createStandard(TimeRange workingHours,
                                                 Set<DayOfWeek> workingDays,
                                                 String timeZone) {
        return new WorkingSchedule(workingHours, workingDays, timeZone, false, null);
    }

    /**
     * 创建弹性工作时间安排
     * @param workingHours 工作时间段
     * @param workingDays 工作日
     * @param timeZone 时区
     * @param flexibleTimeRange 弹性时间段
     * @return WorkingSchedule
     */
    public static WorkingSchedule createFlexible(TimeRange workingHours,
                                                 Set<DayOfWeek> workingDays,
                                                 String timeZone,
                                                 TimeRange flexibleTimeRange) {
        return new WorkingSchedule(workingHours, workingDays, timeZone, true, flexibleTimeRange);
    }

    // ============ 更新方法（返回新实例） ============
    public WorkingSchedule withWorkingHours(TimeRange newHours) {
        return new WorkingSchedule(
                newHours,
                this.workingDays,
                this.timeZone,
                this.flexibleHoursEnabled,
                this.flexibleTimeRange
        );
    }

    public WorkingSchedule withWorkingDays(Set<DayOfWeek> newDays) {
        return new WorkingSchedule(
                this.workingHours,
                newDays,
                this.timeZone,
                this.flexibleHoursEnabled,
                this.flexibleTimeRange
        );
    }

    public WorkingSchedule withTimeZone(String newTimeZone) {
        return new WorkingSchedule(
                this.workingHours,
                this.workingDays,
                newTimeZone,
                this.flexibleHoursEnabled,
                this.flexibleTimeRange
        );
    }

    public WorkingSchedule withFlexibleHours(TimeRange newFlexibleRange) {
        return new WorkingSchedule(
                this.workingHours,
                this.workingDays,
                this.timeZone,
                true,
                newFlexibleRange
        );
    }

    public WorkingSchedule withoutFlexibleHours() {
        return new WorkingSchedule(
                this.workingHours,
                this.workingDays,
                this.timeZone,
                false,
                null
        );
    }

    // ============ 业务方法 ============
    public boolean isWorkingDay(DayOfWeek day) {
        return workingDays.contains(day);
    }

    public boolean isWorkingHour(LocalTime time) {
        return workingHours.contains(time);
    }

    public boolean isWithinWorkingHours(TimeRange timeRange) {
        return workingHours.contains(timeRange);
    }

    public boolean isWithinFlexibleHours(LocalTime time) {
        return flexibleHoursEnabled && flexibleTimeRange.contains(time);
    }

    public boolean isAvailableAt (LocalDateTime dateTime) {
        ZonedDateTime zonedDateTime = dateTime.atZone(ZoneId.of(timeZone));
        DayOfWeek dayOfWeek = zonedDateTime.getDayOfWeek();
        LocalTime time = zonedDateTime.toLocalTime();

        if (!isWorkingDay(dayOfWeek)) {
            return false;
        }

        if (flexibleHoursEnabled) {
            return isWithinFlexibleHours(time) || isWorkingHour(time);
        } else {
            return isWorkingHour(time);
        }
    }

    /**
     * 获取可用时间段  可能会出现重叠
     * @return List<TimeRange>
     */
    public List<TimeRange> getAvailableTimeSlots() {
        List<TimeRange> slots = new ArrayList<>();
        if (flexibleHoursEnabled) {
            slots.add(flexibleTimeRange);
        }
        slots.add(workingHours);
        return slots;
    }

    /**
     * 检查时间段是否在工作时间内
     */
    public boolean isTimeRangeAvailable(TimeRange timeRange) {
        if (flexibleHoursEnabled) {
            return flexibleTimeRange.contains(timeRange) || workingHours.contains(timeRange);
        } else {
            return workingHours.contains(timeRange);
        }
    }

    public Set<DayOfWeek> getWorkingDays() {
        return Set.copyOf(workingDays);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        WorkingSchedule that = (WorkingSchedule) o;
        return Objects.equals(workingHours, that.workingHours) &&
                Objects.equals(workingDays, that.workingDays) &&
                Objects.equals(timeZone, that.timeZone) &&
                flexibleHoursEnabled == that.flexibleHoursEnabled &&
                Objects.equals(flexibleTimeRange, that.flexibleTimeRange);
    }

    @Override
    public int hashCode() {
        return Objects.hash(workingHours, workingDays, timeZone, flexibleHoursEnabled, flexibleTimeRange);
    }

    @Override
    public String toString() {
        return "WorkingSchedule{" +
                "workingHours=" + workingHours +
                ", workingDays=" + workingDays +
                ", timeZone='" + timeZone + '\'' +
                ", flexibleHoursEnabled=" + flexibleHoursEnabled +
                ", flexibleTimeRange=" + flexibleTimeRange +
                '}';
    }
}

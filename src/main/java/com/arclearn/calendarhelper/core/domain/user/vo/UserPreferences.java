package com.arclearn.calendarhelper.core.domain.user.vo;

import com.arclearn.calendarhelper.core.domain.user.vo.userPreference.LocaleSettings;
import com.arclearn.calendarhelper.core.domain.user.vo.userPreference.MeetingSettings;
import com.arclearn.calendarhelper.core.domain.user.vo.userPreference.PreferenceChanges;
import com.arclearn.calendarhelper.core.domain.user.vo.userPreference.WorkingSchedule;

import lombok.Getter;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * 用户画像
 */
@Getter
public final class UserPreferences {
    private final WorkingSchedule workingSchedule;
    private final LocaleSettings localeSettings;
    private final MeetingSettings meetingSettings;
    private final Map<String, String> customSettings;

    private UserPreferences(WorkingSchedule workingSchedule,
                            LocaleSettings localeSettings,
                            MeetingSettings meetingSettings,
                            Map<String, String> customSettings) {
        this.workingSchedule = workingSchedule;
        this.localeSettings = localeSettings;
        this.meetingSettings = meetingSettings;
        this.customSettings = Map.copyOf(customSettings);
    }

    /**
     * 工厂方法 创建默认偏好
     * @return UserPreferences
     */
    public static UserPreferences createDefault() {
        WorkingSchedule defaultSchedule = WorkingSchedule.createDefault();
        LocaleSettings defaultLocaleSettings = LocaleSettings.createDefault();
        MeetingSettings defaultMeetingSettings = MeetingSettings.createDefault();

        return new UserPreferences(
                defaultSchedule,
                defaultLocaleSettings,
                defaultMeetingSettings,
                Map.of()
        );
    }

    /**
     * 基于已有偏好创建新实例
     * @param existing UserPreferences
     * @param workingSchedule WorkingSchedule
     * @param localeSettings LocaleSettings
     * @param meetingSettings MeetingSettings
     * @param customSettings Map<String, String>
     * @return
     */
    public static UserPreferences createExisting(UserPreferences existing,
                                                 WorkingSchedule workingSchedule,
                                                 LocaleSettings localeSettings,
                                                 MeetingSettings meetingSettings,
                                                 Map<String, String> customSettings) {
        return new UserPreferences(
                workingSchedule != null ? workingSchedule : existing.workingSchedule,
                localeSettings != null ? localeSettings : existing.localeSettings,
                meetingSettings != null ? meetingSettings : existing.meetingSettings,
                customSettings != null ? customSettings : existing.customSettings
        );
    }

    public UserPreferences withWokingSchedule(WorkingSchedule workingSchedule) {
        return createExisting(this, workingSchedule, null, null, null);
    }

    public UserPreferences withLocaleSettings(LocaleSettings localeSettings) {
        return createExisting(this, null, localeSettings, null, null);
    }

    public UserPreferences withMeetingSettings(MeetingSettings meetingSettings) {
        return createExisting(this, null, null, meetingSettings, null);
    }

    public UserPreferences withCustomSettings(Map<String, String> customSettings) {
        return createExisting(this, null, null, null, customSettings);
    }

    public UserPreferences withCustomSetting(String key, String value) {
        return createExisting(this, null, null, null, Map.of(key, value));
    }

    public UserPreferences removeCustomSetting(String key) {
        if (!this.customSettings.containsKey(key)) {
            return this;
        }

        Map<String, String> newCustomSettings = new HashMap<>(this.customSettings);
        newCustomSettings.remove(key);
        return createExisting(this, null, null, null, newCustomSettings);
    }

    /**
     * 应用多个变更
     * @param changes
     * @return
     */
    public UserPreferences applyChanges(PreferenceChanges changes) {
        UserPreferences current = this;
        if (changes.getWorkingSchedule().isPresent()) {
            current = current.withWokingSchedule(changes.getWorkingSchedule().get());
        }
        if (changes.getLocaleSettings().isPresent()) {
            current = current.withLocaleSettings(changes.getLocaleSettings().get());
        }
        if (changes.getMeetingSettings().isPresent()) {
            current = current.withMeetingSettings(changes.getMeetingSettings().get());
        }
        if (changes.getCustomSettingUpdates().isEmpty()) {
            Map<String, String> updated = new HashMap<>(current.customSettings);
            updated.putAll(changes.getCustomSettingUpdates());
            current = current.withCustomSettings(updated);
        }
        return current;
    }

    /**
     * 判断传入时刻是否在用户偏好时间
     * @param dateTime LocalDateTime
     * @return boolean
     */
    public boolean isAvailableAt(LocalDateTime dateTime) {
        DayOfWeek dayOfWeek = dateTime.getDayOfWeek();
        LocalTime time = dateTime.toLocalTime();

        return workingSchedule.isWorkingDay(dayOfWeek) && workingSchedule.isWorkingHour(time);
    }

    public boolean hasCustomSetting(String key) {
        return customSettings.containsKey(key);
    }

    public Optional<String> getCustomSetting(String key) {
        return Optional.ofNullable(customSettings.get(key));
    }

    /**
     * 返回不更改的视图
     * @return Map<String, String>
     */
    public Map<String, String> getAllCustomSettings() {
        return Collections.unmodifiableMap(customSettings);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        UserPreferences that = (UserPreferences) o;
        return Objects.equals(workingSchedule, that.workingSchedule) &&
                Objects.equals(localeSettings, that.localeSettings) &&
                Objects.equals(meetingSettings, that.meetingSettings) &&
                Objects.equals(customSettings, that.customSettings);
    }

    @Override
    public int hashCode() {
        return Objects.hash(workingSchedule, localeSettings, meetingSettings, customSettings);
    }

    @Override
    public String toString() {
        return "UserPreferences{" +
                "workingSchedule=" + workingSchedule +
                ", localeSettings=" + localeSettings +
                ", meetingSettings=" + meetingSettings +
                ", customSettings=" + customSettings +
                '}';
    }

}

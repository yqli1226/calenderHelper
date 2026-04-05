package com.arclearn.calendarhelper.core.domain.user.vo.userPreference;

import lombok.Getter;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 用户偏好变更
 */
@Getter
public final class PreferenceChanges {
    private final Optional<WorkingSchedule> workingSchedule;
    private final Optional<LocaleSettings> localeSettings;
    private final Optional<MeetingSettings> meetingSettings;
    private final Map<String, String> customSettingUpdates;

    private PreferenceChanges(Optional<WorkingSchedule> workingSchedule,
                              Optional<LocaleSettings> localeSettings,
                              Optional<MeetingSettings> meetingSettings,
                              Map<String, String> customSettingUpdates) {
        this.workingSchedule = workingSchedule;
        this.localeSettings = localeSettings;
        this.meetingSettings = meetingSettings;
        this.customSettingUpdates = Map.copyOf(customSettingUpdates);
    }

    public static PreferenceChanges empty() {
        return new PreferenceChanges(Optional.empty(), Optional.empty(), Optional.empty(), Map.of());
    }


    public static class Builder {
        private WorkingSchedule workingSchedule;
        private LocaleSettings localeSettings;
        private MeetingSettings meetingSettings;
        private final Map<String, String> customSettingsUpdates = new HashMap<>();

        public Builder withWorkingSchedule(WorkingSchedule workingSchedule) {
            this.workingSchedule = workingSchedule;
            return this;
        }

        public Builder withLocaleSettings(LocaleSettings localeSettings) {
            this.localeSettings = localeSettings;
            return this;
        }

        public Builder withMeetingPreferences(MeetingSettings meetingSettings) {
            this.meetingSettings = meetingSettings;
            return this;
        }

        public Builder addCustomSetting(String key, String value) {
            this.customSettingsUpdates.put(key, value);
            return this;
        }

        public PreferenceChanges build() {
            return new PreferenceChanges(
                    Optional.ofNullable(workingSchedule),
                    Optional.ofNullable(localeSettings),
                    Optional.ofNullable(meetingSettings),
                    customSettingsUpdates);
        }
    }
}


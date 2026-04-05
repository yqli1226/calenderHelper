package com.arclearn.calendarhelper.core.domain.user.vo.userPreference;

import com.arclearn.calendarhelper.common.enmu.MeetingType;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * 值对象：会议偏好设置
 */
public final class MeetingSettings {
    // 偏好的会议类型
    private final Set<MeetingType> preferredTypes;
    // 最小提前通知时间
    private final Duration minAdvanceNotice;
    // 会议时长偏好
    private final Duration preferredDuration;
    // 最大会议时长
    private final Duration maxMeetingDuration;
    // 是否接受背靠背会议
    private final boolean allowBackToBackMeetings;
    // 会议间最小间隔
    private final Duration minGapBetweenMeetings;
    // 自动拒绝冲突会议
    private final boolean autoDeclineConflicts;
    // 是否需要视频
    private final boolean requireVideo;
    // 是否需要音频
    private final boolean requireAudio;
    // 偏好会议室
    private final String preferredLocation;
    // 自动接受会议邀请
    private final boolean autoAcceptInvitations;
    
    // 私有构造函数
    private MeetingSettings(Set<MeetingType> preferredTypes,
                            Duration minAdvanceNotice,
                            Duration preferredDuration,
                            Duration maxMeetingDuration,
                            boolean allowBackToBackMeetings,
                            Duration minGapBetweenMeetings,
                            boolean autoDeclineConflicts,
                            boolean requireVideo,
                            boolean requireAudio,
                            String preferredLocation,
                            boolean autoAcceptInvitations) {
        this.preferredTypes = Set.copyOf(Objects.requireNonNull(preferredTypes));
        this.minAdvanceNotice = Objects.requireNonNull(minAdvanceNotice);
        this.preferredDuration = Objects.requireNonNull(preferredDuration);
        this.maxMeetingDuration = Objects.requireNonNull(maxMeetingDuration);
        this.allowBackToBackMeetings = allowBackToBackMeetings;
        this.minGapBetweenMeetings = Objects.requireNonNull(minGapBetweenMeetings);
        this.autoDeclineConflicts = autoDeclineConflicts;
        this.requireVideo = requireVideo;
        this.requireAudio = requireAudio;
        this.preferredLocation = preferredLocation;
        this.autoAcceptInvitations = autoAcceptInvitations;
        
        validate();
    }
    
    private void validate() {
        if (minAdvanceNotice.isNegative()) {
            throw new IllegalArgumentException("Min advance notice cannot be negative");
        }
        if (preferredDuration.isNegative() || preferredDuration.isZero()) {
            throw new IllegalArgumentException("Preferred duration must be positive");
        }
        if (maxMeetingDuration.isNegative() || maxMeetingDuration.isZero()) {
            throw new IllegalArgumentException("Max meeting duration must be positive");
        }
        if (preferredDuration.compareTo(maxMeetingDuration) > 0) {
            throw new IllegalArgumentException(
                "Preferred duration cannot exceed max meeting duration");
        }
        if (minGapBetweenMeetings.isNegative()) {
            throw new IllegalArgumentException("Min gap between meetings cannot be negative");
        }
        if (!requireVideo && !requireAudio) {
            throw new IllegalArgumentException("At least one of video or audio must be required");
        }
    }
    
    // ============ 工厂方法 ============
    
    public static MeetingSettings createDefault() {
        return new MeetingSettings(
            Set.of(MeetingType.ONE_ON_ONE, MeetingType.TEAM_MEETING),
            Duration.ofHours(1),      // 1小时提前通知
            Duration.ofMinutes(30),   // 偏好30分钟会议
            Duration.ofHours(2),      // 最大2小时
            true,                     // 允许背靠背会议
            Duration.ofMinutes(15),   // 会议间15分钟间隔
            false,                    // 不自动拒绝冲突
            true,                     // 需要视频
            true,                     // 需要音频
            null,                     // 无偏好会议室
            false                     // 不自动接受邀请
        );
    }
    
    public static MeetingSettings forExecutive() {
        return new MeetingSettings(
            Set.of(MeetingType.ONE_ON_ONE, MeetingType.CLIENT_MEETING),
            Duration.ofHours(24),     // 24小时提前通知
            Duration.ofMinutes(60),   // 偏好1小时会议
            Duration.ofHours(4),      // 最大4小时
            false,                    // 不允许背靠背会议
            Duration.ofMinutes(30),   // 会议间30分钟间隔
            true,                     // 自动拒绝冲突
            true,                     // 需要视频
            true,                     // 需要音频
            "Executive Conference Room", // 偏好会议室
            false                     // 不自动接受邀请
        );
    }
    
    public static MeetingSettings forRemoteWorker() {
        return new MeetingSettings(
            Set.of(MeetingType.VIDEO_CONFERENCE, MeetingType.TEAM_MEETING),
            Duration.ofMinutes(30),   // 30分钟提前通知
            Duration.ofMinutes(45),   // 偏好45分钟会议
            Duration.ofHours(1),      // 最大1小时
            true,                     // 允许背靠背会议
            Duration.ofMinutes(5),    // 会议间5分钟间隔
            false,                    // 不自动拒绝冲突
            true,                     // 需要视频
            true,                     // 需要音频
            null,                     // 无偏好会议室
            true                      // 自动接受邀请
        );
    }
    
    // ============ 更新方法 ============
    
    public MeetingSettings withPreferredTypes(Set<MeetingType> newTypes) {
        return new MeetingSettings(
            newTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            this.requireVideo,
            this.requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings addPreferredType(MeetingType type) {
        Set<MeetingType> newTypes = new HashSet<>(this.preferredTypes);
        newTypes.add(type);
        return withPreferredTypes(newTypes);
    }
    
    public MeetingSettings removePreferredType(MeetingType type) {
        Set<MeetingType> newTypes = new HashSet<>(this.preferredTypes);
        newTypes.remove(type);
        return withPreferredTypes(newTypes);
    }
    
    public MeetingSettings withMinAdvanceNotice(Duration newNotice) {
        return new MeetingSettings(
            this.preferredTypes,
            newNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            this.requireVideo,
            this.requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withPreferredDuration(Duration newDuration) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            newDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            this.requireVideo,
            this.requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withMaxMeetingDuration(Duration newMaxDuration) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            newMaxDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            this.requireVideo,
            this.requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withAllowBackToBackMeetings(boolean allow) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            allow,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            this.requireVideo,
            this.requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withMinGapBetweenMeetings(Duration newGap) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            newGap,
            this.autoDeclineConflicts,
            this.requireVideo,
            this.requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withAutoDeclineConflicts(boolean autoDecline) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            autoDecline,
            this.requireVideo,
            this.requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withVideoRequired(boolean requireVideo) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            requireVideo,
            this.requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withAudioRequired(boolean requireAudio) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            this.requireVideo,
            requireAudio,
            this.preferredLocation,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withPreferredLocation(String location) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            this.requireVideo,
            this.requireAudio,
            location,
            this.autoAcceptInvitations
        );
    }
    
    public MeetingSettings withAutoAcceptInvitations(boolean autoAccept) {
        return new MeetingSettings(
            this.preferredTypes,
            this.minAdvanceNotice,
            this.preferredDuration,
            this.maxMeetingDuration,
            this.allowBackToBackMeetings,
            this.minGapBetweenMeetings,
            this.autoDeclineConflicts,
            this.requireVideo,
            this.requireAudio,
            this.preferredLocation,
            autoAccept
        );
    }
    
    // ============ 业务方法 ============
    
    public boolean isMeetingTypePreferred(MeetingType type) {
        return preferredTypes.contains(type);
    }
    
    public boolean canAcceptMeeting(LocalDateTime startTime, Duration duration) {
        // 检查是否满足提前通知要求
        Duration notice = Duration.between(LocalDateTime.now(), startTime);
        if (notice.compareTo(minAdvanceNotice) < 0) {
            return false;
        }
        
        // 检查是否超过最大时长
        if (duration.compareTo(maxMeetingDuration) > 0) {
            return false;
        }
        
        return true;
    }
    
    public boolean requiresVideo() {
        return requireVideo;
    }
    
    public boolean requiresAudio() {
        return requireAudio;
    }
    
    public boolean isAutoAcceptEnabled() {
        return autoAcceptInvitations;
    }
    
    // ============ Getters ============
    
    public Set<MeetingType> getPreferredTypes() {
        return Set.copyOf(preferredTypes); // 不可变副本
    }
    
    public Duration getMinAdvanceNotice() { return minAdvanceNotice; }
    public Duration getPreferredDuration() { return preferredDuration; }
    public Duration getMaxMeetingDuration() { return maxMeetingDuration; }
    public boolean isAllowBackToBackMeetings() { return allowBackToBackMeetings; }
    public Duration getMinGapBetweenMeetings() { return minGapBetweenMeetings; }
    public boolean isAutoDeclineConflicts() { return autoDeclineConflicts; }
    public boolean isRequireVideo() { return requireVideo; }
    public boolean isRequireAudio() { return requireAudio; }
    public String getPreferredLocation() { return preferredLocation; }
    public boolean isAutoAcceptInvitations() { return autoAcceptInvitations; }
    
    // ============ 值对象相等性 ============
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        
        MeetingSettings that = (MeetingSettings) o;
        return allowBackToBackMeetings == that.allowBackToBackMeetings &&
               autoDeclineConflicts == that.autoDeclineConflicts &&
               requireVideo == that.requireVideo &&
               requireAudio == that.requireAudio &&
               autoAcceptInvitations == that.autoAcceptInvitations &&
               Objects.equals(preferredTypes, that.preferredTypes) &&
               Objects.equals(minAdvanceNotice, that.minAdvanceNotice) &&
               Objects.equals(preferredDuration, that.preferredDuration) &&
               Objects.equals(maxMeetingDuration, that.maxMeetingDuration) &&
               Objects.equals(minGapBetweenMeetings, that.minGapBetweenMeetings) &&
               Objects.equals(preferredLocation, that.preferredLocation);
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(preferredTypes, minAdvanceNotice, preferredDuration,
                          maxMeetingDuration, allowBackToBackMeetings,
                          minGapBetweenMeetings, autoDeclineConflicts,
                          requireVideo, requireAudio, preferredLocation,
                          autoAcceptInvitations);
    }
    
    @Override
    public String toString() {
        return "MeetingPreferences{" +
               "preferredTypes=" + preferredTypes +
               ", minAdvanceNotice=" + minAdvanceNotice +
               ", preferredDuration=" + preferredDuration +
               ", maxMeetingDuration=" + maxMeetingDuration +
               ", allowBackToBackMeetings=" + allowBackToBackMeetings +
               ", minGapBetweenMeetings=" + minGapBetweenMeetings +
               ", autoDeclineConflicts=" + autoDeclineConflicts +
               ", requireVideo=" + requireVideo +
               ", requireAudio=" + requireAudio +
               ", preferredLocation='" + preferredLocation + '\'' +
               ", autoAcceptInvitations=" + autoAcceptInvitations +
               '}';
    }
}
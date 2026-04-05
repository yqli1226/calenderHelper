package com.arclearn.calendarhelper.core.domain.user.vo;

public record UserId(String value) {

    public UserId {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("UserId 不能为空");
        }
    }
}

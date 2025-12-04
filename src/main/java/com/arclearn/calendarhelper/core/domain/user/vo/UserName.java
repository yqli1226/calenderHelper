package com.arclearn.calendarhelper.core.domain.user.vo;


public record UserName (String value) {
    public UserName{
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("UserName 不能为空");
        }
    }

}

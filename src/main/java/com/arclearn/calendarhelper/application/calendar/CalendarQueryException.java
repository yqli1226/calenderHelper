package com.arclearn.calendarhelper.application.calendar;

/**
 * 飞书日历查询/写入失败，消息面向模型与用户可读，勿静默吞掉。
 */
public class CalendarQueryException extends RuntimeException {

    public CalendarQueryException(String message) {
        super(message);
    }

    public CalendarQueryException(String message, Throwable cause) {
        super(message, cause);
    }
}

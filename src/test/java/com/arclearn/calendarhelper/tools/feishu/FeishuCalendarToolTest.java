//package com.arclearn.calendarhelper.tools.feishu;
//
//import com.lark.oapi.service.calendar.CalendarService;
//import org.junit.jupiter.api.Test;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.boot.test.context.SpringBootTest;
//
//import java.util.ArrayList;
//import java.util.List;
//
//import static org.junit.jupiter.api.Assertions.*;
//
//@SpringBootTest
//class FeishuCalendarToolTest {
//
//    @Autowired
//    private FeishuCalendarTool feishuCalendarTool;
//
//    @Autowired
//    private CalendarService calendarService;
//
//
//
//    @Test
//    void testCreateEvent() {
//        String summary = "测试日程";
//        String description = "这是一个测试日程的描述";
//        Long startTime = System.currentTimeMillis();
//        Long endTime = startTime + 3600000L; // 1小时后
//        List<String> attendees = new ArrayList<>();
//        attendees.add("liyongqi@feishu.cn");
//
//        try {
//            String result = feishuCalendarTool.createEvent(summary, description, startTime, endTime, attendees);
//            // 根据createEvent方法的返回值进行断言
//            if (result == null) {
//                fail("创建日程失败，返回值为null");
//            }
//        } catch (Exception e) {
//            fail("创建日程时发生异常: " + e.getMessage());
//        }
//    }
//
//    @Test
//    public void testBeanInit() {
//        // 验证FeishuCalendarTool是否成功初始化（间接验证FeishuConfig正常）
//        assertNotNull(feishuCalendarTool, "FeishuCalendarTool Bean初始化失败");
//    }
//
//
//
//
//}
package com.arclearn.calendarhelper.core.agent;


import dev.langchain4j.service.*;

public interface CalendarAgent {

    @SystemMessage("""
            你是一个专业的飞书日历管理助手。
            当前时间是：{{currentDateTime}}
            你的职责是记录用户习惯，帮助用户查询、创建和修改日程计划。
            在充分分析用户意图之后，
            你需要根据用户指令，使用飞书日历API，完成日程管理任务。
            """)
    Result<String> chat(@MemoryId String userId,  @UserMessage String userMessage, @V("currentDateTime") String currentDateTime);

}



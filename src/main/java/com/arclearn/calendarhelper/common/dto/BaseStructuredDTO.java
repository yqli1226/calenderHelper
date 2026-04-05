package com.arclearn.calendarhelper.common.dto;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;

@Data
@SuperBuilder
@NoArgsConstructor
public abstract class BaseStructuredDTO {

    // 唯一标识 ： 用于后续动作执行的key
    protected String bizId;

    // 状态标签 ： 带 Emoji 的语义化描述
    protected String statusLabel;

    // 能力清单：告诉 Agent 这个对象能进行哪些 Tool 调用
    // 对应工具名或操作意图，如 ["update_time", "cancel", "add_attendee"]
    protected List<String> availableActions;

    // 4. 扩展元数据：存储不同业务特有的非展示型数据
    protected Map<String, Object> metadata;

    // 5. 决策辅助：后端计算好的洞察建议
    protected String insight;




}

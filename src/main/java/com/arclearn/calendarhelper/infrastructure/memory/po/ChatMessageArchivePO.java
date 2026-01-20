package com.arclearn.calendarhelper.infrastructure.memory.po;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("chat_message_archive")
public class ChatMessageArchivePO {

    // 飞书的OpenId , 手动输入而非自增
    @TableId
    private String sessionId;

    // 存储messages序列化后的JSON字串
    @TableField("content")
    private String content;

    // 记录最后一次更新时间
    @TableField("update_time")
    private LocalDateTime updateTime;

}

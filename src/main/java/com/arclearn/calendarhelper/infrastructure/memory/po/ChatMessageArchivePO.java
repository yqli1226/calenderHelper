package com.arclearn.calendarhelper.infrastructure.memory.po;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 与表 {@code chat_message_archive} 对应；建表脚本见 {@code src/main/resources/sql/chat_message_archive.sql}。
 * <p>
 * 写入路径：MQ 消费者 {@link com.arclearn.calendarhelper.infrastructure.agentmemory.ChatMemoryArchiveListener}。
 */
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

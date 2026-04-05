package com.arclearn.calendarhelper.infrastructure.memory.mapper;

import com.arclearn.calendarhelper.infrastructure.memory.po.ChatMessageArchivePO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ChatMessageArchiveMapper extends BaseMapper<ChatMessageArchivePO> {
}

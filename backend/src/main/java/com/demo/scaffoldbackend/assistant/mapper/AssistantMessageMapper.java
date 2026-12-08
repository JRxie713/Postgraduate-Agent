package com.demo.scaffoldbackend.assistant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.demo.scaffoldbackend.assistant.entity.AssistantMessage;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AssistantMessageMapper extends BaseMapper<AssistantMessage> {}

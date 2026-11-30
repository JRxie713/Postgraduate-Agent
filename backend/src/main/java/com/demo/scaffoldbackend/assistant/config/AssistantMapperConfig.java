package com.demo.scaffoldbackend.assistant.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * 助教模块独立 Mapper 扫描配置。
 * 主项目的 MybatisPlusConfig 仅扫描旧的 mapper 包，因此本模块自行注册。
 */
@Configuration
@MapperScan("com.demo.scaffoldbackend.assistant.mapper")
public class AssistantMapperConfig {
}

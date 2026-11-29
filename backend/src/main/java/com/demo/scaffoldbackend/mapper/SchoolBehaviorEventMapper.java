package com.demo.scaffoldbackend.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolBehaviorEventRecord;

/**
 * 院校行为埋点明细 Mapper（第 5 组）
 *
 * <p>放在统一的 mapper 包下，才能被 MybatisPlusConfig 的 @MapperScan 扫描到。</p>
 */
public interface SchoolBehaviorEventMapper extends BaseMapper<SchoolBehaviorEventRecord> {
}

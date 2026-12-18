package com.demo.scaffoldbackend.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolDlqRecord;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * 死信事件 Mapper（第 5 组）
 *
 * <p>放在统一 mapper 包下，与 {@link SchoolBehaviorEventMapper} 一起被 @MapperScan 扫描。</p>
 */
public interface SchoolDlqMapper extends BaseMapper<SchoolDlqRecord> {

    /**
     * 幂等插入：event_id 唯一索引冲突时忽略该行，避免同一死信被重复落库。
     */
    @Insert("INSERT IGNORE INTO school_dlq_event " +
            "(event_id, user_id, event_type, school_name, payload, error, retry_count, " +
            "replayed, failed_at, create_time) VALUES " +
            "(#{eventId}, #{userId}, #{eventType}, #{schoolName}, #{payload}, #{error}, " +
            "#{retryCount}, #{replayed}, #{failedAt}, #{createTime})")
    int insertIgnore(@Param("record") SchoolDlqRecord record);
}

package com.demo.scaffoldbackend.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolBehaviorEventRecord;
import com.demo.scaffoldbackend.schoolanalytics.vo.HistoryViewVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 院校行为埋点明细 Mapper（第 5 组）
 *
 * <p>放在统一的 mapper 包下，才能被 MybatisPlusConfig 的 @MapperScan 扫描到。</p>
 */
public interface SchoolBehaviorEventMapper extends BaseMapper<SchoolBehaviorEventRecord> {

    /**
     * 幂等插入：event_id 唯一索引冲突时忽略该行。
     *
     * <p>返回值 1 表示新事件，0 表示已处理过的重复事件（Kafka 重放）。
     * 用 INSERT IGNORE 而不是先查后插，避免并发下的检查-插入竞态。</p>
     */
    @Insert("INSERT IGNORE INTO school_behavior_event " +
            "(event_id, user_id, event_type, school_name, major_name, region, page, source, " +
            "duration_ms, extra, event_time, create_time) VALUES " +
            "(#{eventId}, #{userId}, #{eventType}, #{schoolName}, #{majorName}, #{region}, #{page}, " +
            "#{source}, #{durationMs}, #{extra}, #{eventTime}, #{createTime})")
    int insertIgnore(SchoolBehaviorEventRecord record);

    /**
     * 当前用户的历史浏览记录：VIEW 事件按院校去重，取最近一次浏览时间与累计次数。
     */
    @Select("SELECT school_name AS schoolName, MAX(event_time) AS lastViewTime, COUNT(*) AS views " +
            "FROM school_behavior_event " +
            "WHERE user_id = #{userId} AND event_type = 'VIEW' " +
            "AND school_name IS NOT NULL AND school_name <> '' " +
            "GROUP BY school_name ORDER BY lastViewTime DESC LIMIT #{limit}")
    List<HistoryViewVO> selectRecentViews(@Param("userId") Integer userId, @Param("limit") int limit);
}

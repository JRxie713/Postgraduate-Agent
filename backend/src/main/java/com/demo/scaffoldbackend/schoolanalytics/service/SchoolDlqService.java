package com.demo.scaffoldbackend.schoolanalytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.mapper.SchoolDlqMapper;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolDlqRecord;
import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorProducer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 死信事件服务（第 5 组）
 *
 * <p>职责：把死信主题里的坏消息持久化到 {@code school_dlq_event}，提供查询与补偿重放。
 * 重放不是重新走聚合窗口，而是把原始事件 JSON 原样投回主主题，由主链路按 event_id
 * 幂等消费——即使这条消息曾经落过库，重复事件也只会被跳过，不会把热度累加两次。</p>
 */
@Service
public class SchoolDlqService {

    private static final Logger log = LoggerFactory.getLogger(SchoolDlqService.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final SchoolDlqMapper dlqMapper;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public SchoolDlqService(SchoolDlqMapper dlqMapper,
                            KafkaTemplate<String, String> kafkaTemplate) {
        this.dlqMapper = dlqMapper;
        this.kafkaTemplate = kafkaTemplate;
    }

    /** 持久化一条死信记录，event_id 唯一索引保证重复消费不会重复入库 */
    public void save(SchoolDlqRecord record) {
        dlqMapper.insertIgnore(record);
    }

    /** 死信列表，按进入死信的时间倒序 */
    public List<SchoolDlqRecord> list(int limit) {
        int size = Math.max(1, Math.min(limit, 50));
        return dlqMapper.selectList(new LambdaQueryWrapper<SchoolDlqRecord>()
                .orderByDesc(SchoolDlqRecord::getFailedAt)
                .last("LIMIT " + size));
    }

    /** 死信总数，供链路状态卡片展示 */
    public long count() {
        Long c = dlqMapper.selectCount(null);
        return c == null ? 0 : c;
    }

    /**
     * 把一条死信重新投回主主题做补偿重放。
     *
     * <p>原始载荷原样回送，分区键沿用院校名（为空时用用户 ID），与首次投递保持一致；
     * 主链路消费端按 event_id 幂等去重，因此重放安全。</p>
     */
    public SchoolDlqRecord replay(Long id) {
        SchoolDlqRecord record = dlqMapper.selectById(id);
        if (record == null) {
            throw new BusinessException(404, "死信记录不存在：" + id);
        }
        String key = record.getSchoolName() == null || record.getSchoolName().isBlank()
                ? "user-" + record.getUserId() : record.getSchoolName();
        try {
            kafkaTemplate.send(SchoolBehaviorProducer.TOPIC, key, record.getPayload());
        } catch (Exception e) {
            log.error("死信重放回主主题失败：id={}, eventId={}, 原因={}", id, record.getEventId(), e.getMessage());
            throw new BusinessException(500, "死信重放投递失败：" + e.getMessage());
        }
        record.setReplayed(1);
        dlqMapper.updateById(record);
        log.info("死信已补偿重放回主主题：id={}, eventId={}, type={}, school={}",
                id, record.getEventId(), record.getEventType(), record.getSchoolName());
        return record;
    }

    /** 死信消息里的 failedAt 是 epochMillis，统一转成本地时间入库 */
    public static LocalDateTime toLocalTime(Long epochMillis) {
        if (epochMillis == null || epochMillis <= 0) {
            return LocalDateTime.now(ZONE);
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZONE);
    }
}

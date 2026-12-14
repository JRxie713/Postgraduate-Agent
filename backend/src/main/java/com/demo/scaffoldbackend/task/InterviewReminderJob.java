package com.demo.scaffoldbackend.task;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.demo.scaffoldbackend.entity.InterviewReport;
import com.demo.scaffoldbackend.entity.InterviewSession;
import com.demo.scaffoldbackend.mapper.InterviewReportMapper;
import com.demo.scaffoldbackend.mapper.InterviewSessionMapper;
import com.demo.scaffoldbackend.service.InterviewService;
import lombok.extern.slf4j.Slf4j;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.quartz.QuartzJobBean;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 面试报告未读提醒定时任务（Quartz）
 *
 * <p>按 interview.reminder.cron 配置的节奏扫描 report_read=0 的报告，按用户聚合后写入 Redis。
 * 前端轮询 /api/interview/report-reminders 读取扫描结果并弹窗，
 * 因此提醒频率完全由 Quartz 的 Cron 决定（例如每分钟一次）。</p>
 */
@Slf4j
@DisallowConcurrentExecution
public class InterviewReminderJob extends QuartzJobBean {

    /** 扫描结果保留 48 小时，避免任务停摆后前端一直读到过期数据 */
    private static final Duration RESULT_TTL = Duration.ofHours(48);

    @Autowired
    private InterviewReportMapper reportMapper;

    @Autowired
    private InterviewSessionMapper sessionMapper;

    @Autowired
    private StringRedisTemplate redis;

    @Override
    protected void executeInternal(JobExecutionContext context) {
        List<InterviewReport> unread = reportMapper.selectList(Wrappers.<InterviewReport>lambdaQuery()
                .eq(InterviewReport::getReportRead, 0));

        // 每次扫描先清空上一次结果：用户读完后，下一次扫描自然不再出现
        redis.delete(InterviewService.UNREAD_REPORT_HASH);

        if (unread.isEmpty()) {
            markScanned();
            log.info("[面试提醒] 无未读面试报告，任务结束");
            return;
        }

        Map<Integer, List<Integer>> byUser = new LinkedHashMap<>();
        List<String> detail = new ArrayList<>();
        for (InterviewReport report : unread) {
            InterviewSession session = sessionMapper.selectById(report.getSessionId());
            if (session == null || session.getUserId() == null) {
                continue;
            }
            byUser.computeIfAbsent(session.getUserId(), k -> new ArrayList<>()).add(report.getSessionId());
            detail.add(String.format("sessionId=%d, userId=%d, major=%s, total=%s",
                    report.getSessionId(), session.getUserId(), session.getMajor(), report.getTotalScore()));
        }

        if (byUser.isEmpty()) {
            markScanned();
            log.info("[面试提醒] 未读报告 {} 份，但关联会话已不存在，任务结束", unread.size());
            return;
        }

        byUser.forEach((userId, sessionIds) -> redis.opsForHash().put(
                InterviewService.UNREAD_REPORT_HASH,
                String.valueOf(userId),
                sessionIds.stream().map(String::valueOf).collect(Collectors.joining(","))));
        redis.expire(InterviewService.UNREAD_REPORT_HASH, RESULT_TTL);
        markScanned();

        log.info("[面试提醒] 发现 {} 份未读面试报告，涉及 {} 名用户：{}",
                detail.size(), byUser.size(), String.join("; ", detail));
    }

    private void markScanned() {
        redis.opsForValue().set(InterviewService.UNREAD_REPORT_SCAN_KEY,
                LocalDateTime.now().toString(), RESULT_TTL);
    }
}

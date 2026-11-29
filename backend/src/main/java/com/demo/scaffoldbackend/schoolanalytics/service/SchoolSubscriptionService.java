package com.demo.scaffoldbackend.schoolanalytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.entity.PolicyNotice;
import com.demo.scaffoldbackend.mapper.PolicyNoticeMapper;
import com.demo.scaffoldbackend.mapper.SchoolSubscriptionMapper;
import com.demo.scaffoldbackend.schoolanalytics.dto.SubscriptionDTO;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolSubscription;
import com.demo.scaffoldbackend.schoolanalytics.vo.SubscriptionVO;
import com.demo.scaffoldbackend.vo.PolicyNoticeVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 政策查询与订阅
 *
 * <p>复用现有 policy_notice 表，不新建政策数据；订阅关系落在第 5 组自己的
 * school_subscription 表，支持按院校 / 地区 / 政策类型三种维度订阅。</p>
 */
@Service
public class SchoolSubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SchoolSubscriptionService.class);

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static final List<String> TYPES = Arrays.asList("SCHOOL", "REGION", "POLICY_TYPE");

    private final SchoolSubscriptionMapper subscriptionMapper;
    private final PolicyNoticeMapper policyNoticeMapper;

    public SchoolSubscriptionService(SchoolSubscriptionMapper subscriptionMapper,
                                     PolicyNoticeMapper policyNoticeMapper) {
        this.subscriptionMapper = subscriptionMapper;
        this.policyNoticeMapper = policyNoticeMapper;
    }

    /** 政策列表，可按类型过滤 */
    public List<PolicyNoticeVO> policies(String noticeType) {
        LambdaQueryWrapper<PolicyNotice> query = new LambdaQueryWrapper<PolicyNotice>()
                .orderByDesc(PolicyNotice::getEffectTime)
                .orderByDesc(PolicyNotice::getId);
        if (noticeType != null && !noticeType.isBlank()) {
            query.eq(PolicyNotice::getNoticeType, noticeType.trim());
        }
        List<PolicyNotice> notices = policyNoticeMapper.selectList(query);
        List<PolicyNoticeVO> list = new ArrayList<>();
        for (PolicyNotice notice : notices) {
            list.add(toVO(notice));
        }
        return list;
    }

    /** 当前用户的订阅列表 */
    public List<SubscriptionVO> list(Integer userId) {
        List<SchoolSubscription> rows = subscriptionMapper.selectList(
                new LambdaQueryWrapper<SchoolSubscription>()
                        .eq(SchoolSubscription::getUserId, userId)
                        .eq(SchoolSubscription::getEnabled, true)
                        .orderByDesc(SchoolSubscription::getId));
        List<SubscriptionVO> list = new ArrayList<>();
        for (SchoolSubscription row : rows) {
            list.add(toVO(row));
        }
        return list;
    }

    /** 新增或恢复订阅，同一目标重复订阅视为幂等 */
    public SubscriptionVO subscribe(SubscriptionDTO dto) {
        String type = dto.getSubscribeType().trim().toUpperCase();
        if (!TYPES.contains(type)) {
            throw new BusinessException(400, "订阅类型只能是 SCHOOL / REGION / POLICY_TYPE");
        }
        String targetKey = dto.getTargetKey().trim();
        String noticeType = dto.getNoticeType() == null ? "" : dto.getNoticeType().trim();

        SchoolSubscription existing = subscriptionMapper.selectOne(new LambdaQueryWrapper<SchoolSubscription>()
                .eq(SchoolSubscription::getUserId, dto.getUserId())
                .eq(SchoolSubscription::getSubscribeType, type)
                .eq(SchoolSubscription::getTargetKey, targetKey)
                .eq(SchoolSubscription::getNoticeType, noticeType));

        if (existing != null) {
            existing.setEnabled(true);
            existing.setUpdateTime(LocalDateTime.now(ZONE));
            subscriptionMapper.updateById(existing);
            return toVO(existing);
        }

        SchoolSubscription row = new SchoolSubscription();
        row.setUserId(dto.getUserId());
        row.setSubscribeType(type);
        row.setTargetKey(targetKey);
        row.setNoticeType(noticeType);
        row.setEnabled(true);
        row.setCreateTime(LocalDateTime.now(ZONE));
        row.setUpdateTime(LocalDateTime.now(ZONE));
        subscriptionMapper.insert(row);
        log.info("新增订阅：userId={}, type={}, target={}", dto.getUserId(), type, targetKey);
        return toVO(row);
    }

    /** 取消订阅：删除记录，后续重新订阅会重新插入，保持语义简单 */
    public boolean unsubscribe(Long id, Integer userId) {
        SchoolSubscription row = subscriptionMapper.selectById(id);
        if (row == null) {
            throw new BusinessException(404, "订阅记录不存在");
        }
        if (userId == null || !userId.equals(row.getUserId())) {
            throw new BusinessException(403, "只能取消自己的订阅");
        }
        subscriptionMapper.deleteById(id);
        return true;
    }

    private SubscriptionVO toVO(SchoolSubscription row) {
        SubscriptionVO vo = new SubscriptionVO();
        vo.setId(row.getId());
        vo.setUserId(row.getUserId());
        vo.setSubscribeType(row.getSubscribeType());
        vo.setTargetKey(row.getTargetKey());
        vo.setNoticeType(row.getNoticeType());
        vo.setEnabled(row.getEnabled());
        vo.setCreateTime(row.getCreateTime());
        return vo;
    }

    private PolicyNoticeVO toVO(PolicyNotice notice) {
        PolicyNoticeVO vo = new PolicyNoticeVO();
        vo.setId(notice.getId());
        vo.setTitle(notice.getTitle());
        vo.setNoticeType(notice.getNoticeType());
        vo.setNoticeSource(notice.getNoticeSource());
        vo.setEffectTime(notice.getEffectTime());
        vo.setSubTags(notice.getSubTags());
        vo.setCreateTime(notice.getCreateTime());
        vo.setUpdateTime(notice.getUpdateTime());
        return vo;
    }
}

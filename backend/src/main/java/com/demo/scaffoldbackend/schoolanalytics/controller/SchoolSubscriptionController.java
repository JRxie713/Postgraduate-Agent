package com.demo.scaffoldbackend.schoolanalytics.controller;

import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.schoolanalytics.dto.SubscriptionDTO;
import com.demo.scaffoldbackend.schoolanalytics.service.SchoolSubscriptionService;
import com.demo.scaffoldbackend.schoolanalytics.support.CurrentUser;
import com.demo.scaffoldbackend.schoolanalytics.vo.SubscriptionVO;
import com.demo.scaffoldbackend.vo.PolicyNoticeVO;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 政策列表与订阅接口（第 5 组）
 *
 * <p>路径 /api/policies，与公共的 /api/policy（后台政策管理）分开，
 * 订阅关系只写第 5 组自己的 school_subscription 表。</p>
 */
@RestController
@RequestMapping("/api/policies")
@PreAuthorize("hasAuthority('school:view')")
public class SchoolSubscriptionController {

    private final SchoolSubscriptionService subscriptionService;

    public SchoolSubscriptionController(SchoolSubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    /** 政策列表，可按类型过滤：招生 / 考试 / 政策 / 院校 */
    @GetMapping
    @PreAuthorize("hasAuthority('policy:view')")
    public Result<List<PolicyNoticeVO>> policies(@RequestParam(required = false) String noticeType) {
        return Result.success(subscriptionService.policies(noticeType));
    }

    /** 我的订阅 */
    @GetMapping("/subscriptions")
    public Result<List<SubscriptionVO>> subscriptions(@RequestParam(required = false) Integer userId) {
        return Result.success(subscriptionService.list(CurrentUser.resolve(userId)));
    }

    /** 新增 / 恢复订阅 */
    @PostMapping("/subscriptions")
    public Result<SubscriptionVO> subscribe(@Valid @RequestBody SubscriptionDTO dto) {
        dto.setUserId(CurrentUser.resolve(dto.getUserId()));
        return Result.success(subscriptionService.subscribe(dto));
    }

    /** 取消订阅 */
    @DeleteMapping("/subscriptions/{id}")
    public Result<Boolean> unsubscribe(@PathVariable Long id,
                                       @RequestParam(required = false) Integer userId) {
        return Result.success(subscriptionService.unsubscribe(id, CurrentUser.resolve(userId)));
    }
}

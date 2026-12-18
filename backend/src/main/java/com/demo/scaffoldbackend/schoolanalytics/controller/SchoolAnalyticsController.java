package com.demo.scaffoldbackend.schoolanalytics.controller;

import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.schoolanalytics.dto.EventLogConfigDTO;
import com.demo.scaffoldbackend.schoolanalytics.dto.RecommendQueryDTO;
import com.demo.scaffoldbackend.schoolanalytics.dto.SchoolBehaviorEventDTO;
import com.demo.scaffoldbackend.schoolanalytics.dto.SchoolCompareDTO;
import com.demo.scaffoldbackend.schoolanalytics.service.EventLogConfigService;
import com.demo.scaffoldbackend.schoolanalytics.service.HeatAggregatorService;
import com.demo.scaffoldbackend.schoolanalytics.service.SchoolBehaviorService;
import com.demo.scaffoldbackend.schoolanalytics.service.SchoolHeatQueryService;
import com.demo.scaffoldbackend.schoolanalytics.service.SchoolRecommendService;
import com.demo.scaffoldbackend.schoolanalytics.support.CurrentUser;
import com.demo.scaffoldbackend.schoolanalytics.vo.BehaviorProfileVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.EventIngestVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.EventLogConfigVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.HeatRankingVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.HeatTrendVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.HistoryViewVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.RecommendResultVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.SchoolCompareVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.SchoolOptionVO;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 择校、热度与埋点日志配置接口（第 5 组）
 *
 * <p>接口前缀 /api/school，与公共的 SchoolController（基础 CRUD）路径不冲突：
 * 本类只占用 recommend / compare / events / heat / event-log-config 这些子路径。</p>
 */
@RestController
@RequestMapping("/api/school")
@PreAuthorize("hasAuthority('school:view')")
public class SchoolAnalyticsController {

    private final SchoolRecommendService recommendService;
    private final SchoolBehaviorService behaviorService;
    private final SchoolHeatQueryService heatQueryService;
    private final EventLogConfigService configService;
    private final HeatAggregatorService aggregatorService;

    public SchoolAnalyticsController(SchoolRecommendService recommendService,
                                     SchoolBehaviorService behaviorService,
                                     SchoolHeatQueryService heatQueryService,
                                     EventLogConfigService configService,
                                     HeatAggregatorService aggregatorService) {
        this.recommendService = recommendService;
        this.behaviorService = behaviorService;
        this.heatQueryService = heatQueryService;
        this.configService = configService;
        this.aggregatorService = aggregatorService;
    }

    /** 院校下拉选项，择校表单与对比页共用 */
    @GetMapping("/options")
    public Result<List<SchoolOptionVO>> options(@RequestParam(required = false) String keyword) {
        return Result.success(recommendService.options(keyword));
    }

    /** 冲稳保推荐 */
    @PostMapping("/recommend")
    public Result<RecommendResultVO> recommend(@Valid @RequestBody RecommendQueryDTO dto) {
        dto.setUserId(CurrentUser.resolve(dto.getUserId()));
        return Result.success(recommendService.recommend(dto));
    }

    /** 院校横向对比 */
    @PostMapping("/compare")
    public Result<List<SchoolCompareVO>> compare(@Valid @RequestBody SchoolCompareDTO dto) {
        dto.setUserId(CurrentUser.resolve(dto.getUserId()));
        return Result.success(recommendService.compare(dto));
    }
/*接口接收post请求 */
    /** 前端埋点上报：浏览、搜索、收藏、取消收藏、对比、政策点击、停留 */
    @PostMapping("/events")
    public Result<EventIngestVO> events(@Valid @RequestBody SchoolBehaviorEventDTO dto) {
        dto.setUserId(CurrentUser.resolve(dto.getUserId()));
        return Result.success(behaviorService.ingest(dto));
    }

    /** 今日热度排行 */
    @GetMapping("/heat/ranking")
    public Result<List<HeatRankingVO>> ranking(@RequestParam(defaultValue = "10") Integer limit,
                                               @RequestParam(required = false) String date) {
        return Result.success(heatQueryService.ranking(Math.max(1, Math.min(limit, 30)), date));
    }

    /** 地区热度排行 */
    @GetMapping("/heat/regions")
    public Result<List<HeatRankingVO>> regions(@RequestParam(defaultValue = "8") Integer limit,
                                               @RequestParam(required = false) String date) {
        return Result.success(heatQueryService.regionRanking(Math.max(1, Math.min(limit, 20)), date));
    }

    /** 单所院校的分钟级热度趋势 */
    @GetMapping("/heat/trend")
    public Result<HeatTrendVO> trend(@RequestParam String school,
                                     @RequestParam(defaultValue = "60") Integer minutes) {
        return Result.success(heatQueryService.trend(school, minutes));
    }

    /** 用户实时行为画像（由流式计算增量维护） */
    @GetMapping("/heat/profile/{userId}")
    public Result<BehaviorProfileVO> profile(@PathVariable Integer userId) {
        CurrentUser.assertSelfOrAdmin(userId);
        return Result.success(heatQueryService.profile(userId));
    }

    /** 当前用户历史浏览记录：按院校去重，最近浏览时间倒序 */
    @GetMapping("/heat/history")
    public Result<List<HistoryViewVO>> history(@RequestParam Integer userId,
                                               @RequestParam(defaultValue = "10") Integer limit) {
        CurrentUser.assertSelfOrAdmin(userId);
        return Result.success(heatQueryService.historyViews(userId, limit));
    }

    /** 流计算链路运行状态：已消费事件数，用于演示「数据确实流过去了」 */
    @PreAuthorize("hasAuthority('school:manage')")
    @GetMapping("/heat/runtime")
    public Result<Map<String, Object>> runtime() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("topic", "school-behavior-events");
        data.put("consumerGroup", "school-analytics-stream");
        data.put("consumedTotal", aggregatorService.consumedTotal());
        return Result.success(data);
    }

    /** 查询埋点日志配置 */
    @PreAuthorize("hasAuthority('school:manage')")
    @GetMapping("/event-log-config")
    public Result<List<EventLogConfigVO>> eventLogConfig() {
        return Result.success(configService.list());
    }

    /** 修改埋点开关 / 采样率 / 日志级别，立即生效 */
    @PreAuthorize("hasAuthority('school:manage')")
    @PutMapping("/event-log-config")
    public Result<EventLogConfigVO> updateEventLogConfig(@Valid @RequestBody EventLogConfigDTO dto) {
        return Result.success(configService.update(dto));
    }
}

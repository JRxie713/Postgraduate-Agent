package com.demo.scaffoldbackend.schoolanalytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.entity.SchoolMajor;
import com.demo.scaffoldbackend.mapper.SchoolMajorMapper;
import com.demo.scaffoldbackend.schoolanalytics.dto.RecommendQueryDTO;
import com.demo.scaffoldbackend.schoolanalytics.dto.SchoolCompareDTO;
import com.demo.scaffoldbackend.schoolanalytics.support.SchoolCatalog;
import com.demo.scaffoldbackend.schoolanalytics.vo.RecommendItemVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.BehaviorProfileVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.RecommendResultVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.SchoolCompareVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.SchoolOptionVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 择校推荐与院校对比
 *
 * <p>推荐使用规则引擎，不依赖大模型：</p>
 * <ol>
 *   <li>用「预估分 - 往年复试线」得到基础分差；</li>
 *   <li>用报录比做竞争修正：报录比每高 1，相当于分差被吃掉 4 分；</li>
 *   <li>按风险偏好整体平移分差（保守 -4、激进 +4）；</li>
 *   <li>按修正后的分差分为 冲 / 稳 / 保，并给出概率区间和理由。</li>
 * </ol>
 *
 * <p>热度分来自埋点流式计算的 Redis 榜单，只作为「扎堆风险」参考，不改变分档。</p>
 */
@Service
public class SchoolRecommendService {

    private static final Logger log = LoggerFactory.getLogger(SchoolRecommendService.class);

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final SchoolMajorMapper schoolMajorMapper;
    private final SchoolHeatQueryService heatQueryService;

    public SchoolRecommendService(SchoolMajorMapper schoolMajorMapper,
                                  SchoolHeatQueryService heatQueryService) {
        this.schoolMajorMapper = schoolMajorMapper;
        this.heatQueryService = heatQueryService;
    }

    /** 冲稳保推荐 */
    public RecommendResultVO recommend(RecommendQueryDTO dto) {
        List<SchoolMajor> rows = loadByMajor(dto.getMajor());
        if (rows.isEmpty()) {
            throw new BusinessException(404, "暂无该专业的院校数据，请先在 school_major 中维护");
        }

        BehaviorProfileVO profile = dto.getUserId() == null ? null : heatQueryService.profile(dto.getUserId());
        int riskShift = riskShift(dto.getRiskPreference());
        int limit = dto.getLimit() == null ? 5 : Math.max(1, Math.min(dto.getLimit(), 10));

        List<RecommendItemVO> rush = new ArrayList<>();
        List<RecommendItemVO> steady = new ArrayList<>();
        List<RecommendItemVO> safe = new ArrayList<>();
        List<RecommendItemVO> notRecommended = new ArrayList<>();

        // 同一所院校可能有多条专业记录（不同专业/历史数据），推荐列表按院校去重，避免同一学校重复占位
        Set<String> seenSchools = new HashSet<>();
        for (SchoolMajor row : rows) {
            if (!seenSchools.add(row.getSchool())) {
                continue;
            }
            String level = SchoolCatalog.levelOf(row.getSchool());
            String region = SchoolCatalog.regionOf(row.getSchool());

            // 地区 / 层次筛选：空表示不限
            if (dto.getRegion() != null && !dto.getRegion().isBlank()
                    && !region.contains(dto.getRegion().trim())) {
                continue;
            }
            if (dto.getSchoolLevel() != null && !dto.getSchoolLevel().isBlank()
                    && !levelMatches(level, dto.getSchoolLevel().trim())) {
                continue;
            }

            RecommendItemVO item = buildItem(row, level, region, dto.getScore(), riskShift);
            personalize(item, profile);
            switch (item.getRiskLevel()) {
                case "冲" -> rush.add(item);
                case "稳" -> steady.add(item);
                case "保" -> safe.add(item);
                default -> notRecommended.add(item);
            }
        }

        rush.sort(Comparator.comparing(RecommendItemVO::getRecommendationScore).reversed()
                .thenComparing(RecommendItemVO::getSchool));
        steady.sort(Comparator.comparing(RecommendItemVO::getRecommendationScore).reversed()
                .thenComparing(RecommendItemVO::getSchool));
        safe.sort(Comparator.comparing(RecommendItemVO::getRecommendationScore).reversed()
                .thenComparing(RecommendItemVO::getSchool));

        RecommendResultVO vo = new RecommendResultVO();
        vo.setRush(clip(rush, limit));
        vo.setSteady(clip(steady, limit));
        vo.setSafe(clip(safe, limit));
        vo.setNotRecommended(clip(notRecommended, limit));
        vo.setGeneratedAt(LocalDateTime.now(ZONE));
        vo.setStrategyNote("按「预估分 - 复试线」分差、报录比修正与风险偏好（"
                + labelOf(dto.getRiskPreference()) + "）分层；热度分来自埋点流式计算，仅作扎堆提示。");
        vo.setProfile(profile);
        vo.setStrategyNote(vo.getStrategyNote() + " 同档内结合浏览、收藏、对比和停留兴趣排序，不改变分档与概率。");
        log.info("择校推荐完成：major={}, score={}, region={}, 冲{} 稳{} 保{}",
                dto.getMajor(), dto.getScore(), dto.getRegion(),
                vo.getRush().size(), vo.getSteady().size(), vo.getSafe().size());
        return vo;
    }

    /** 行为只影响同档排序，不能把关注度解释成录取概率。 */
    void personalize(RecommendItemVO item, BehaviorProfileVO profile) {
        double interest = 0D;
        if (profile != null && profile.getTopSchools() != null) {
            for (BehaviorProfileVO.TopSchool school : profile.getTopSchools()) {
                double weight = Math.max(0D, school.getScore() == null ? 0D : school.getScore());
                if (item.getSchool().equals(school.getSchool())) {
                    interest += weight;
                } else if (!"其他".equals(item.getRegion())
                        && item.getRegion().equals(SchoolCatalog.regionOf(school.getSchool()))) {
                    interest += weight * 0.2D;
                }
            }
        }
        double affinity = Math.min(1D, interest / 20D);
        item.setBehaviorScore(Math.round(affinity * 1000D) / 10D);
        item.setRecommendationScore(item.getProbabilityHigh() * 0.75D + affinity * 0.25D);
        if (interest > 0D) {
            List<String> explanations = new ArrayList<>(item.getReasons());
            explanations.add("结合你近期浏览、收藏、对比与停留形成的院校及地区兴趣，在同档内优先展示");
            item.setReasons(explanations);
        }
    }

    /** 院校横向对比 */
    public List<SchoolCompareVO> compare(SchoolCompareDTO dto) {
        Set<String> names = new LinkedHashSet<>(dto.getSchoolNames());
        if (names.size() > 6) {
            throw new BusinessException(400, "一次最多对比 6 所院校");
        }
        List<SchoolCompareVO> list = new ArrayList<>();
        for (String name : names) {
            if (name == null || name.isBlank()) {
                continue;
            }
            List<SchoolMajor> rows = schoolMajorMapper.selectList(new LambdaQueryWrapper<SchoolMajor>()
                    .eq(SchoolMajor::getSchool, name.trim())
                    .orderByDesc(SchoolMajor::getScoreLine));
            SchoolMajor row = null;
            if (dto.getMajor() != null && !dto.getMajor().isBlank()) {
                for (SchoolMajor candidate : rows) {
                    if (candidate.getMajor() != null && candidate.getMajor().contains(dto.getMajor().trim())) {
                        row = candidate;
                        break;
                    }
                }
            }
            if (row == null && !rows.isEmpty()) {
                row = rows.get(0);
            }
            if (row == null) {
                continue;
            }
            list.add(buildCompare(row));
        }
        if (list.isEmpty()) {
            throw new BusinessException(404, "所选院校暂无专业数据");
        }
        return list;
    }

    /** 院校下拉选项 */
    public List<SchoolOptionVO> options(String keyword) {
        LambdaQueryWrapper<SchoolMajor> query = new LambdaQueryWrapper<SchoolMajor>()
                .orderByAsc(SchoolMajor::getSchool);
        if (keyword != null && !keyword.isBlank()) {
            query.like(SchoolMajor::getSchool, keyword.trim());
        }
        List<SchoolMajor> rows = schoolMajorMapper.selectList(query);
        List<SchoolOptionVO> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SchoolMajor row : rows) {
            String key = row.getSchool() + "|" + row.getMajor();
            if (!seen.add(key)) {
                continue;
            }
            SchoolOptionVO vo = new SchoolOptionVO();
            vo.setId(row.getId());
            vo.setSchool(row.getSchool());
            vo.setMajor(row.getMajor());
            vo.setSchoolLevel(SchoolCatalog.levelOf(row.getSchool()));
            vo.setRegion(SchoolCatalog.regionOf(row.getSchool()));
            vo.setScoreLine(row.getScoreLine());
            vo.setRatio(row.getRatio());
            vo.setEnrollNum(row.getEnrollNum());
            list.add(vo);
        }
        return list;
    }

    // ================= 内部实现 =================

    private List<SchoolMajor> loadByMajor(String major) {
        String keyword = major == null ? "" : major.trim();
        LambdaQueryWrapper<SchoolMajor> query = new LambdaQueryWrapper<SchoolMajor>()
                .orderByAsc(SchoolMajor::getSchool);
        // 用 like 而不是 eq，才能让「计算机」命中「计算机科学与技术」
        if (!keyword.isEmpty()) {
            query.like(SchoolMajor::getMajor, keyword);
        }
        return schoolMajorMapper.selectList(query);
    }

    private RecommendItemVO buildItem(SchoolMajor row, String level, String region,
                                      Integer score, int riskShift) {
        double scoreLine = row.getScoreLine() == null ? 0D : row.getScoreLine();
        double ratio = row.getRatio() == null ? 1D : row.getRatio();
        int gap = (int) Math.round(score - scoreLine);
        double adjusted = gap - (ratio - 1D) * 1.5D + riskShift;

        RecommendItemVO item = new RecommendItemVO();
        item.setId(row.getId());
        item.setSchool(row.getSchool());
        item.setMajor(row.getMajor());
        item.setSchoolLevel(level);
        item.setRegion(region);
        item.setScoreLine(scoreLine);
        item.setRatio(ratio);
        item.setEnrollNum(row.getEnrollNum());
        item.setExamSubjects(row.getExamSubjects());
        item.setScoreGap(gap);

        // 概率区间保持在 [0.02, 0.98]，避免出现负数概率
        double base = Math.max(0.05D, Math.min(0.95D, 0.5D + adjusted / 40D));
        double low = Math.max(0.02D, base - 0.08D);
        double high = Math.min(0.98D, base + 0.08D);
        item.setProbabilityLow(round(low));
        item.setProbabilityHigh(round(high));

        if (adjusted >= 12D) {
            item.setRiskLevel("保");
        } else if (adjusted >= 2D) {
            item.setRiskLevel("稳");
        } else if (adjusted >= -8D) {
            item.setRiskLevel("冲");
        } else {
            item.setRiskLevel("不建议");
        }

        double heat = heatQueryService.todayScore(row.getSchool());
        item.setHeatScore(heat);
        item.setReasons(reasons(row, level, region, gap, ratio, heat));
        item.setRisks(risks(row, level, gap, ratio, heat));
        return item;
    }

    private SchoolCompareVO buildCompare(SchoolMajor row) {
        SchoolCompareVO vo = new SchoolCompareVO();
        vo.setId(row.getId());
        vo.setSchool(row.getSchool());
        vo.setMajor(row.getMajor());
        vo.setSchoolLevel(SchoolCatalog.levelOf(row.getSchool()));
        vo.setRegion(SchoolCatalog.regionOf(row.getSchool()));
        vo.setScoreLine(row.getScoreLine());
        vo.setRatio(row.getRatio());
        vo.setEnrollNum(row.getEnrollNum());
        vo.setExamSubjects(row.getExamSubjects());
        vo.setRefBooks(row.getRefBooks());
        vo.setHeatScore(heatQueryService.todayScore(row.getSchool()));

        List<String> tags = new ArrayList<>();
        double ratio = row.getRatio() == null ? 1D : row.getRatio();
        if (ratio >= 6D) {
            tags.add("报录比高、竞争激烈");
        } else if (ratio <= 2.5D) {
            tags.add("报录比友好");
        }
        if (row.getEnrollNum() != null && row.getEnrollNum() <= 5) {
            tags.add("招生名额偏少");
        }
        if ("985".equals(vo.getSchoolLevel())) {
            tags.add("985 层次，竞争者集中");
        }
        if (vo.getHeatScore() >= 20D) {
            tags.add("近期热度偏高，警惕扎堆");
        }
        if (tags.isEmpty()) {
            tags.add("数据平稳，可作为常规备选");
        }
        vo.setRiskTags(tags);
        return vo;
    }

    private List<String> reasons(SchoolMajor row, String level, String region,
                                 int gap, double ratio, double heat) {
        List<String> reasons = new ArrayList<>();
        reasons.add("预估分" + (gap >= 0 ? "高于" : "低于") + "往年复试线 " + Math.abs(gap) + " 分");
        if (ratio <= 3D) {
            reasons.add("报录比 " + ratio + "，竞争相对温和");
        } else if (ratio <= 6D) {
            reasons.add("报录比 " + ratio + "，竞争中等");
        } else {
            reasons.add("报录比 " + ratio + "，属于热门专业");
        }
        if (row.getEnrollNum() != null) {
            reasons.add("招生 " + row.getEnrollNum() + " 人"
                    + (row.getEnrollNum() >= 20 ? "，名额较充足" : row.getEnrollNum() <= 5 ? "，名额偏紧" : ""));
        }
        reasons.add("院校层次：" + level + "，所在地区：" + region);
        if (heat > 0D) {
            reasons.add("近 24 小时热度分 " + round(heat) + "，来自埋点实时聚合");
        }
        return reasons;
    }

    private List<String> risks(SchoolMajor row, String level, int gap, double ratio, double heat) {
        List<String> risks = new ArrayList<>();
        if (gap < 2) {
            risks.add("分数贴线，复试与调剂风险较高");
        }
        if (ratio >= 6D) {
            risks.add("报录比偏高，初试排名压力大");
        }
        if (row.getEnrollNum() != null && row.getEnrollNum() <= 5) {
            risks.add("招生名额少，录取波动大");
        }
        if ("985".equals(level)) {
            risks.add("985 院校报考集中，复试淘汰率通常更高");
        }
        if (heat >= 20D) {
            risks.add("近期关注度上升，存在扎堆报考可能");
        }
        if (risks.isEmpty()) {
            risks.add("暂无明显风险点，仍需关注当年招生简章变化");
        }
        return risks;
    }

    private boolean levelMatches(String actual, String wanted) {
        if (wanted == null || wanted.isBlank() || "不限".equals(wanted)) {
            return true;
        }
        if ("双一流".equals(wanted)) {
            return "985".equals(actual) || "211".equals(actual) || "双一流".equals(actual);
        }
        if ("211".equals(wanted)) {
            return "985".equals(actual) || "211".equals(actual);
        }
        return wanted.equals(actual);
    }

    private int riskShift(String preference) {
        if (preference == null) {
            return 0;
        }
        return switch (preference) {
            case "保守" -> -4;
            case "激进" -> 4;
            default -> 0;
        };
    }

    private String labelOf(String preference) {
        return preference == null || preference.isBlank() ? "均衡" : preference;
    }

    private List<RecommendItemVO> clip(List<RecommendItemVO> list, int limit) {
        return list.size() > limit ? new ArrayList<>(list.subList(0, limit)) : list;
    }

    private double round(double value) {
        return Math.round(value * 100D) / 100D;
    }
}

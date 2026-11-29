package com.demo.scaffoldbackend.schoolanalytics.support;

import java.util.HashMap;
import java.util.Map;

/**
 * 院校静态属性字典
 *
 * <p>school_major 表只有院校名与专业数据，没有「层次」「地区」两列。
 * 第 5 组不修改公共表结构，改为在本模块维护一份字典：命中则精确展示，
 * 未命中按「普通 / 其他」处理。后续若表结构扩展，只需把这里换成查库即可。</p>
 */
public final class SchoolCatalog {

    /** 院校层次 */
    private static final Map<String, String> LEVELS = new HashMap<>();

    /** 院校所在地区（省级） */
    private static final Map<String, String> REGIONS = new HashMap<>();

    static {
        level("四川大学", "985");
        level("电子科技大学", "985");
        level("重庆大学", "985");
        level("西安交通大学", "985");
        level("华中科技大学", "985");
        level("上海交通大学", "985");
        level("浙江大学", "985");
        level("南京大学", "985");
        level("北京航空航天大学", "985");
        level("中国科学技术大学", "985");
        level("武汉大学", "985");
        level("中山大学", "985");
        level("同济大学", "985");
        level("哈尔滨工业大学", "985");

        level("西南交通大学", "211");
        level("西南财经大学", "211");
        level("西安电子科技大学", "211");
        level("北京邮电大学", "211");
        level("华中师范大学", "211");
        level("四川农业大学", "211");

        level("成都理工大学", "双一流");
        level("西南石油大学", "双一流");
        level("四川师范大学", "普通");
        level("重庆邮电大学", "普通");
        level("西华大学", "普通");
        level("成都信息工程大学", "普通");
        level("深圳大学", "普通");

        region("四川大学", "四川");
        region("电子科技大学", "四川");
        region("西南交通大学", "四川");
        region("西南财经大学", "四川");
        region("四川农业大学", "四川");
        region("成都理工大学", "四川");
        region("西南石油大学", "四川");
        region("四川师范大学", "四川");
        region("西华大学", "四川");
        region("成都信息工程大学", "四川");
        region("重庆大学", "重庆");
        region("重庆邮电大学", "重庆");
        region("西安交通大学", "陕西");
        region("西安电子科技大学", "陕西");
        region("华中科技大学", "湖北");
        region("华中师范大学", "湖北");
        region("武汉大学", "湖北");
        region("上海交通大学", "上海");
        region("同济大学", "上海");
        region("浙江大学", "浙江");
        region("南京大学", "江苏");
        region("北京航空航天大学", "北京");
        region("北京邮电大学", "北京");
        region("中国科学技术大学", "安徽");
        region("中山大学", "广东");
        region("深圳大学", "广东");
        region("哈尔滨工业大学", "黑龙江");
    }

    private SchoolCatalog() {
    }

    private static void level(String school, String level) {
        LEVELS.put(school, level);
    }

    private static void region(String school, String region) {
        REGIONS.put(school, region);
    }

    public static String levelOf(String school) {
        return LEVELS.getOrDefault(school, "普通");
    }

    public static String regionOf(String school) {
        return REGIONS.getOrDefault(school, "其他");
    }
}

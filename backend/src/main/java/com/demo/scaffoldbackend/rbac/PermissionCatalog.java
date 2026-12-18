package com.demo.scaffoldbackend.rbac;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 权限点目录：与禅道的 module + method 一致，鉴权时用 "module:method" 字符串。
 * 新增受控接口时，在这里登记一个权限点即可。
 */
public final class PermissionCatalog {

    public record Item(String module, String moduleLabel, String method, String methodLabel) {
        public String key() {
            return module + ":" + method;
        }
    }

    public static final List<Item> ITEMS = List.of(
            new Item("user", "用户管理", "view", "查看用户"),
            new Item("user", "用户管理", "create", "新增用户"),
            new Item("user", "用户管理", "update", "编辑用户"),
            new Item("user", "用户管理", "delete", "删除用户"),
            new Item("user", "用户管理", "unlock", "解除登录锁"),
            new Item("policy", "政策资讯", "view", "查看资讯"),
            new Item("policy", "政策资讯", "create", "发布资讯"),
            new Item("policy", "政策资讯", "update", "修改资讯"),
            new Item("policy", "政策资讯", "delete", "删除资讯"),
            new Item("rbac", "权限管理", "view", "查看权限组"),
            new Item("rbac", "权限管理", "manage", "管理权限组"),
            new Item("school", "智能择校", "view", "查看择校数据"),
            new Item("school", "智能择校", "manage", "管理院校与行为数据"),
            new Item("mock", "独立模考", "view", "查看模考试卷"),
            new Item("mock", "独立模考", "manage", "管理模考试卷与批改"),
            new Item("chat", "实时消息", "view", "查看会话与消息"),
            new Item("chat", "实时消息", "manage", "管理聊天资源与文件"),
            new Item("interview", "复试面试", "view", "查看面试会话与报告"),
            new Item("interview", "复试面试", "manage", "管理面试题库与配置"),
            new Item("checkin", "学习中心", "view", "查看学习打卡数据"),
            new Item("checkin", "学习中心", "manage", "管理学习中心配置"),
            new Item("search", "全文搜索", "view", "使用全文检索"),
            new Item("search", "全文搜索", "manage", "管理搜索索引与深分页演示"),
            new Item("dashboard", "平台管理", "view", "查看平台概览与日志"),
            new Item("dashboard", "平台管理", "manage", "管理平台资源"),
            new Item("pipeline", "运行链路", "view", "查看链路与死信数据"),
            new Item("pipeline", "运行链路", "manage", "重放死信与重建缓存")
    );

    private PermissionCatalog() {
    }

    public static Set<String> allKeys() {
        Set<String> keys = new LinkedHashSet<>();
        for (Item item : ITEMS) {
            keys.add(item.key());
        }
        return keys;
    }

    public static boolean exists(String key) {
        return allKeys().contains(key);
    }
}

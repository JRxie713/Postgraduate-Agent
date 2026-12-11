package com.demo.scaffoldbackend.schoolanalytics.pipeline;

import jakarta.annotation.PostConstruct;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 把 {@link PipelineLogAppender} 挂到两个业务 logger 上
 *
 * <p>为什么不在 log4j2.xml 里声明：log4j 2.24 之后移除了 {@code packages} 扫描，
 * 自定义 Appender 必须靠编译期生成的 plugins.dat 注册，项目用的是
 * spring-boot-starter-log4j2 自带的 log4j-core，plugins.dat 里没有我们的类，
 * XML 里写 {@code <PipelineLog/>} 会被当成「找不到的 Appender」。
 * 直接用 core API 挂载不依赖插件发现机制，也不会因为升级 log4j 失效。</p>
 *
 * <p>只挂两个 logger，不挂 Root：Hikari 和 MyBatis 的 DEBUG 日志量很大，
 * 挂 Root 会把缓冲瞬间冲掉，页面上就只剩数据库连接池的噪音了。</p>
 */
@Component
public class PipelineLogInitializer {

    private static final org.slf4j.Logger log = LoggerFactory.getLogger(PipelineLogInitializer.class);

    /** 只关心这两棵 logger 树 */
    private static final String[] LOGGER_NAMES = {
            "SCHOOL_BEHAVIOR_EVENT",
            "com.demo.scaffoldbackend.schoolanalytics"
    };

    private static final AtomicBoolean ATTACHED = new AtomicBoolean(false);

    @PostConstruct
    public void attach() {
        if (!ATTACHED.compareAndSet(false, true)) {
            return;
        }
        try {
            LoggerContext context = (LoggerContext) LogManager.getContext(false);
            Configuration configuration = context.getConfiguration();

            PipelineLogAppender appender = PipelineLogAppender.createAppender("PipelineLog", null, null);
            appender.start();
            configuration.addAppender(appender);

            for (String name : LOGGER_NAMES) {
                Logger logger = context.getLogger(name);
                // 业务日志级别仍由 log4j2 / event_log_config 决定，这里只是多一个输出目标
                logger.addAppender(appender);
                if (logger.getLevel() == null) {
                    logger.setLevel(Level.INFO);
                }
            }
            context.updateLoggers();
            log.info("链路日志缓冲已挂载：logger={}，容量 {} 条",
                    String.join(", ", LOGGER_NAMES), PipelineLogBuffer.CAPACITY);
        } catch (Exception e) {
            // 观测功能失败不能影响应用启动
            log.warn("链路日志缓冲挂载失败，前端「运行链路」页将看不到日志：{}", e.getMessage());
        }
    }
}

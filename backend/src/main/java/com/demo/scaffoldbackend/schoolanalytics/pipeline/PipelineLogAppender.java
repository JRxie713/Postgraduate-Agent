package com.demo.scaffoldbackend.schoolanalytics.pipeline;

import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.Core;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.Layout;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginElement;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;
import org.apache.logging.log4j.core.layout.PatternLayout;

import java.io.Serializable;

/**
 * log4j2 自定义 Appender：把日志事件复制进 {@link PipelineLogBuffer}
 *
 * <p>不通过 log4j2.xml 声明（log4j 2.24 已移除 packages 扫描），
 * 而是由 {@link PipelineLogInitializer} 在启动时用 core API 挂到两个业务 logger 上。</p>
 *
 * <p>Appender 里不做任何 IO 和 JSON 反序列化，只做字符串截取，
 * 因为它跑在业务线程上，慢一点就会拖慢埋点接口。</p>
 */
@Plugin(name = "PipelineLog", category = Core.CATEGORY_NAME,
        elementType = Appender.ELEMENT_TYPE, printObject = true)
public final class PipelineLogAppender extends AbstractAppender {

    private PipelineLogAppender(String name, Filter filter, Layout<? extends Serializable> layout) {
        super(name, filter, layout, true, null);
    }

    @PluginFactory
    public static PipelineLogAppender createAppender(@PluginAttribute("name") String name,
                                                     @PluginElement("Filter") Filter filter,
                                                     @PluginElement("Layout") Layout<? extends Serializable> layout) {
        Layout<? extends Serializable> actual = layout != null
                ? layout
                : PatternLayout.newBuilder().withPattern("%d{HH:mm:ss.SSS} %-5level %logger - %msg%n").build();
        return new PipelineLogAppender(name == null ? "PipelineLog" : name, filter, actual);
    }

    @Override
    public void append(LogEvent event) {
        try {
            String message = event.getMessage() == null ? "" : event.getMessage().getFormattedMessage();
            PipelineLogBuffer.add(event.getLevel().name(), event.getLoggerName(), message, event.getTimeMillis());
        } catch (Exception ignored) {
            // 观测用的旁路，绝不能因为缓冲异常影响业务日志
        }
    }
}

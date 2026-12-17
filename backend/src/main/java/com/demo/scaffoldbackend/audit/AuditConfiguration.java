package com.demo.scaffoldbackend.audit;

import com.demo.scaffoldbackend.common.result.Result;
import org.aopalliance.intercept.MethodInterceptor;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.lang.reflect.Method;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;

@Configuration
public class AuditConfiguration {
    // Infrastructure role integrates with the existing Spring Security AOP creator, without AspectJ.
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public DefaultPointcutAdvisor auditAdvisor(ObjectProvider<AuditStore> stores,
        ObjectProvider<com.demo.scaffoldbackend.config.JwtUtil> tokens) {
        var pointcut = new StaticMethodMatcherPointcut() {
            @Override
            public boolean matches(Method method, Class<?> target) {
                return target.getSimpleName().endsWith("Controller")
                    && !AuditController.class.isAssignableFrom(target)
                    && Result.class.isAssignableFrom(method.getReturnType());
            }
        };
        MethodInterceptor interceptor = invocation -> {
            if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
                return invocation.proceed();
            }
            var request = attributes.getRequest();
            if (request.getMethod().equals("GET")) {
                return invocation.proceed();
            }
            String existingTrace = ThreadContext.get("traceId");
            String trace = existingTrace == null ? UUID.randomUUID().toString() : existingTrace;
            var auth = SecurityContextHolder.getContext().getAuthentication();
            String actor = auth == null || "anonymousUser".equals(auth.getName()) ? "未登录" : auth.getName();
            String path = request.getRequestURI();
            String module = path.split("/").length > 2 ? path.split("/")[2] : "system";
            ThreadContext.put("traceId", trace);
            attributes.getResponse().setHeader("X-Trace-Id", trace);
            long start = System.nanoTime();
            String outcome = "FAILURE";
            try {
                Object result = invocation.proceed();
                if (result instanceof Result<?> response && Integer.valueOf(200).equals(response.getCode())) {
                    outcome = "SUCCESS";
                    if (response.getData() instanceof com.demo.scaffoldbackend.vo.TokenVO token) {
                        actor = tokens.getObject().parse(token.getAccessToken()).getSubject();
                    }
                }
                return result;
            } finally {
                try {
                    stores.getObject().record("OPERATION", trace, actor, module,
                        request.getMethod() + " " + path, outcome, (System.nanoTime() - start) / 1000000, "");
                    org.slf4j.LoggerFactory.getLogger("audit.operations").info(
                        "actor={} module={} action={} {} outcome={}", actor, module, request.getMethod(), path, outcome);
                } catch (RuntimeException failure) {
                    org.slf4j.LoggerFactory.getLogger("audit").warn("操作日志保存失败 traceId={}", trace);
                }
                if (existingTrace == null) {
                    ThreadContext.remove("traceId");
                }
            }
        };
        return new DefaultPointcutAdvisor(pointcut, interceptor);
    }
}

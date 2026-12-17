package com.demo.scaffoldbackend.dashboard;

import com.demo.scaffoldbackend.common.result.Result;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Successful committed REST mutations invalidate dashboard projections via Kafka. */
@RestControllerAdvice
public class DashboardMutationAdvice implements ResponseBodyAdvice<Object> {
    private final DashboardEvents events;

    public DashboardMutationAdvice(DashboardEvents events) {
        this.events = events;
    }

    @Override
    public boolean supports(MethodParameter method, Class<? extends HttpMessageConverter<?>> converter) {
        return Result.class.isAssignableFrom(method.getParameterType());
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter method, MediaType mediaType,
        Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request,
        ServerHttpResponse response) {
        String verb = request.getMethod().name();
        String path = request.getURI().getPath();
        boolean relevant = path.matches(
            "/api/(user|rbac|policy|policies|school|school-heat|learning|learning-log|plan|practice|mock"
                + "|mock-exam|interview|study-checkin|question-bank|wrong-questions)(/.*)?"
        );
        if (body instanceof Result<?> result && Integer.valueOf(200).equals(result.getCode())
            && relevant && !verb.equals("GET") && !verb.equals("HEAD") && !verb.equals("OPTIONS")) {
            events.changed();
        }
        return body;
    }
}

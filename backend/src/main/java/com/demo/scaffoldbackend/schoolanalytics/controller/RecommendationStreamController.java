package com.demo.scaffoldbackend.schoolanalytics.controller;

import com.demo.scaffoldbackend.schoolanalytics.dto.RecommendQueryDTO;
import com.demo.scaffoldbackend.schoolanalytics.service.RecommendationStreamService;
import com.demo.scaffoldbackend.schoolanalytics.support.CurrentUser;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@PreAuthorize("hasAuthority('school:view')")
public class RecommendationStreamController {
    private final RecommendationStreamService streams;

    public RecommendationStreamController(RecommendationStreamService streams) {
        this.streams = streams;
    }

    @PostMapping(value = "/api/school/recommend/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribe(@Valid @RequestBody RecommendQueryDTO query,
                               @RequestHeader("Authorization") String authorization, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        // Always bind subscriptions to the logged-in user; never accept a client-selected identity.
        return streams.subscribe(CurrentUser.id(), authorization.substring(7), query);
    }
}

package com.demo.scaffoldbackend.learning;

import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.mock.support.MockAuthUtil;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/learning")
@PreAuthorize("hasAuthority('checkin:view')")
public class LearningController {

    private final LearningSessionService sessions;
    private final LearningStatisticsService statistics;

    public LearningController(LearningSessionService sessions, LearningStatisticsService statistics) {
        this.sessions = sessions;
        this.statistics = statistics;
    }

    public record Start(
        @NotBlank String source,
        @Size(max = 64) String subject,
        Integer businessId,
        @NotBlank @Size(min = 16, max = 64) String ownerToken
    ) {}

    public record Action(
        @NotBlank @Size(max = 36) String sessionId,
        @NotBlank @Size(max = 64) String ownerToken,
        @NotBlank String action
    ) {}

    public record Goal(@Min(1) @Max(720) int minutes) {}

    @PostMapping("/sessions")
    public Result<Map<String, Object>> start(@Valid @RequestBody Start body) {
        return Result.success(
            sessions.start(
                MockAuthUtil.currentUserId(),
                body.source(),
                body.subject(),
                body.businessId(),
                body.ownerToken()
            )
        );
    }

    @PostMapping("/sessions/action")
    public Result<Map<String, Object>> action(@Valid @RequestBody Action body) {
        return Result.success(
            sessions.action(MockAuthUtil.currentUserId(), body.sessionId(), body.ownerToken(), body.action())
        );
    }

    @GetMapping("/sessions/current")
    public Result<Map<String, Object>> current() {
        return Result.success(sessions.current(MockAuthUtil.currentUserId()));
    }

    @GetMapping("/summary")
    public Result<Map<String, Object>> summary(
        @RequestParam(defaultValue = "7") int days,
        @RequestParam(required = false) String month
    ) {
        java.time.YearMonth selected;
        try {
            selected = month == null ? java.time.YearMonth.from(StudyTime.today()) : java.time.YearMonth.parse(month);
        } catch (java.time.DateTimeException e) {
            throw new com.demo.scaffoldbackend.common.exception.BusinessException(400, "月份格式应为 yyyy-MM");
        }
        return Result.success(statistics.summary(MockAuthUtil.currentUserId(), days, selected));
    }

    @PutMapping("/goal")
    public Result<Boolean> goal(@Valid @RequestBody Goal body) {
        sessions.goal(MockAuthUtil.currentUserId(), body.minutes());
        return Result.success(true);
    }
}

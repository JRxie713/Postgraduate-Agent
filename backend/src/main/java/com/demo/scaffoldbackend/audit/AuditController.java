package com.demo.scaffoldbackend.audit;

import com.demo.scaffoldbackend.common.result.Result;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/logs")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    private final AuditStore store;
    public AuditController(AuditStore store) { this.store = store; }

    @GetMapping
    public Result<Map<String, Object>> list(@RequestParam(defaultValue = "OPERATION") String kind,
        @RequestParam(defaultValue = "") String actor, @RequestParam(defaultValue = "") String module,
        @RequestParam(defaultValue = "") String outcome, @RequestParam(defaultValue = "") String trace,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
        @RequestParam(defaultValue = "1") int page) {
        return Result.success(store.list("ERROR".equals(kind) ? "ERROR" : "OPERATION",
            actor, module, outcome, trace, from, to, page));
    }
}

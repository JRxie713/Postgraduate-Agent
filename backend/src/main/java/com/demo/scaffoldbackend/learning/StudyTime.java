package com.demo.scaffoldbackend.learning;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Pure interval rules, independent of the browser clock and deployment timezone. */
public final class StudyTime {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    public static final long HEARTBEAT_TIMEOUT_MS = 75_000;

    private StudyTime() {}

    public record Slice(LocalDate date, long start, long end, long seconds) {}

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    /** MySQL DATETIME returns LocalDateTime; H2 and older drivers may return Timestamp. */
    public static long epochMillis(Object value) {
        if (value instanceof LocalDateTime time) {
            return time.atZone(ZONE).toInstant().toEpochMilli();
        }
        if (value instanceof java.sql.Timestamp time) {
            return time
                .toLocalDateTime()
                .atZone(ZONE)
                .toInstant()
                .toEpochMilli();
        }
        if (value instanceof Instant time) {
            return time.toEpochMilli();
        }
        throw new IllegalArgumentException(
            "Unsupported learning timestamp type: " + (value == null ? "null" : value.getClass().getName())
        );
    }

    public static List<Slice> split(long from, long to) {
        List<Slice> slices = new ArrayList<>();
        while (from + 1000 <= to) {
            LocalDate date = Instant.ofEpochMilli(from).atZone(ZONE).toLocalDate();
            long midnight = date.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
            long end = Math.min(to, midnight);
            long seconds = (end - from) / 1000;
            if (seconds > 0) {
                slices.add(new Slice(date, from, from + seconds * 1000, seconds));
            }
            from = end;
        }
        return slices;
    }

    public static long confirmedEnd(long checkpoint, long now, Long deadline) {
        if (now - checkpoint > HEARTBEAT_TIMEOUT_MS) {
            return checkpoint;
        }
        return Math.max(checkpoint, Math.min(now, deadline == null ? now : deadline));
    }
}

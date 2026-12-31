package Tomato_live.operations;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

public final class OperationsPeriods {

    private static final ZoneId ZONE =
            ZoneId.of("Asia/Kolkata");

    private OperationsPeriods() {}

    public static Instant start(String period) {

        LocalDate today = LocalDate.now(ZONE);

        LocalDate date = switch (
                period.toUpperCase(Locale.ROOT)
        ) {
            case "ALL" -> null;
            case "DAILY" -> today;
            case "WEEKLY" -> today.with(
                    TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
            );
            case "MONTHLY" -> today.withDayOfMonth(1);
            case "YEARLY" -> today.withDayOfYear(1);
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid analytics period"
            );
        };

        return date == null
                ? Instant.EPOCH
                : date.atStartOfDay(ZONE).toInstant();
    }
}
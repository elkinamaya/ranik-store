package co.ranikstore.reports.domain;

import co.ranikstore.reports.service.exception.InvalidReportRequestException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public record ReportDateRange(LocalDate from, LocalDate to, Instant startInclusive, Instant endExclusive) {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Bogota");

    public static ReportDateRange of(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new InvalidReportRequestException("Indica las fechas inicial y final del periodo.");
        }
        if (from.isAfter(to)) {
            throw new InvalidReportRequestException("La fecha inicial debe ser anterior o igual a la fecha final.");
        }
        try {
            return new ReportDateRange(
                    from,
                    to,
                    from.atStartOfDay(BUSINESS_ZONE).toInstant(),
                    to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant());
        } catch (DateTimeException exception) {
            throw new InvalidReportRequestException("El periodo seleccionado no es válido.");
        }
    }
}

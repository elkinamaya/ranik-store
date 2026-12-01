package co.ranikstore.reports.api;

import co.ranikstore.reports.service.exception.InvalidReportPageException;

final class ReportPageRequest {

    private static final int MAX_SIZE = 100;

    private ReportPageRequest() {
    }

    static void validate(int page, int size) {
        if (page < 0) {
            throw new InvalidReportPageException("El número de página no puede ser negativo.");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidReportPageException("El tamaño de página debe estar entre 1 y " + MAX_SIZE + ".");
        }
    }
}

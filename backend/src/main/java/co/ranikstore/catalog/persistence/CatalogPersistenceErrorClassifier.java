package co.ranikstore.catalog.persistence;

import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

public final class CatalogPersistenceErrorClassifier {

    private CatalogPersistenceErrorClassifier() {
    }

    public static boolean isUniqueConstraintViolation(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof SQLiteException sqliteException) {
                return sqliteException.getResultCode() == SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE;
            }
            current = current.getCause();
        }
        return false;
    }
}

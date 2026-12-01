package co.ranikstore.storeconfig.domain;

public enum StoreDateFormat {
    DD_MM_YYYY("DD/MM/YYYY"),
    YYYY_MM_DD("YYYY-MM-DD");

    private final String value;

    StoreDateFormat(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static StoreDateFormat fromValue(String value) {
        for (StoreDateFormat format : values()) {
            if (format.value.equals(value)) return format;
        }
        throw new IllegalArgumentException("El formato de fecha no es válido.");
    }
}

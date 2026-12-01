package co.ranikstore.storeconfig.persistence;

import co.ranikstore.storeconfig.domain.StoreDateFormat;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class StoreDateFormatConverter implements AttributeConverter<StoreDateFormat, String> {

    @Override
    public String convertToDatabaseColumn(StoreDateFormat format) {
        return format == null ? null : format.value();
    }

    @Override
    public StoreDateFormat convertToEntityAttribute(String value) {
        return value == null ? null : StoreDateFormat.fromValue(value);
    }
}

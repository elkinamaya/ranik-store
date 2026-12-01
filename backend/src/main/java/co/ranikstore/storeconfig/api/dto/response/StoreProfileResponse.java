package co.ranikstore.storeconfig.api.dto.response;

import co.ranikstore.storeconfig.persistence.StoreProfile;
import java.time.Instant;

public record StoreProfileResponse(
        String commercialName,
        String phone,
        String whatsapp,
        String address,
        String city,
        String department,
        String receiptDetails,
        String currencyCode,
        String timezone,
        String dateFormat,
        boolean hasLogo,
        Instant updatedAt) {

    public static StoreProfileResponse from(StoreProfile profile) {
        return new StoreProfileResponse(
                profile.getCommercialName(),
                profile.getPhone(),
                profile.getWhatsapp(),
                profile.getAddress(),
                profile.getCity(),
                profile.getDepartment(),
                profile.getReceiptDetails(),
                profile.getCurrencyCode(),
                profile.getTimezone(),
                profile.getDateFormat().value(),
                profile.getLogoRelativePath() != null,
                profile.getUpdatedAt());
    }
}

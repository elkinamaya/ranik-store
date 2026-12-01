package co.ranikstore.storeconfig.service;

import co.ranikstore.storeconfig.api.dto.request.StoreProfileRequest;
import co.ranikstore.storeconfig.api.dto.response.StoreProfileResponse;
import co.ranikstore.storeconfig.domain.StoreDateFormat;
import co.ranikstore.storeconfig.persistence.StoreLogoStorage;
import co.ranikstore.storeconfig.persistence.StoreProfile;
import co.ranikstore.storeconfig.persistence.StoreProfileRepository;
import java.text.Normalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class StoreProfileService {

    private static final Logger logger = LoggerFactory.getLogger(StoreProfileService.class);
    private final StoreProfileRepository profiles;
    private final StoreLogoStorage logos;

    public StoreProfileService(StoreProfileRepository profiles, StoreLogoStorage logos) {
        this.profiles = profiles;
        this.logos = logos;
    }

    @Transactional
    public StoreProfileResponse get() {
        return StoreProfileResponse.from(getOrCreate());
    }

    @Transactional
    public StoreProfileResponse update(StoreProfileRequest request) {
        if (request == null) throw new InvalidStoreProfileDataException("Los datos del perfil son obligatorios.");
        String commercialName = normalizeRequired(request.commercialName(), "El nombre comercial es obligatorio.", 160);
        StoreDateFormat dateFormat;
        try {
            dateFormat = StoreDateFormat.fromValue(request.dateFormat());
        } catch (IllegalArgumentException exception) {
            throw new InvalidStoreProfileDataException("El formato de fecha no es válido.");
        }
        StoreProfile profile = getOrCreate();
        profile.update(
                commercialName,
                normalizeOptional(request.phone(), 40, "El teléfono"),
                normalizeOptional(request.whatsapp(), 40, "El WhatsApp"),
                normalizeOptional(request.address(), 255, "La dirección"),
                normalizeOptional(request.city(), 100, "La ciudad"),
                normalizeOptional(request.department(), 100, "El departamento"),
                normalizeOptional(request.receiptDetails(), 4000, "Los datos para comprobantes"),
                dateFormat);
        return StoreProfileResponse.from(profiles.saveAndFlush(profile));
    }

    @Transactional
    public StoreProfileResponse updateLogo(byte[] bytes, MediaType contentType) {
        StoreProfile profile = getOrCreate();
        String previousPath = profile.getLogoRelativePath();
        String newPath = logos.store(bytes, contentType);
        profile.setLogoRelativePath(newPath);
        try {
            StoreProfileResponse response = StoreProfileResponse.from(profiles.saveAndFlush(profile));
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    String pathToDelete = status == STATUS_COMMITTED ? previousPath : newPath;
                    if (pathToDelete == null) return;
                    try {
                        logos.delete(pathToDelete);
                    } catch (StoreLogoStorageException exception) {
                        logger.error("No se pudo limpiar un archivo de logo reemplazado.", exception);
                    }
                }
            });
            return response;
        } catch (RuntimeException exception) {
            try {
                logos.delete(newPath);
            } catch (StoreLogoStorageException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public StoreLogoStorage.StoredLogo logo() {
        StoreProfile profile = profiles.findBySingletonKey(1)
                .orElseThrow(StoreLogoNotFoundException::new);
        if (profile.getLogoRelativePath() == null) throw new StoreLogoNotFoundException();
        return logos.read(profile.getLogoRelativePath());
    }

    private StoreProfile getOrCreate() {
        return profiles.findBySingletonKey(1).orElseGet(() -> profiles.saveAndFlush(new StoreProfile("Ranik Store")));
    }

    private static String normalizeRequired(String value, String message, int maxLength) {
        String normalized = normalizeOptional(value, maxLength, "El nombre comercial");
        if (normalized == null) throw new InvalidStoreProfileDataException(message);
        return normalized;
    }

    private static String normalizeOptional(String value, int maxLength, String fieldName) {
        if (value == null || value.isBlank()) return null;
        String normalized = Normalizer.normalize(value.strip(), Normalizer.Form.NFKC);
        if (normalized.codePoints().anyMatch(Character::isISOControl)) {
            throw new InvalidStoreProfileDataException("Los campos del perfil no pueden contener caracteres de control.");
        }
        if (normalized.length() > maxLength) {
            throw new InvalidStoreProfileDataException(fieldName + " supera la longitud permitida.");
        }
        return normalized;
    }
}

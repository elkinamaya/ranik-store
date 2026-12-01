package co.ranikstore.storeconfig.api;

import co.ranikstore.storeconfig.api.dto.request.StoreProfileRequest;
import co.ranikstore.storeconfig.api.dto.response.StoreProfileResponse;
import co.ranikstore.storeconfig.persistence.StoreLogoStorage;
import co.ranikstore.storeconfig.service.StoreProfileService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/store-profile")
public class StoreProfileController {

    private final StoreProfileService profiles;

    public StoreProfileController(StoreProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    public StoreProfileResponse get() {
        return profiles.get();
    }

    @PutMapping
    public StoreProfileResponse update(@Valid @RequestBody StoreProfileRequest request) {
        return profiles.update(request);
    }

    @PutMapping(value = "/logo", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public StoreProfileResponse updateLogo(
            @RequestBody byte[] bytes,
            @RequestHeader(HttpHeaders.CONTENT_TYPE) MediaType contentType) {
        return profiles.updateLogo(bytes, contentType);
    }

    @GetMapping("/logo")
    public ResponseEntity<byte[]> logo() {
        StoreLogoStorage.StoredLogo logo = profiles.logo();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(logo.contentType()))
                .cacheControl(CacheControl.noStore())
                .body(logo.bytes());
    }
}

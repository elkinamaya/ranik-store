package co.ranikstore.persistence;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DesktopProbeController {

    @GetMapping("/api/desktop/ping")
    public Map<String, String> ping() {
        return Map.of("status", "ok", "message", "Spring Boot respondió correctamente.");
    }
}

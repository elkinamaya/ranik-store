package co.ranikstore.persistence;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@ConditionalOnProperty(name = "ranik.desktop.session-token")
public class DesktopSessionFilter extends OncePerRequestFilter {

    private static final String SESSION_HEADER = "X-Ranik-Session";
    private final byte[] expectedToken;

    public DesktopSessionFilter(org.springframework.core.env.Environment environment) {
        this.expectedToken = environment.getRequiredProperty("ranik.desktop.session-token")
                .getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return !(path.startsWith("/api/") || path.startsWith("/actuator/"));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String received = request.getHeader(SESSION_HEADER);
        if (received == null || !MessageDigest.isEqual(
                expectedToken, received.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            String timestamp = Instant.now().toString();
            response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"La sesión local no es válida.\","
                    + "\"details\":{},\"timestamp\":\"" + timestamp + "\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }
}

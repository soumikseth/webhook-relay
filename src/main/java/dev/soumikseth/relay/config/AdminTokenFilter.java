package dev.soumikseth.relay.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * Read-only API is public so the dashboard works without a login. Anything
 * that mutates state (create/delete endpoint, replay event) requires the admin
 * token in {@code X-Admin-Token}. Ingest ({@code /in/**}) is intentionally
 * public: that is the point of a webhook receiver.
 */
@Component
public class AdminTokenFilter extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final byte[] expectedToken;

    public AdminTokenFilter(@Value("${relay.admin-token:dev-token}") String adminToken) {
        this.expectedToken = adminToken.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean mutatingApi = request.getRequestURI().startsWith("/api/")
                && !SAFE_METHODS.contains(request.getMethod());
        if (mutatingApi) {
            String provided = request.getHeader("X-Admin-Token");
            if (provided == null || !MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8), expectedToken)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"unauthorized\",\"message\":\"Send a valid X-Admin-Token header.\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}

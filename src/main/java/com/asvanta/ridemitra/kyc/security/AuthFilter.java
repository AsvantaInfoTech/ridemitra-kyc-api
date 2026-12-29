package com.asvanta.ridemitra.kyc.security;

import com.asvanta.ridemitra.kyc.config.KycProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads the bearer token issued by the main RideMitra backend and puts the user id on the request.
 * With JWT_SECRET set, the HS256 signature and expiry are checked. Without it (mock and sandbox
 * only) any token is accepted, so local testing works out of the box.
 */
@Component
public class AuthFilter extends OncePerRequestFilter {

    public static final String USER_ID = "kyc.userId";

    private static final Logger log = LoggerFactory.getLogger(AuthFilter.class);
    private static final List<String> ID_CLAIMS = List.of("userId", "id", "user_id", "sub");

    private final String secret;

    public AuthFilter(KycProperties properties) {
        this.secret = properties.jwtSecret() == null ? "" : properties.jwtSecret();
        if (secret.isBlank()) {
            log.warn("JWT_SECRET is not set: tokens are NOT verified. Use this only for local testing.");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "OPTIONS".equals(request.getMethod())
                || !path.startsWith("/api/")
                || path.equals("/api/health")
                || path.equals("/api/kyc/digilocker/return");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        String userId = header != null && header.startsWith("Bearer ") ? userId(header.substring(7).trim()) : null;
        if (userId == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"success\":false,\"message\":\"Please sign in again.\"}");
            return;
        }
        request.setAttribute(USER_ID, userId);
        chain.doFilter(request, response);
    }

    private String userId(String token) {
        if (token.isEmpty()) {
            return null;
        }
        try {
            String[] parts = token.split("\\.");
            if (parts.length == 3) {
                Map<String, Object> claims = decode(parts[1]);
                if (!secret.isBlank() && !validSignature(parts, claims)) {
                    return null;
                }
                for (String name : ID_CLAIMS) {
                    Object value = claims.get(name);
                    if (value != null) {
                        return value.toString();
                    }
                }
            }
            return secret.isBlank() ? "dev-" + sha256(token).substring(0, 16) : null;
        } catch (RuntimeException | GeneralSecurityException e) {
            return null;
        }
    }

    private boolean validSignature(String[] parts, Map<String, Object> claims) throws GeneralSecurityException {
        if (!"HS256".equals(decode(parts[0]).get("alg"))) {
            return false;
        }
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] expected = mac.doFinal((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        if (!MessageDigest.isEqual(expected, Base64.getUrlDecoder().decode(parts[2]))) {
            return false;
        }
        Object exp = claims.get("exp");
        return !(exp instanceof Number number) || number.longValue() > Instant.now().getEpochSecond();
    }

    private static Map<String, Object> decode(String part) {
        String json = new String(Base64.getUrlDecoder().decode(part), StandardCharsets.UTF_8);
        return JsonParserFactory.getJsonParser().parseMap(json);
    }

    private static String sha256(String value) throws GeneralSecurityException {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}

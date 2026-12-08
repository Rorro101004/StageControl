package com.stagecontrol.identity.security;

import com.stagecontrol.identity.PlatformRole;
import com.stagecontrol.identity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Issues and verifies stateless HS256 JWT access tokens.
 */
@Service
public class JwtService {

    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expirationMs) {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT secret must be at least 32 bytes (256 bits)");
        }
        if (expirationMs <= 0) {
            throw new IllegalStateException("JWT expirationMs must be positive");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.expirationMs = expirationMs;
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("gamerTag", user.getGamerTag())
                .claim("platformRole", user.getPlatformRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMs)))
                .signWith(signingKey)
                .compact();
    }

    public AuthenticatedUser parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String subject = claims.getSubject();
        String email = claims.get("email", String.class);
        String gamerTag = claims.get("gamerTag", String.class);
        String roleClaim = claims.get("platformRole", String.class);
        if (subject == null || email == null || gamerTag == null || roleClaim == null) {
            throw new IllegalArgumentException("Missing required JWT claims");
        }

        return new AuthenticatedUser(
                UUID.fromString(subject),
                email,
                gamerTag,
                PlatformRole.valueOf(roleClaim)
        );
    }

    public long getExpirationMs() {
        return expirationMs;
    }
}

package com.foxtrot.messenger.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;

@Service
public class JwtService {

    private final String secret;
    private final long expirationMs;

    public JwtService(@Value("${jwt.secret}") String secret,
                       @Value("${jwt.expiration}") long expirationMs) {
        this.secret = secret;
        this.expirationMs = expirationMs;
    }

    private Key getSignKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    //  Генерация токена
    public String generateToken(String email, java.util.UUID session) {
        return Jwts.builder()
                .setSubject(email)
                .setId(session.toString())
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(getSignKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    public long lifetimeSeconds() { return expirationMs / 1000; }

    public boolean issuedAfter(Claims claims, java.time.Instant cutoff) {
        Date issuedAt = claims.getIssuedAt();
        return cutoff == null || (issuedAt != null && !issuedAt.toInstant().isBefore(cutoff));
    }

    // Safe extraction that returns null instead of throwing exception on expired token
    public Claims extractAllClaimsIfValid(String token) {
        try {
            return Jwts.parserBuilder()
                    .setSigningKey(getSignKey())
                    .setAllowedClockSkewSeconds(0)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
        } catch (ExpiredJwtException e) {
            return null; // Token is expired but well-formed
        } catch (Exception e) {
            return null; // Token is invalid
        }
    }
}

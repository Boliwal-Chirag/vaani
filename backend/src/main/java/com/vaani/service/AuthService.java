package com.vaani.service;

import com.vaani.dto.AuthResponse;
import com.vaani.dto.LoginRequest;
import com.vaani.dto.RegisterRequest;
import com.vaani.exception.ApiException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private static final long TOKEN_LIFETIME_SECONDS = 43_200;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;

    public AuthService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE email = ?", Integer.class, email) > 0) {
            throw new ApiException("ACCOUNT_EXISTS", "An account with this email already exists", HttpStatus.CONFLICT);
        }

        String businessId = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        String shopName = request.shopName().trim();
        jdbc.update("INSERT INTO businesses (id, name) VALUES (?, ?)", businessId, shopName);
        try {
            jdbc.update("INSERT INTO app_users (id, business_id, email, password_hash) VALUES (?, ?, ?, ?)",
                    userId, businessId, email, passwordEncoder.encode(request.password()));
        } catch (DuplicateKeyException e) {
            throw new ApiException("ACCOUNT_EXISTS", "An account with this email already exists", HttpStatus.CONFLICT);
        }
        return issueToken(userId, email, businessId, shopName);
    }

    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        var users = jdbc.query("""
                SELECT u.id, u.email, u.business_id, u.password_hash, b.name AS shop_name
                FROM app_users u JOIN businesses b ON b.id = u.business_id
                WHERE u.email = ?
                """, (rs, row) -> new UserRow(rs.getString("id"), rs.getString("email"),
                rs.getString("business_id"), rs.getString("password_hash"), rs.getString("shop_name")), email);

        if (users.isEmpty() || !passwordEncoder.matches(request.password(), users.get(0).passwordHash())) {
            throw new ApiException("INVALID_CREDENTIALS", "Email or password is incorrect", HttpStatus.UNAUTHORIZED);
        }
        UserRow user = users.get(0);
        return issueToken(user.id(), user.email(), user.businessId(), user.shopName());
    }

    private AuthResponse issueToken(String userId, String email, String businessId, String shopName) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(userId).issuedAt(now).expiresAt(now.plusSeconds(TOKEN_LIFETIME_SECONDS))
                .claim("email", email).claim("businessId", businessId).claim("shopName", shopName).build();
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new AuthResponse(accessToken, "Bearer", TOKEN_LIFETIME_SECONDS,
                new AuthResponse.Account(userId, email, businessId, shopName));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private record UserRow(String id, String email, String businessId, String passwordHash, String shopName) {}
}

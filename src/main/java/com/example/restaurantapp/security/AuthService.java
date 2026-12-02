package com.example.restaurantapp.security;

import com.example.restaurantapp.dataaccess.AppUserRepository;
import com.example.restaurantapp.dbmodel.AppUser;
import com.example.restaurantapp.request.LoginRequest;
import com.example.restaurantapp.response.LoginResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class AuthService {

    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final Clock clock;
    private final String issuer;
    private final Duration tokenTtl;
    /** Hash checked when the user does not exist, so both failures take the same time. */
    private final String dummyHash;

    public AuthService(AppUserRepository appUserRepository, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder,
                       Clock clock,
                       @Value("${app.security.jwt.issuer}") String issuer,
                       @Value("${app.security.jwt.ttl:1h}") Duration tokenTtl) {
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.clock = clock;
        this.issuer = issuer;
        this.tokenTtl = tokenTtl;
        this.dummyHash = passwordEncoder.encode("not-a-real-password");
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        Optional<AppUser> user = appUserRepository.findByUsernameAndActiveTrue(request.username());
        String hash = user.map(AppUser::getPasswordHash).orElse(dummyHash);
        if (!passwordEncoder.matches(request.password(), hash) || user.isEmpty()) {
            throw new BadCredentialsException("Invalid username or password");
        }
        return new LoginResponse(issueToken(user.get()), "Bearer", tokenTtl.toSeconds());
    }

    private String issueToken(AppUser user) {
        Instant now = clock.instant();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user.getUsername())
                .issuedAt(now)
                .expiresAt(now.plus(tokenTtl))
                .claim(CurrentUser.CLAIM_USER_ID, user.getUserId())
                .claim(CurrentUser.CLAIM_ROLE, user.getRole().name());
        if (user.getCustomerId() != null) {
            claims.claim(CurrentUser.CLAIM_CUSTOMER_ID, user.getCustomerId());
        }
        if (user.getRestaurantId() != null) {
            claims.claim(CurrentUser.CLAIM_RESTAURANT_ID, user.getRestaurantId());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }
}

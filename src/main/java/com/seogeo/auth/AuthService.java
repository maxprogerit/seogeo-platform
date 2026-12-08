package com.seogeo.auth;

import com.seogeo.common.ConflictException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {

    private final TenantRepository tenants;
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final boolean registrationEnabled;

    public AuthService(TenantRepository tenants, AppUserRepository users,
                       PasswordEncoder passwordEncoder, TokenService tokenService,
                       @org.springframework.beans.factory.annotation.Value("${app.auth.registration-enabled:true}")
                       boolean registrationEnabled) {
        this.tenants = tenants;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.registrationEnabled = registrationEnabled;
    }

    /** Public sign-up; can be switched off for a public demo, where only the demo workspace exists. */
    @Transactional
    public AuthDtos.TokenResponse register(AuthDtos.RegisterRequest req) {
        if (!registrationEnabled) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Sign-up is disabled on this demo");
        }
        return createWorkspace(req);
    }

    /** Creates a new tenant (workspace) with its first user as OWNER. */
    @Transactional
    public AuthDtos.TokenResponse createWorkspace(AuthDtos.RegisterRequest req) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Email already registered");
        }
        Tenant tenant = tenants.save(new Tenant(req.companyName().trim()));
        AppUser user = users.save(new AppUser(tenant.getId(), email,
                passwordEncoder.encode(req.password()), Role.OWNER));
        return new AuthDtos.TokenResponse(tokenService.issue(user));
    }

    @Transactional(readOnly = true)
    public AuthDtos.TokenResponse login(AuthDtos.LoginRequest req) {
        AppUser user = users.findByEmailIgnoreCase(req.email().trim())
                .filter(u -> passwordEncoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("bad credentials"));
        return new AuthDtos.TokenResponse(tokenService.issue(user));
    }
}

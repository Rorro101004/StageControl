package com.stagecontrol.identity;

import com.stagecontrol.common.ConflictException;
import com.stagecontrol.common.UnauthorizedException;
import com.stagecontrol.identity.AuthDtos.AuthResponse;
import com.stagecontrol.identity.AuthDtos.LoginRequest;
import com.stagecontrol.identity.AuthDtos.RegisterRequest;
import com.stagecontrol.identity.AuthDtos.UserResponse;
import com.stagecontrol.identity.security.AuthenticatedUser;
import com.stagecontrol.identity.security.JwtService;
import java.util.List;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles public user registration, credential login, and current-user lookup.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            OrganizationMembershipRepository membershipRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        String gamerTag = request.gamerTag().trim();

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Email already registered");
        }
        if (userRepository.existsByGamerTagIgnoreCase(gamerTag)) {
            throw new ConflictException("Gamer tag already taken");
        }

        // Public registration always assigns USER; SUPER_ADMIN is provisioned out-of-band.
        User user = new User(
                null,
                email,
                passwordEncoder.encode(request.password()),
                gamerTag,
                PlatformRole.USER
        );
        User saved = userRepository.save(user);
        return buildAuthResponse(saved);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UnauthorizedException("Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid credentials");
        }
        return buildAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public UserResponse me(AuthenticatedUser principal) {
        if (principal == null) {
            throw new UnauthorizedException("Authentication required");
        }
        User user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));
        List<OrganizationMembership> memberships = membershipRepository.findAllByUserId(user.getId());
        return UserResponse.from(user, memberships);
    }

    private AuthResponse buildAuthResponse(User user) {
        List<OrganizationMembership> memberships = membershipRepository.findAllByUserId(user.getId());
        return new AuthResponse(
                jwtService.generateToken(user),
                "Bearer",
                jwtService.getExpirationMs(),
                UserResponse.from(user, memberships)
        );
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}

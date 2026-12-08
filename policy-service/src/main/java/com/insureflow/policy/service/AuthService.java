package com.insureflow.policy.service;

import com.insureflow.common.security.JwtService;
import com.insureflow.common.security.Role;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.policy.domain.UserEntity;
import com.insureflow.policy.dto.AuthDtos.AuthResponse;
import com.insureflow.policy.dto.AuthDtos.LoginRequest;
import com.insureflow.policy.dto.AuthDtos.RegisterRequest;
import com.insureflow.policy.dto.AuthDtos.UserSummary;
import com.insureflow.policy.repository.UserRepository;
import com.insureflow.policy.web.PolicyExceptionHandler.ConflictException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String identifier = request.usernameOrEmail().trim();
        UserEntity user = userRepository.findByUsernameIgnoreCase(identifier)
                .or(() -> userRepository.findByEmailIgnoreCase(identifier))
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid credentials");
        }
        return toAuthResponse(user);
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase();

        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new ConflictException("Username is already taken");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Email is already registered");
        }

        UserEntity user = new UserEntity();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(Role.CUSTOMER);

        UserEntity saved = userRepository.save(user);
        return toAuthResponse(saved);
    }

    @Transactional(readOnly = true)
    public UserSummary getCurrentUser(UserPrincipal principal) {
        return userRepository.findById(principal.userId())
                .map(this::toUserSummary)
                .orElse(new UserSummary(
                        principal.userId(),
                        principal.username(),
                        principal.email(),
                        principal.username(),
                        principal.role()
                ));
    }

    private AuthResponse toAuthResponse(UserEntity user) {
        UserPrincipal principal = new UserPrincipal(user.getId(), user.getUsername(), user.getEmail(), user.getRole());
        String token = jwtService.generateToken(principal);
        return new AuthResponse(token, "Bearer", jwtService.getExpirationMs(), toUserSummary(user));
    }

    private UserSummary toUserSummary(UserEntity user) {
        return new UserSummary(user.getId(), user.getUsername(), user.getEmail(), user.getFullName(), user.getRole());
    }
}

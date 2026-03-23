package com.allergysafe.backend.auth;

import com.allergysafe.backend.model.AppUser;
import com.allergysafe.backend.repository.AppUserRepository;
import com.allergysafe.backend.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
  private final AppUserRepository appUserRepository;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final AuthRateLimiter authRateLimiter;

  public AuthService(
      AppUserRepository appUserRepository,
      PasswordEncoder passwordEncoder,
      JwtService jwtService,
      AuthRateLimiter authRateLimiter
  ) {
    this.appUserRepository = appUserRepository;
    this.passwordEncoder = passwordEncoder;
    this.jwtService = jwtService;
    this.authRateLimiter = authRateLimiter;
  }

  public AuthResponse register(RegisterRequest request) {
    authRateLimiter.check("register:" + request.email().toLowerCase());
    if (appUserRepository.existsByEmailIgnoreCase(request.email())) {
      throw new IllegalArgumentException("Email is already registered.");
    }
    AppUser user = new AppUser();
    user.setEmail(request.email().trim().toLowerCase());
    user.setPasswordHash(passwordEncoder.encode(request.password()));
    user.setPreferredLanguage(request.preferredLanguage() == null ? "en" : request.preferredLanguage());
    AppUser saved = appUserRepository.save(user);
    String token = jwtService.generateToken(saved);
    return new AuthResponse(token, saved.getEmail(), saved.getPreferredLanguage());
  }

  public AuthResponse login(LoginRequest request) {
    authRateLimiter.check("login:" + request.email().toLowerCase());
    AppUser user = appUserRepository.findByEmailIgnoreCase(request.email().trim())
        .orElseThrow(() -> new IllegalArgumentException("Invalid email or password."));
    if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
      throw new IllegalArgumentException("Invalid email or password.");
    }
    String token = jwtService.generateToken(user);
    return new AuthResponse(token, user.getEmail(), user.getPreferredLanguage());
  }
}

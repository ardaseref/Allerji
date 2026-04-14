package com.allergysafe.backend.auth;

import com.allergysafe.backend.dto.UpdateAllergiesRequest;
import com.allergysafe.backend.dto.UpdateLanguageRequest;
import com.allergysafe.backend.model.AppUser;
import com.allergysafe.backend.repository.AppUserRepository;
import com.allergysafe.backend.security.UserPrincipal;
import jakarta.validation.Valid;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user")
public class UserController {
  private final AppUserRepository appUserRepository;

  public UserController(AppUserRepository appUserRepository) {
    this.appUserRepository = appUserRepository;
  }

  @GetMapping("/me")
  public ResponseEntity<?> me(@AuthenticationPrincipal UserPrincipal principal) {
    if (principal == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    AppUser user = appUserRepository.findById(principal.userId()).orElse(null);
    if (user == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    return ResponseEntity.ok(buildMeResponse(user));
  }

  @PatchMapping("/language")
  public ResponseEntity<?> updateLanguage(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody UpdateLanguageRequest request
  ) {
    if (principal == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    AppUser user = appUserRepository.findById(principal.userId()).orElse(null);
    if (user == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    user.setPreferredLanguage(request.language());
    appUserRepository.save(user);
    return ResponseEntity.ok(buildMeResponse(user));
  }

  @PatchMapping("/allergies")
  public ResponseEntity<?> updateAllergies(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody UpdateAllergiesRequest request
  ) {
    if (principal == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    AppUser user = appUserRepository.findById(principal.userId()).orElse(null);
    if (user == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    List<String> allergies = request.allergies().stream()
        .filter(s -> s != null && !s.isBlank())
        .map(String::trim)
        .toList();
    String joined = String.join("||", allergies);
    if (joined.length() > 500) {
      return ResponseEntity.badRequest().body(Map.of("message", "Too many allergies"));
    }
    user.setSavedAllergies(joined);
    appUserRepository.save(user);
    return ResponseEntity.ok(buildMeResponse(user));
  }

  private MeResponse buildMeResponse(AppUser user) {
    List<String> allergies = user.getSavedAllergies().isBlank()
        ? List.of()
        : Arrays.asList(user.getSavedAllergies().split("\\|\\|"));
    return new MeResponse(user.getId(), user.getEmail(), user.getPreferredLanguage(), allergies);
  }
}

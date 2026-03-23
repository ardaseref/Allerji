package com.allergysafe.backend.auth;

import com.allergysafe.backend.model.AppUser;
import com.allergysafe.backend.repository.AppUserRepository;
import com.allergysafe.backend.security.UserPrincipal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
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
  public ResponseEntity<?> me(Authentication authentication) {
    if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    AppUser user = appUserRepository.findById(principal.userId()).orElse(null);
    if (user == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    return ResponseEntity.ok(buildMeResponse(user));
  }

  @PatchMapping("/language")
  public ResponseEntity<?> updateLanguage(Authentication authentication, @RequestBody Map<String, String> body) {
    if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    String lang = body.getOrDefault("language", "en");
    if (!lang.equals("en") && !lang.equals("tr")) {
      return ResponseEntity.badRequest().body(Map.of("message", "Language must be en or tr"));
    }
    AppUser user = appUserRepository.findById(principal.userId()).orElse(null);
    if (user == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    user.setPreferredLanguage(lang);
    appUserRepository.save(user);
    return ResponseEntity.ok(buildMeResponse(user));
  }

  @PatchMapping("/allergies")
  public ResponseEntity<?> updateAllergies(Authentication authentication, @RequestBody Map<String, Object> body) {
    if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    AppUser user = appUserRepository.findById(principal.userId()).orElse(null);
    if (user == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    Object allergiesObj = body.get("allergies");
    if (allergiesObj instanceof List<?> list) {
      List<String> allergies = list.stream()
          .filter(String.class::isInstance)
          .map(String.class::cast)
          .map(String::trim)
          .filter(s -> !s.isBlank())
          .toList();
      String joined = String.join("||", allergies);
      if (joined.length() > 500) {
        return ResponseEntity.badRequest().body(Map.of("message", "Too many allergies"));
      }
      user.setSavedAllergies(joined);
      appUserRepository.save(user);
      return ResponseEntity.ok(buildMeResponse(user));
    }
    return ResponseEntity.badRequest().body(Map.of("message", "allergies must be an array"));
  }

  private MeResponse buildMeResponse(AppUser user) {
    List<String> allergies = user.getSavedAllergies().isBlank()
        ? List.of()
        : Arrays.asList(user.getSavedAllergies().split("\\|\\|"));
    return new MeResponse(user.getId(), user.getEmail(), user.getPreferredLanguage(), allergies);
  }
}

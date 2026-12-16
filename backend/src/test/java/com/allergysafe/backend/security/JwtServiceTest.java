package com.allergysafe.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.allergysafe.backend.model.AppUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class JwtServiceTest {

  private static final String TEST_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

  private AppUser sampleUser() {
    AppUser user = new AppUser();
    ReflectionTestUtils.setField(user, "id", 42L);
    user.setEmail("alice@example.com");
    user.setPreferredLanguage("en");
    return user;
  }

  @Test
  void generatesAndParsesValidTokenClaims() {
    JwtService jwtService = new JwtService(TEST_SECRET, 60_000L);
    String token = jwtService.generateToken(sampleUser());

    Claims claims = jwtService.parseClaims(token);
    assertEquals("42", claims.getSubject());
    assertEquals("alice@example.com", claims.get("email", String.class));
    assertEquals("en", claims.get("lang", String.class));
  }

  @Test
  void rejectsTokenSignedWithDifferentSecret() {
    JwtService issuer = new JwtService(TEST_SECRET, 60_000L);
    JwtService verifier = new JwtService("fedcba9876543210fedcba9876543210fedcba9876543210", 60_000L);
    String token = issuer.generateToken(sampleUser());

    assertThrows(SignatureException.class, () -> verifier.parseClaims(token));
  }

  @Test
  void rejectsExpiredToken() {
    JwtService jwtService = new JwtService(TEST_SECRET, -1_000L);
    String token = jwtService.generateToken(sampleUser());

    assertThrows(ExpiredJwtException.class, () -> jwtService.parseClaims(token));
  }
}

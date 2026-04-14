# AllergySafe Project — Full Code Audit & Fix Guide

> Comprehensive list of every mistake, malpractice, and bad habit found across **frontend** and **backend**, with exact file paths and step-by-step instructions to fix each one.

---

## Table of Contents

1. [Security Issues (Critical)](#1-security-issues-critical)
2. [Backend Malpractices](#2-backend-malpractices)
3. [Frontend Bad Habits](#3-frontend-bad-habits)
4. [CSS Issues](#4-css-issues)
5. [PWA / Service Worker Issues](#5-pwa--service-worker-issues)
6. [Configuration & DevOps](#6-configuration--devops)
7. [.env File Created](#7-env-file-created)

---

## 1. Security Issues (Critical)

### 1.1 — JWT Secret Has a Hardcoded Default Fallback

**File:** [application.properties](file:///d:/BenimProje/backend/src/main/resources/application.properties#L5)

```properties
app.jwt.secret=${JWT_SECRET:change_this_in_production_to_a_long_random_secret_value_32_chars_min}
```

**Problem:** The default fallback value is a readable English sentence. If `JWT_SECRET` env var is missing, the app runs with a guessable key. Any attacker can sign arbitrary JWTs.

**Fix:** Remove the default entirely so the app **fails to start** if the variable is missing:

```diff
-app.jwt.secret=${JWT_SECRET:change_this_in_production_to_a_long_random_secret_value_32_chars_min}
+app.jwt.secret=${JWT_SECRET}
```

---

### 1.2 — H2 Console Exposed in Production

**File:** [application.properties](file:///d:/BenimProje/backend/src/main/resources/application.properties#L16-L17)

```properties
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console
```

**Problem:** The H2 web console is enabled unconditionally. Attackers can browse/modify the entire database. [SecurityConfig](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/security/SecurityConfig.java#12-40) also `permitAll()` on `/h2-console/**`.

**Fix:**
1. Disable in production — use Spring profiles:

```diff
-spring.h2.console.enabled=true
+spring.h2.console.enabled=${H2_CONSOLE_ENABLED:false}
```

2. In [SecurityConfig.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/security/SecurityConfig.java#L27), remove `/h2-console/**` from `permitAll()`:

```diff
-.requestMatchers("/api/auth/**", "/api/venues/analyze", "/v3/api-docs/**", "/swagger-ui/**", "/h2-console/**").permitAll()
+.requestMatchers("/api/auth/**", "/api/venues/analyze", "/v3/api-docs/**", "/swagger-ui/**").permitAll()
```

---

### 1.3 — Swagger UI Exposed in Production

**File:** [SecurityConfig.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/security/SecurityConfig.java#L27)

**Problem:** `/v3/api-docs/**` and `/swagger-ui/**` are `permitAll()`. API documentation leaks internal endpoints.

**Fix:** Gate behind a profile, or remove from production. At minimum:

```properties
# application.properties — add
springdoc.swagger-ui.enabled=${SWAGGER_ENABLED:false}
```

---

### 1.4 — JWT Token Stored in `localStorage`

**File:** [store.js](file:///d:/BenimProje/js/store.js#L2)

```js
token: localStorage.getItem("allergysafe.token") || "",
```

**Problem:** `localStorage` is accessible to any XSS payload — token theft becomes trivial.

**Fix (recommended approach for SPA):**
- Short-term: Keep as-is but add rigorous Content-Security-Policy headers and sanitize all dynamic content.
- Long-term: Switch to HTTP-only cookies for JWT storage, set via `Set-Cookie` from the backend.

---

### 1.5 — API Key Leaked in URL Query Parameter

**File:** [GeminiVenueService.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/service/GeminiVenueService.java#L80)

```java
String uri = "/v1beta/models/" + model + ":generateContent?key=" + apiKey;
```

**Problem:** API key in URL is logged by proxies, CDNs, and browser history. If the Gemini API supports header-based auth, use that instead.

**Fix:** Check if Gemini supports `Authorization: Bearer <key>` header and switch. If not, at minimum ensure the backend URL is never exposed to clients.

---

### 1.6 — No Password Strength Enforcement on Frontend

**File:** [index.html](file:///d:/BenimProje/index.html#L67)

```html
<input id="authPassword" type="password" placeholder="Password" ...>
```

**Problem:** Users can submit empty or trivially short passwords. Backend requires min 8 chars but frontend shows no feedback.

**Fix:** Add `minlength="8"` attribute and JS validation before submit:

```html
<input id="authPassword" type="password" placeholder="Password" minlength="8" ...>
```

In [main.js](file:///d:/BenimProje/js/main.js) `registerBtn` handler, add:
```js
if (passEl.value.length < 8) {
  showToast(t(state.language, "passwordTooShort"), "error");
  return;
}
```

---

### 1.7 — [JwtAuthFilter](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/security/JwtAuthFilter.java#17-55) Swallows All Exceptions Silently

**File:** [JwtAuthFilter.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/security/JwtAuthFilter.java#L48)

```java
} catch (Exception ignored) {
    SecurityContextHolder.clearContext();
}
```

**Problem:** Swallowing exceptions hides bugs, expired token issues, and potential attacks. No logging exists.

**Fix:**

```diff
-} catch (Exception ignored) {
+} catch (Exception ex) {
+    log.debug("JWT authentication failed: {}", ex.getMessage());
     SecurityContextHolder.clearContext();
 }
```

Add a logger field:
```java
private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(JwtAuthFilter.class);
```

---

### 1.8 — H2 Database with Empty Password

**File:** [application.properties](file:///d:/BenimProje/backend/src/main/resources/application.properties#L13)

```properties
spring.datasource.password=
```

**Problem:** The database has no password. Combined with the exposed H2 console, this is a critical risk.

**Fix:** Set a database password via env var:

```diff
-spring.datasource.password=
+spring.datasource.password=${DB_PASSWORD:}
```

---

## 2. Backend Malpractices

### 2.1 — `System.out.println` / `System.err.println` Instead of Logger

**File:** [PlacesService.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/service/PlacesService.java) — **13 occurrences**

**Problem:** `System.out/err` bypasses log levels, log rotation, and structured logging. Unprofessional and hard to filter in production.

**Fix:** Replace all with SLF4J logger:

```java
private static final Logger log = LoggerFactory.getLogger(PlacesService.class);

// Replace:
System.out.println("[PlacesService] ...");
// With:
log.info("...");

// Replace:
System.err.println("[PlacesService] ...");
// With:
log.error("...");
```

---

### 2.2 — [AuthRateLimiter](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/auth/AuthRateLimiter.java#8-39) Memory Leak

**File:** [AuthRateLimiter.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/auth/AuthRateLimiter.java#L12)

```java
private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
```

**Problem:** Buckets are never evicted. Over time, the map grows unboundedly — a memory leak. Each unique email creates a permanent entry.

**Fix:** Add a scheduled cleanup or use a bounded cache (e.g., Caffeine with TTL):

```java
@Scheduled(fixedRate = 120_000)
public void cleanup() {
    long now = Instant.now().getEpochSecond();
    buckets.entrySet().removeIf(e -> now - e.getValue().windowStart > WINDOW_SECONDS * 2);
}
```

Don't forget to add `@EnableScheduling` to the main application class.

---

### 2.3 — Rate Limiter Throws `IllegalArgumentException`

**File:** [AuthRateLimiter.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/auth/AuthRateLimiter.java#L24)

**Problem:** Rate limiting errors return HTTP 400 (via [ApiExceptionHandler](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/controller/ApiExceptionHandler.java#10-26) catching `IllegalArgumentException`) instead of HTTP 429 Too Many Requests.

**Fix:** Create a dedicated `RateLimitException` class:

```java
public class RateLimitException extends RuntimeException {
    public RateLimitException(String message) { super(message); }
}
```

Add handler in [ApiExceptionHandler](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/controller/ApiExceptionHandler.java#10-26):
```java
@ExceptionHandler(RateLimitException.class)
public ResponseEntity<Map<String, String>> handleRateLimit(RateLimitException ex) {
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("message", ex.getMessage()));
}
```

---

### 2.4 — Duplicated Auth Check Boilerplate in Every Controller

**Files:** [UserController.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/auth/UserController.java), [SavedVenueController.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/controller/SavedVenueController.java)

**Problem:** Every method manually checks `authentication == null || !(... instanceof UserPrincipal)`. This is duplicated 6+ times.

**Fix:** Since these endpoints already require authentication via [SecurityConfig](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/security/SecurityConfig.java#12-40), use `@AuthenticationPrincipal`:

```java
@GetMapping("/me")
public ResponseEntity<?> me(@AuthenticationPrincipal UserPrincipal principal) {
    if (principal == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    // use principal.userId() directly
}
```

Or better — create a `@CurrentUser` annotation with a resolver.

---

### 2.5 — [UserController](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/auth/UserController.java#18-92) Uses Raw `Map<String, Object>` for Request Bodies

**File:** [UserController.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/auth/UserController.java#L40-L58)

**Problem:** `@RequestBody Map<String, String>` and `Map<String, Object>` have no validation and no documentation. The contract is invisible.

**Fix:** Create proper DTOs:

```java
public record UpdateLanguageRequest(@NotBlank @Pattern(regexp = "en|tr") String language) {}
public record UpdateAllergiesRequest(@NotNull List<@NotBlank String> allergies) {}
```

---

### 2.6 — [VenueRecommendation](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/dto/VenueRecommendation.java#5-26) Record Has Too Many Parameters (18 fields)

**File:** [VenueRecommendation.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/dto/VenueRecommendation.java)

**Problem:** 18-field record constructor is error-prone. Callers can easily swap arguments.

**Fix:** Use a Builder pattern or group related fields into sub-records:

```java
public record LocationInfo(String placeId, String googleMapsUrl, double lat, double lng, double rating, int userRatingCount) {}
public record VenueRecommendation(String venueName, String venueType, ..., LocationInfo location) {}
```

---

### 2.7 — Saving Allergies as Pipe-Delimited String in Database

**File:** [AppUser.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/model/AppUser.java#L27-L28)

```java
@Column(name = "saved_allergies", nullable = false, length = 500)
private String savedAllergies = "";
```

**Problem:** Storing a list as `"Gluten||Peanuts||Dairy"` violates 1NF. Searching, filtering, and reporting on individual allergies becomes complex.

**Fix (ideal):** Create a normalized `user_allergy` join table. If sticking with H2, at minimum use a JSON column.

---

### 2.8 — Safety Tips Also Stored as Pipe-Delimited String

**File:** [SavedVenue.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/model/SavedVenue.java#L41-L42)

**Problem:** Same issue as allergies. Use `@ElementCollection` or a separate table.

---

### 2.9 — `GeminiVenueService.analyze()` Is 120+ Lines of Mixed Concerns

**File:** [GeminiVenueService.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/service/GeminiVenueService.java#L52-L120)

**Problem:** The [analyze()](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/service/GeminiVenueService.java#52-121) method handles OSM lookup, prompt building, HTTP calls with retry/fallback, JSON parsing, and result merging all in one method. Very hard to test.

**Fix:** Extract into smaller services/methods:
- `PromptBuilder` — builds RAG or legacy prompt
- `GeminiClient` — handles HTTP calls and model fallback
- `ResponseParser` — parses and merges results
- [GeminiVenueService](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/service/GeminiVenueService.java#21-439) — orchestrates the above

---

### 2.10 — No Unit Tests

**Problem:** There are zero test files in the project. The `spring-boot-starter-test` dependency exists but no tests are written.

**Fix:** Add tests at minimum for:
- [AuthService](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/auth/AuthService.java#9-53) (register, login, duplicate email)
- [JwtService](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/security/JwtService.java#13-45) (token generation, parsing, expiry)
- [SavedVenueService](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/service/SavedVenueService.java#14-95) (save, list, unsave)
- [GeminiVenueService](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/service/GeminiVenueService.java#21-439) (parsing logic, risk normalization)

---

### 2.11 — `.block()` on Reactive Calls Without Timeout Fallback

**File:** [GeminiVenueService.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/service/GeminiVenueService.java#L89)

```java
.timeout(Duration.ofSeconds(30))
.block();
```

**Problem:** `.block()` on a request thread ties up a Tomcat thread. With 200 concurrent requests, the server becomes unresponsive. Also, `timeout` throws `TimeoutException` which is caught by the generic `catch (Exception ex)` and kills the fallback chain.

**Fix:** Either make the controller reactive (return `Mono<AnalyzeResponse>`) or at minimum handle `TimeoutException` specifically.

---

### 2.12 — [PlaceResult](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/dto/PlaceResult.java#9-20) Javadoc Says "Google Places API" But Uses OpenStreetMap

**File:** [PlaceResult.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/dto/PlaceResult.java#L7)

```java
* Represents a single place result from Google Places API Text Search.
```

**Problem:** Misleading documentation. The project uses Nominatim/Overpass (OpenStreetMap).

**Fix:** Update the Javadoc:

```java
/** Represents a single place result from OpenStreetMap (Nominatim + Overpass). */
```

---

### 2.13 — [CorsConfig](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/config/CorsConfig.java#11-30) Allows `localhost` Origins in Production

**File:** [CorsConfig.java](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/config/CorsConfig.java#L16)

**Problem:** Default origins include `localhost`. In production, CORS should only allow the real domain.

**Fix:** Ensure the `ALLOWED_ORIGINS` env var is set to the production domain in deployment.

---

## 3. Frontend Bad Habits

### 3.1 — Hardcoded API Base URL

**File:** [api.js](file:///d:/BenimProje/js/api.js#L1)

```js
const API_BASE = "http://localhost:8080";
```

**Problem:** Every deployment requires editing source code. Different environments (dev, staging, prod) can't be configured.

**Fix:** Read from a config or derive from `window.location`:

```js
const API_BASE = window.__API_BASE__ || (location.hostname === 'localhost'
  ? 'http://localhost:8080'
  : `${location.origin}`);
```

Or serve a `/config.js` from the backend.

---

### 3.2 — `innerHTML` Used for Dynamic Content

**File:** [autocomplete.js](file:///d:/BenimProje/js/autocomplete.js#L111), [recent-searches.js](file:///d:/BenimProje/js/recent-searches.js#L61)

```js
list.innerHTML = "";
container.innerHTML = "";
```

**Problem:** Although these specific usages set to empty string (safe), using `innerHTML` is a bad habit that can lead to XSS vulnerabilities if values are later assigned.

**Fix:** Use `replaceChildren()` consistently (which [ui.js](file:///d:/BenimProje/js/ui.js) already does correctly):

```diff
-list.innerHTML = "";
+list.replaceChildren();
```

---

### 3.3 — [share.js](file:///d:/BenimProje/js/share.js) Uses Wrong Language Code Check

**File:** [share.js](file:///d:/BenimProje/js/share.js#L17)

```js
const isRu = lang === "tr";
```

**Problem:** Variable named `isRu` (suggesting Russian) but checks for Turkish (`"tr"`). Misleading.

**Fix:**

```diff
-const isRu = lang === "tr";
+const isTr = lang === "tr";
```

Update all references from `isRu` → `isTr`.

---

### 3.4 — [share.js](file:///d:/BenimProje/js/share.js) Hardcodes Translations Instead of Using [i18n.js](file:///d:/BenimProje/js/i18n.js)

**File:** [share.js](file:///d:/BenimProje/js/share.js#L19-L43)

**Problem:** Manually writes Turkish/English strings like `"Paylasim basarili!"` (missing special Turkish chars) instead of using the centralized [t()](file:///d:/BenimProje/js/i18n.js#149-152) function. Duplicates translation logic.

**Fix:** Import and use [t()](file:///d:/BenimProje/js/i18n.js#149-152):

```js
import { t } from "./i18n.js";
// ...
showToast(t(lang, "shareSuccess"), "success");
```

---

### 3.5 — No Input Sanitization / Validation on Frontend

**File:** [main.js](file:///d:/BenimProje/js/main.js#L220-L221)

```js
const location = locationInput.value.trim();
const allergies = selectedAllergies();
```

**Problem:** Only checks for empty. No max length check, no character validation. Extremely long values could abuse the Gemini API or cause UI issues.

**Fix:** Add length limits:

```js
if (location.length > 120) {
  showToast("Location is too long", "error");
  return;
}
```

---

### 3.6 — [ui.js](file:///d:/BenimProje/js/ui.js) Hardcodes English Strings

**File:** [ui.js](file:///d:/BenimProje/js/ui.js#L90-L91)

```js
badge.textContent = "✓ Verified Location";
```

And line 229:
```js
analysisTitle.textContent = "🤖 AI Allergy Analysis";
```

And line 273:
```js
addrTitle.textContent = "📍 Address";
```

**Problem:** These are English-only strings in a bilingual app. Not using the [t()](file:///d:/BenimProje/js/i18n.js#149-152) i18n function.

**Fix:** Add translation keys and use [t(lang, ...)](file:///d:/BenimProje/js/i18n.js#149-152):

```js
badge.textContent = t(lang, "verifiedLocation");
analysisTitle.textContent = t(lang, "aiAnalysisTitle");
addrTitle.textContent = t(lang, "addressTitle");
```

Add corresponding keys to both [en](file:///d:/BenimProje/js/store.js#16-24) and [tr](file:///d:/BenimProje/backend/src/main/java/com/allergysafe/backend/model/SavedVenue.java#75-76) in [i18n.js](file:///d:/BenimProje/js/i18n.js).

---

### 3.7 — [router.js](file:///d:/BenimProje/js/router.js) Caches Route and Prevents Re-Render

**File:** [router.js](file:///d:/BenimProje/js/router.js#L54)

```js
if (path === current) return;
```

**Problem:** If you're already on `/results` and new data loads, navigating to `/results` again does nothing — the results page won't re-render.

**Fix:**

```diff
-if (path === current) return;
+// Allow re-resolving if the path is the same (e.g., after new search)
+// if (path === current) return;
 current = path;
```

Or better, expose a [refresh()](file:///d:/BenimProje/js/main.js#88-103) function.

---

### 3.8 — Missing `rel="noopener noreferrer"` on Some External Links

**File:** [ui.js](file:///d:/BenimProje/js/ui.js#L292)

```js
mapsLink.rel = "noreferrer noopener";
```

This link is correct, but reviews are also dynamically generated without `rel` attributes in the card view. Verify all dynamically generated `<a>` tags include `rel="noreferrer noopener"`.

---

### 3.9 — Event Listeners Not Cleaned Up

**Problem:** In [renderVenues()](file:///d:/BenimProje/js/ui.js#94-170) and [renderVenueDetail()](file:///d:/BenimProje/js/ui.js#171-305), new event listeners are created every time a re-render occurs but `replaceChildren()` only removes DOM nodes, not listeners on external objects.

**Fix:** This is already partially handled by `replaceChildren()` removing the DOM. But if any listeners are attached to `document` or `window`, they should be cleaned up. Review for leaks in autocomplete's `document.addEventListener("click", ...)`.

---

### 3.10 — [main.js](file:///d:/BenimProje/js/main.js) Has Side Effects at Module Level

**File:** [store.js](file:///d:/BenimProje/js/store.js#L2)

```js
token: localStorage.getItem("allergysafe.token") || "",
```

**Problem:** `localStorage` is read at import time. If `localStorage` throws (private browsing in some browsers), the entire module fails silently.

**Fix:** Wrap in try-catch:

```js
function getStoredToken() {
  try { return localStorage.getItem("allergysafe.token") || ""; }
  catch { return ""; }
}

export const state = {
  token: getStoredToken(),
  // ...
};
```

---

### 3.11 — Rating Stars Use Emoji Instead of Scalable Icons

**File:** [ui.js](file:///d:/BenimProje/js/ui.js#L50)

```js
star.textContent = "⭐";
```

**Problem:** Emoji rendering varies by OS/browser. They can't be styled (color, size) consistently. They may appear differently on Android vs iOS vs Windows.

**Fix:** Use SVG icons or CSS-based stars for consistent rendering.

---

### 3.12 — `venue.riskLevel` Not Translated in Card/Detail Views

**File:** [ui.js](file:///d:/BenimProje/js/ui.js#L143)

```js
risk.textContent = `${venue.riskLevel} Risk`;
```

**Problem:** "Low Risk", "Medium Risk", "High Risk" are always in English even when Turkish is selected.

**Fix:** Add translation keys `riskLow`, `riskMedium`, `riskHigh` and use:

```js
risk.textContent = t(lang, `risk${venue.riskLevel}`);
```

---

## 4. CSS Issues

### 4.1 — Duplicate `.is-hidden` Rule

**File:** [style.css](file:///d:/BenimProje/style.css#L73-L75) and [style.css](file:///d:/BenimProje/style.css#L501-L503)

```css
/* Line 73 */
.is-hidden { display: none !important; }
/* Line 501 */
.is-hidden { display: none !important; }
```

**Fix:** Remove the duplicate on line 501-503.

---

### 4.2 — Duplicate `@keyframes fadeIn` Declaration

**File:** [style.css](file:///d:/BenimProje/style.css#L985-L988) and [style.css](file:///d:/BenimProje/style.css#L1405-L1408)

**Problem:** `fadeIn` is defined twice with slightly different `translateY` values (one uses `-4px`, the other `8px`). The second one silently overrides the first. Some elements using `fadeIn` may jump in unexpected directions.

**Fix:** Remove one and use a consistent value across the codebase.

---

### 4.3 — `.lang-switch select` Defined Twice

**File:** [style.css](file:///d:/BenimProje/style.css#L174-L183) and [style.css](file:///d:/BenimProje/style.css#L1218-L1229)

**Problem:** The select is styled in both the Language Switch section and the Navigation Bar section. These compete.

**Fix:** Consolidate into a single rule block.

---

### 4.4 — `!important` Used on Non-Override Utilities

**File:** [style.css](file:///d:/BenimProje/style.css#L74)

**Problem:** `.is-hidden` uses `!important`. While acceptable for utility classes, using it excessively leads to specificity wars. Use sparingly.

---

### 4.5 — No CSS `prefers-reduced-motion` Support

**Problem:** Users who prefer reduced motion still get all animations (shimmer, slideDown, fadeIn, toastIn, spinner).

**Fix:** Add:

```css
@media (prefers-reduced-motion: reduce) {
  *, *::before, *::after {
    animation-duration: 0.01ms !important;
    animation-iteration-count: 1 !important;
    transition-duration: 0.01ms !important;
  }
}
```

---

## 5. PWA / Service Worker Issues

### 5.1 — Service Worker Doesn't Cache [router.js](file:///d:/BenimProje/js/router.js)

**File:** [sw.js](file:///d:/BenimProje/sw.js#L7-L21)

**Problem:** `STATIC_ASSETS` list includes all JS files except [router.js](file:///d:/BenimProje/js/router.js). Offline access will break due to the missing module.

**Fix:**

```diff
 const STATIC_ASSETS = [
   "/index.html",
   "/style.css",
   "/js/main.js",
   "/js/api.js",
   "/js/i18n.js",
   "/js/store.js",
   "/js/ui.js",
   "/js/toast.js",
   "/js/theme.js",
   "/js/autocomplete.js",
   "/js/recent-searches.js",
   "/js/share.js",
+  "/js/router.js",
   "/manifest.json"
 ];
```

---

### 5.2 — Service Worker Icon Assets Not Cached

**Problem:** [icons/icon-192.png](file:///d:/BenimProje/icons/icon-192.png) and [icons/icon-512.png](file:///d:/BenimProje/icons/icon-512.png) are not in the asset list. The PWA's icon won't load offline.

**Fix:** Add them to `STATIC_ASSETS`:

```js
"/icons/icon-192.png",
"/icons/icon-512.png",
```

---

### 5.3 — Service Worker Uses a Network-First Strategy for Static Assets

**Problem:** Network-first means every page load hits the network even for static files that rarely change. Wastes bandwidth and slows page load.

**Fix:** Use **Cache-First** for static assets and **Network-First** only for HTML:

```js
// In fetch handler, check if request URL matches a static asset
const isStatic = STATIC_ASSETS.some(a => event.request.url.endsWith(a));
if (isStatic) {
  event.respondWith(
    caches.match(event.request).then(cached => cached || fetch(event.request))
  );
} else {
  // network-first for HTML
}
```

---

### 5.4 — Cache Version Never Incremented

**File:** [sw.js](file:///d:/BenimProje/sw.js#L6)

```js
const CACHE_NAME = "allergysafe-v1";
```

**Problem:** When you deploy new code, the cache name stays the same, so the old cache is never cleared. Users see stale code.

**Fix:** Use a version counter or content hash that you bump on each deploy. Consider automating this in your build step.

---

## 6. Configuration & DevOps

### 6.1 — [.env](file:///d:/BenimProje/backend/.env) Not in Root [.gitignore](file:///d:/BenimProje/.gitignore)

**File:** [.gitignore](file:///d:/BenimProje/.gitignore)

**Problem:** The root [.gitignore](file:///d:/BenimProje/.gitignore) doesn't exclude [.env](file:///d:/BenimProje/backend/.env) files. Although [backend/.gitignore](file:///d:/BenimProje/backend/.gitignore) exists, the root one should also protect against accidental commits.

**Fix:** Add to root [.gitignore](file:///d:/BenimProje/.gitignore):

```diff
+# Environment secrets
+.env
+.env.local
+.env.production
```

---

### 6.2 — No `application-prod.properties` / Profile Separation

**Problem:** All config lives in one [application.properties](file:///d:/BenimProje/backend/src/main/resources/application.properties). H2, debug settings, and swagger are always enabled.

**Fix:** Create `application-prod.properties`:

```properties
spring.h2.console.enabled=false
springdoc.swagger-ui.enabled=false
spring.datasource.url=jdbc:postgresql://${DB_HOST}:${DB_PORT}/${DB_NAME}
```

---

### 6.3 — Using H2 for Production Data

**Problem:** H2 is a file-based embedded database. Not suitable for any deployment with concurrent access or data durability requirements.

**Fix:** Add a PostgreSQL or MySQL driver and use environment-based database URL for production.

---

### 6.4 — Frontend Has No Build/Minification Pipeline

**Problem:** Raw JS, CSS, and HTML are served directly. No minification, no bundling, no tree-shaking.

**Fix:** Add a minimal build tool (Vite or esbuild) to:
- Bundle and minify JS/CSS
- Generate content hashes for cache busting
- Create a proper production build

---

### 6.5 — [manifest.json](file:///d:/BenimProje/manifest.json) Icons Are Same Image at Different Declared Sizes

**File:** [icons/](file:///d:/BenimProje/icons)

**Problem:** [icon-192.png](file:///d:/BenimProje/icons/icon-192.png) and [icon-512.png](file:///d:/BenimProje/icons/icon-512.png) are both **13,864 bytes** — they're the same file. A 192x192 image being 14KB while a 512x512 image is also 14KB indicates they're identical.

**Fix:** Generate proper sized icons (192x192 and 512x512) from a source SVG.

---

## 7. .env File Created

A [.env](file:///d:/BenimProje/backend/.env) file has been created at [backend/.env](file:///d:/BenimProje/backend/.env) with generated values:

```
GEMINI_API_KEY=<generated-placeholder>
ALLOWED_ORIGINS=http://127.0.0.1:5500,http://localhost:5500,http://localhost:3000
JWT_SECRET=<64-char-random-string>
JWT_EXPIRATION_MS=604800000
```

> [!CAUTION]
> Replace `GEMINI_API_KEY` with your real Gemini API key from [Google AI Studio](https://aistudio.google.com/apikey). The generated value is a placeholder.

> [!IMPORTANT]
> Add [backend/.env](file:///d:/BenimProje/backend/.env) to your root [.gitignore](file:///d:/BenimProje/.gitignore) immediately to prevent accidental commit of secrets.

---

## Summary

| Category | Count |
|---|---|
| 🔴 Critical Security | 8 |
| 🟠 Backend Malpractice | 13 |
| 🟡 Frontend Bad Habit | 12 |
| 🔵 CSS Issues | 5 |
| ⚪ PWA Issues | 4 |
| ⚙️ Config/DevOps | 5 |
| **Total** | **47** |

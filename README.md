# Allerji

A full-stack food-allergy venue risk analysis web application combining OpenStreetMap geographic data with Google Gemini inference, backed by a Spring Boot 3.3.5 REST API and a Progressive Web App (PWA) frontend.

## Architecture

- **Venue Retrieval & Prompt Grounding (`PlacesService.java`, `GeminiVenueService.java`):**
  1. Geocodes the requested location via OpenStreetMap Nominatim.
  2. Queries Overpass API (3 mirror endpoints with `1800 m` / `900 m` radius and Nominatim text fallback) to extract real venues and dietary/cuisine tags (`diet:gluten_free`, `diet:vegan`, `diet:dairy_free`, `diet:nut_free`, `cuisine`).
  3. Injects retrieved OpenStreetMap venue metadata into a structured JSON prompt for Google Gemini (`gemini-2.5-flash-lite` -> `gemini-2.5-flash` -> `gemini-2.5-pro` fallback chain on HTTP `400`/`404`/`429`/`5xx`).
- **Security & Persistence (`SecurityConfig.java`, `JwtService.java`, `AuthRateLimiter.java`):**
  - Stateless HMAC-SHA256 JWT authentication (`io.jsonwebtoken:jjwt` 0.12.6) and BCrypt password hashing.
  - Per-key sliding-window rate limiter on authentication (`12` requests per `60 s`) with `@Scheduled` stale-bucket cleanup every `120 s`.
  - Schema versioning with Flyway (`V1`–`V4` SQL migrations) on H2 (PostgreSQL compatibility mode) for local runs and `application-prod.properties` for PostgreSQL deployment.
- **Frontend (`index.html`, `js/`, `sw.js`, `manifest.json`):**
  - Vanilla ES-module SPA (`11` JS modules) with hash routing, client-side state store, EN/TR localization (`i18n.js`), and Service Worker (`allerji-v2`) static-asset caching.

## REST API Endpoints (10)

| Method | Path | Auth | Handler |
|---|---|---|---|
| `POST` | `/api/auth/register` | Public | `AuthController.register` |
| `POST` | `/api/auth/login` | Public | `AuthController.login` |
| `GET` | `/api/user/me` | JWT | `UserController.me` |
| `PATCH` | `/api/user/language` | JWT | `UserController.updateLanguage` |
| `PATCH` | `/api/user/allergies` | JWT | `UserController.updateAllergies` |
| `GET` | `/api/saved-venues` | JWT | `SavedVenueController.list` |
| `POST` | `/api/saved-venues` | JWT | `SavedVenueController.save` |
| `DELETE` | `/api/saved-venues/{venueKey}` | JWT | `SavedVenueController.unsave` |
| `POST` | `/api/venues/analyze` | Public | `VenueAnalysisController.analyze` |
| `GET` | `/api/venues/details/{placeId}` | Public | `VenueAnalysisController.getDetails` |

## Tech Stack

- **Backend:** Java 17, Spring Boot 3.3.5 (Web, Security, Validation, Data JPA, WebFlux `WebClient`), Flyway, H2, PostgreSQL JDBC Driver, JJWT 0.12.6, SpringDoc OpenAPI 2.6.0, `spring-dotenv` 4.0.0
- **Frontend:** Vanilla JavaScript (ES Modules), HTML5, CSS3, PWA (`manifest.json`, `sw.js`)
- **External APIs:** OpenStreetMap (Nominatim, Overpass API), Google Gemini REST API (`generativelanguage.googleapis.com`)

## Setup and Run Locally

1. Configure environment variables in `backend/.env` using `backend/.env.example`:
```env
GEMINI_API_KEY=your_real_gemini_api_key_here
ALLOWED_ORIGINS=http://127.0.0.1:5500,http://localhost:5500
JWT_SECRET=replace_with_a_long_random_secret_at_least_32_chars
JWT_EXPIRATION_MS=604800000
```

2. Start the backend (`http://localhost:8080`, H2 file DB with Flyway migrations):
```bash
cd backend
mvn spring-boot:run
```

3. Serve the frontend over HTTP (required for ES modules and Service Worker):
```bash
npx serve .
```

*(Deploy against PostgreSQL with `--spring.profiles.active=prod` and standard `SPRING_DATASOURCE_*` environment variables.)*

## Verification Summary

- **Codebase Scope:** `34` main Java source files (`2,395` lines), `3` JUnit 5 test classes, `4` Flyway SQL migrations (`V1`–`V4`), `11` frontend JS modules (`1,684` lines).
- **Build & Unit Tests (`cd backend && mvn clean test`):** Compiles cleanly with `0` errors; **10/10 JUnit 5 tests passing** (`AuthRateLimiterTest`: 3, `JwtServiceTest`: 3, `GeminiVenueServiceTest`: 4 covering JSON grounding, multi-model fallback, and deterministic OSM error fallback).

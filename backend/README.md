# AllergySafe Backend (Spring Boot)

This backend securely stores the Gemini API key in environment variables and exposes a safe API for the frontend.

## 1) Set environment variables

PowerShell example:

```powershell
$env:GEMINI_API_KEY="your_real_key"
$env:ALLOWED_ORIGIN="http://127.0.0.1:5500"
$env:JWT_SECRET="replace_with_long_secret_32_chars_min"
$env:JWT_EXPIRATION_MS="604800000"
```

## 2) Run backend

```powershell
cd backend
./mvnw spring-boot:run
```

If Maven Wrapper is not available, use local Maven:

```powershell
mvn spring-boot:run
```

Backend runs on `http://localhost:8080`.

## 3) API overview

- `POST /api/auth/register`
- `POST /api/auth/login`
- `GET /api/user/me` (requires Bearer token)
- `PATCH /api/user/language` (requires Bearer token)
- `PATCH /api/user/allergies` (requires Bearer token)
- `POST /api/venues/analyze`
- `GET /api/saved-venues` (requires Bearer token)
- `POST /api/saved-venues` (requires Bearer token)
- `DELETE /api/saved-venues/{venueKey}` (requires Bearer token)

Swagger UI is available at:

`http://localhost:8080/swagger-ui/index.html`

## 4) Analyze request example

Request body:

```json
{
  "location": "Kadikoy, Istanbul",
  "selectedAllergies": ["Gluten", "Peanuts"],
  "language": "en"
}
```

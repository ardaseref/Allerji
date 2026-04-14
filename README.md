# Allerji 🛡️🍽️

Allerji is an intelligent, multi-page Single Page Application (SPA) designed to help individuals with food allergies find safer dining options. By combining real-world venue data with AI-powered allergy analysis, it provides localized, actionable recommendations to ensure a safer dining experience.

## ✨ Features
* **RAG Architecture:** Uses verified real-world location data from OpenStreetMap + AI risk analysis from Google Gemini.
* **Modern PWA:** Features global state management, local storage caching, a custom hash-router, and native Web Share integration.
* **Bilingual Support (i18n):** Full English and Turkish language support.
* **Full-Stack Security:** JWT-based user authentication, environment-driven secrets, rate limiting, and robust input sanitization.

---

## 🚀 How to Run Locally

### Prerequisites
* **Java 17+** and **Maven** for the Spring Boot backend.
* **Node.js** (optional, for running a local server) or an extension like **Live Server** for VS Code.
* A free **Gemini API Key** from [Google AI Studio](https://aistudio.google.com/).

### 1. Setup Environment
Navigate into the `backend` directory and ensure your `.env` file is populated with your API key and a secure JWT secret:
```env
GEMINI_API_KEY=your_actual_key_here
JWT_SECRET=a_long_random_secure_secret_that_is_at_least_32_characters
ALLOWED_ORIGINS=http://127.0.0.1:5500,http://localhost:5500,http://localhost:3000
```

### 2. Start the Backend
From the `backend` directory, run the Spring Boot application using Maven:
```powershell
cd backend
mvn spring-boot:run
```
*The server will start on `http://localhost:8080`. By default, it will use an in-memory H2 database. Production uses PostgreSQL via the `application-prod.properties` profile.*

### 3. Start the Frontend
The frontend uses module imports and requires a local web server to bypass CORS file restrictions.

**Using VS Code:**
1. Open the root project folder in VS Code.
2. Install the **Live Server** extension.
3. Right-click `index.html` -> **"Open with Live Server"**.

**Using Node.js:**
```bash
npx serve .
```

*The application will now be available on your local web server (usually `http://localhost:5500` or `http://127.0.0.1:5500`).*

# AllergySafe 🛡️🍽️

AllergySafe is an intelligent, multi-page Single Page Application (SPA) designed to help individuals with food allergies find safer dining options. By combining real-world venue data with AI-powered allergy analysis, it provides localized, actionable recommendations to ensure a safer dining experience.

## ✨ Project Specialties & Attributes

*   **RAG (Retrieval-Augmented Generation) Architecture:** We eliminated the common AI problem of "hallucinating" fake locations. AllergySafe uses a two-step process:
    1.  **OpenStreetMap (Nominatim & Overpass API):** First, we fetch 100% real, verified restaurants and cafes within a 2km radius of the searched location.
    2.  **Google Gemini AI:** We then feed these *real* venues to Gemini to generate localized allergy-safety analyses and practical tips based on the cuisine and venue type.
*   **Completely Free Data Sources:** The venue search relies entirely on OpenStreetMap, meaning **no paid Google Places API keys are required**.
*   **Multi-Page SPA Experience:** Built with Vanilla JavaScript, the frontend features a custom hash-based router (`#/search`, `#/results`, `#/venue/:key`, `#/saved`) for a seamless, app-like experience without full page reloads.
*   **Modern, Responsive UI/UX:** Features a glassmorphic navigation bar, dark mode support (persisted via `localStorage`), skeleton loading states, toast notifications, and smooth CSS page transitions.
*   **Bilingual Support (i18n):** Full support for English and Turkish languages throughout the UI and AI-generated analysis.
*   **Full-Stack Authentication:** Secure JWT-based user authentication allowing users to save their favorite venues and their specific allergy profiles.
*   **Shareable Results:** Users can share their specialized allergy-safe venue lists via the native Web Share API.

---

## 🚀 How to Run Locally

To run AllergySafe on your local machine, you need to start both the Spring Boot backend and serve the frontend files.

### Prerequisites
*   **Java 17** or higher
*   **Maven** 
*   A **Gemini API Key** (Get one for free at [Google AI Studio](https://aistudio.google.com/))
*   A local web server (e.g., VS Code **Live Server** extension, or `npx serve`)

### 1. Start the Backend

Open your terminal, navigate to the `backend` directory, set your Gemini API key, and run the server:

**Windows (PowerShell):**
```powershell
cd backend
$env:GEMINI_API_KEY="your_gemini_api_key_here"
mvn spring-boot:run
```

**Mac/Linux:**
```bash
cd backend
export GEMINI_API_KEY="your_gemini_api_key_here"
mvn spring-boot:run
```
*The backend will start on `http://localhost:8080`. An H2 in-memory database will be initialized automatically.*

### 2. Start the Frontend

Do **not** just double-click the `index.html` file (CORS and ES modules prevent the app from working via the `file://` protocol). You must use a local web server.

**Option A: Using VS Code (Recommended)**
1. Open the project root folder (`d:\BenimProje` or equivalent) in VS Code.
2. Install the **Live Server** extension.
3. Right-click on `index.html` and select **"Open with Live Server"**.
4. The app will open in your browser (usually at `http://127.0.0.1:5500`).

**Option B: Using Node.js**
```bash
# In the project root directory
npx serve .
```

---

## ⚠️ Limitations & Considerations

While AllergySafe strives to be highly accurate, judges and users should be aware of the following:

1.  **AI is for Guidance, Not Medical Advice:** The AI analysis provides *general* safety tips and risk estimations based on the venue's stated cuisine (e.g., an Italian restaurant is marked "High Risk" for Gluten). **Users must always verify directly with the restaurant staff regarding cross-contamination and specific ingredients.**
2.  **OpenStreetMap Data Completeness:** The venue search relies on crowdsourced OSM data. While extensive, some smaller or newer restaurants may be missing, and cuisine tags might occasionally be incomplete.
3.  **No Live Menus:** The system synthesizes risk based on restaurant *type* and *location*, not by reading real-time menus (which are rarely standardized or publicly available via free APIs).
4.  **API Rate Limiting:** The free tier of the Gemini API limits the number of requests per minute. If you search too frequently, you may encounter temporary rate-limit cooldowns. The UI handles this gracefully by enforcing a short cooldown timer between searches.
5.  **In-Memory Database:** The backend uses H2 (an in-memory database) for demonstration purposes. All registered users and saved venues are erased when the backend server is restarted. In a real production deployment, this would be swapped for PostgreSQL or MySQL.

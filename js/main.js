import { api } from "./api.js";
import { applyStaticTranslations, getStoredLanguage, setStoredLanguage, t } from "./i18n.js";
import { state, setToken } from "./store.js";
import { renderSaved, renderVenues, renderVenueDetail, showMessage } from "./ui.js";
import { showToast } from "./toast.js";
import { initTheme } from "./theme.js";
import { initAutocomplete } from "./autocomplete.js";
import { addRecentSearch, renderRecentSearches } from "./recent-searches.js";
import { shareResults } from "./share.js";
import { route, navigate, showPage, startRouter } from "./router.js";

const DEFAULT_COOLDOWN_SECONDS = 12;

/* ===== ALLERGY HELPERS ===== */
function selectedAllergies() {
  return Array.from(document.querySelectorAll(".allergy-tag.is-active:not(.allergy-tag--more)"))
    .map((el) => el.getAttribute("data-allergy") || el.textContent.trim())
    .filter(Boolean);
}

function selectAllergyTags(allergies) {
  document.querySelectorAll(".allergy-tag:not(.allergy-tag--more)").forEach((tag) => {
    const allergy = tag.getAttribute("data-allergy") || tag.textContent.trim();
    const shouldActivate = allergies.includes(allergy);
    tag.classList.toggle("is-active", shouldActivate);
    tag.setAttribute("aria-pressed", shouldActivate ? "true" : "false");
  });
  const moreSection = document.getElementById("moreAllergyTags");
  if (moreSection) {
    const hiddenAllergies = Array.from(moreSection.querySelectorAll(".allergy-tag"))
      .map((t) => t.getAttribute("data-allergy") || t.textContent.trim());
    if (allergies.some((a) => hiddenAllergies.includes(a))) {
      moreSection.classList.remove("is-hidden");
      const toggleBtn = document.getElementById("showMoreAllergies");
      if (toggleBtn) {
        toggleBtn.setAttribute("aria-expanded", "true");
        toggleBtn.textContent = t(state.language, "showLess");
      }
    }
  }
}

/* ===== LANGUAGE ===== */
function setLanguage(lang, fromUser = false) {
  state.language = lang === "tr" ? "tr" : "en";
  setStoredLanguage(state.language);
  document.documentElement.lang = state.language;
  applyStaticTranslations(state.language);

  const locationInput = document.getElementById("locationInput");
  if (locationInput) {
    locationInput.placeholder = state.language === "tr" ? "örn. Kadıköy, İstanbul" : "e.g., Kadikoy, Istanbul";
  }
  const emailInput = document.getElementById("authEmail");
  const passwordInput = document.getElementById("authPassword");
  if (emailInput) emailInput.placeholder = state.language === "tr" ? "E-posta" : "Email";
  if (passwordInput) passwordInput.placeholder = state.language === "tr" ? "Şifre" : "Password";

  refreshRecentSearchesUI();

  if (fromUser && state.token) {
    api.updateLanguage(state.token, state.language).catch(() => {});
  }
}

function bindLanguageSwitcher() {
  const select = document.getElementById("languageSelect");
  select.value = state.language;
  select.addEventListener("change", () => setLanguage(select.value, true));
}

/* ===== AUTH ===== */
function updateAuthUI() {
  const guest = document.getElementById("authGuestPanel");
  const user = document.getElementById("authUserPanel");
  const emailText = document.getElementById("userEmailText");
  if (state.token && state.user) {
    guest.classList.add("is-hidden");
    user.classList.remove("is-hidden");
    emailText.textContent = state.user.email;
  } else {
    guest.classList.remove("is-hidden");
    user.classList.add("is-hidden");
    emailText.textContent = "";
  }
}

async function refreshSavedVenues() {
  const container = document.getElementById("savedContainer");
  if (!state.token) {
    renderSaved(container, [], state.language, toggleSave);
    return;
  }
  try {
    const saved = await api.listSaved(state.token);
    const venues = saved.venues || [];
    state.savedVenueKeys = new Set(venues.map((v) => v.venueKey));
    renderSaved(container, venues, state.language, toggleSave);
  } catch {
    showMessage(container, t(state.language, "unknownError"), true);
  }
}

function bindAuthActions() {
  const emailEl = document.getElementById("authEmail");
  const passEl = document.getElementById("authPassword");

  document.getElementById("registerBtn").addEventListener("click", async () => {
    if (passEl.value.length < 8) {
      showToast(t(state.language, "passwordTooShort"), "error");
      return;
    }
    try {
      const res = await api.register({
        email: emailEl.value,
        password: passEl.value,
        preferredLanguage: state.language
      });
      setToken(res.token);
      state.user = { email: res.email, preferredLanguage: res.preferredLanguage };
      updateAuthUI();
      showToast(t(state.language, "registerSuccess"), "success");
      await refreshSavedVenues();
    } catch (e) {
      showToast(e.message, "error");
    }
  });

  document.getElementById("loginBtn").addEventListener("click", async () => {
    try {
      const res = await api.login({
        email: emailEl.value,
        password: passEl.value
      });
      setToken(res.token);
      try {
        const me = await api.me(res.token);
        state.user = me;
      } catch {
        state.user = { email: res.email, preferredLanguage: res.preferredLanguage, savedAllergies: [] };
      }
      setLanguage(state.user.preferredLanguage || state.language);
      updateAuthUI();
      showToast(t(state.language, "loginSuccess"), "success");
      await refreshSavedVenues();
      if (state.user.savedAllergies && state.user.savedAllergies.length) {
        selectAllergyTags(state.user.savedAllergies);
      }
    } catch (e) {
      showToast(e.message, "error");
    }
  });

  document.getElementById("logoutBtn").addEventListener("click", () => {
    setToken("");
    state.user = null;
    state.savedVenueKeys = new Set();
    updateAuthUI();
    refreshSavedVenues();
    showToast(t(state.language, "loggedOut"), "info");
  });
}

/* ===== COOLDOWN ===== */
function startCooldown(cooldownSeconds) {
  const info = document.getElementById("modelLimitInfo");
  const button = document.getElementById("findVenuesBtn");
  const ms = Math.max(1, Math.min(Number(cooldownSeconds) || DEFAULT_COOLDOWN_SECONDS, 60)) * 1000;
  state.cooldownUntilMs = Date.now() + ms;
  button.disabled = true;
  const timer = window.setInterval(() => {
    const remaining = Math.ceil((state.cooldownUntilMs - Date.now()) / 1000);
    if (remaining <= 0) {
      window.clearInterval(timer);
      button.disabled = false;
      info.textContent = t(state.language, "searchAgain");
      return;
    }
    info.textContent = t(state.language, "waitCooldown").replace("%s", remaining);
  }, 250);
}

/* ===== SAVE TOGGLE ===== */
async function toggleSave(venue) {
  if (!state.token) {
    showToast(t(state.language, "loginToSave"), "info");
    return;
  }
  try {
    if (venue.saved || state.savedVenueKeys.has(venue.venueKey)) {
      await api.unsaveVenue(state.token, venue.venueKey);
      state.savedVenueKeys.delete(venue.venueKey);
      showToast(t(state.language, "venueUnsaved"), "info");
    } else {
      await api.saveVenue(state.token, venue);
      state.savedVenueKeys.add(venue.venueKey);
      showToast(t(state.language, "venueSaved"), "success");
    }
    // Update saved state on current venues
    state.venues = state.venues.map((v) => ({ ...v, saved: state.savedVenueKeys.has(v.venueKey) }));
    // Re-render current page if on results or detail
    if (state.currentRoute.startsWith("/results")) {
      renderVenues(document.getElementById("resultsGrid"), state.venues, state.language, toggleSave);
    }
    if (state.currentRoute.startsWith("/venue/") && state.selectedVenue) {
      state.selectedVenue = { ...state.selectedVenue, saved: state.savedVenueKeys.has(state.selectedVenue.venueKey) };
      renderVenueDetail(document.getElementById("venueDetailContainer"), state.selectedVenue, state.language, toggleSave);
    }
    await refreshSavedVenues();
  } catch (e) {
    showToast(e.message, "error");
  }
}

/* ===== SEARCH ===== */
function bindSearch() {
  const button = document.getElementById("findVenuesBtn");
  const locationInput = document.getElementById("locationInput");
  const loading = document.getElementById("loadingState");

  button.addEventListener("click", async () => {
    if (Date.now() < state.cooldownUntilMs) return;

    const location = locationInput.value.trim();
    const allergies = selectedAllergies();
    if (!location || allergies.length === 0) {
      showToast(t(state.language, "fillInputs"), "error");
      return;
    }
    if (location.length > 120) {
      showToast(t(state.language, "locationTooLong"), "error");
      return;
    }

    loading.classList.remove("is-hidden");

    // Save to recent searches & allergy profile
    addRecentSearch(location, allergies);
    refreshRecentSearchesUI();
    if (state.token) {
      api.updateAllergies(state.token, allergies).catch(() => {});
    }

    try {
      const payload = await api.analyze({
        location,
        selectedAllergies: allergies,
        language: state.language
      });
      state.venues = (payload.venues || []).map((v) => ({
        ...v,
        saved: state.savedVenueKeys.has(v.venueKey)
      }));
      state.lastSearchLocation = location;
      state.lastSearchAllergies = allergies;
      state.totalFound = payload.totalFound || state.venues.length;
      state.lastPayload = payload;

      loading.classList.add("is-hidden");
      startCooldown(payload.cooldownSeconds || DEFAULT_COOLDOWN_SECONDS);

      // Navigate to results — the route handler will call renderResultsPage
      navigate("/results");

    } catch (e) {
      loading.classList.add("is-hidden");
      showToast(e.message || t(state.language, "unknownError"), "error");
      if (e.code === 429) {
        startCooldown(DEFAULT_COOLDOWN_SECONDS);
      }
    }
  });
}

function renderResultsPage() {
  const grid = document.getElementById("resultsGrid");
  const summary = document.getElementById("resultsSearchSummary");
  const modelInfo = document.getElementById("resultsModelInfo");
  const shareBtn = document.getElementById("shareResultsBtn");
  const payload = state.lastPayload;

  // Summary
  const locationStr = state.lastSearchLocation;
  const allergyStr = state.lastSearchAllergies.join(", ");
  summary.textContent = `${state.venues.length} venue${state.venues.length !== 1 ? "s" : ""} found for "${allergyStr}" near "${locationStr}"`;

  // Model info
  modelInfo.textContent = `${payload?.limitationNote || ""} Model: ${payload?.modelUsed || "N/A"}${payload?.fallbackUsed ? " (fallback)" : ""}`;

  // Share button
  if (state.venues.length > 0 && shareBtn) {
    shareBtn.classList.remove("is-hidden");
  } else if (shareBtn) {
    shareBtn.classList.add("is-hidden");
  }

  // Render venue cards
  renderVenues(grid, state.venues, state.language, toggleSave);
}

/* ===== SHARE ===== */
function bindShareButton() {
  const shareBtn = document.getElementById("shareResultsBtn");
  if (!shareBtn) return;
  shareBtn.addEventListener("click", () => {
    shareResults(state.venues, state.lastSearchLocation || "", state.lastSearchAllergies || [], state.language);
  });
}

/* ===== ALLERGY TAGS ===== */
function bindAllergyTags() {
  document.querySelectorAll(".allergy-tag:not(.allergy-tag--more)").forEach((tag) => {
    tag.addEventListener("click", () => {
      tag.classList.toggle("is-active");
      tag.setAttribute("aria-pressed", tag.classList.contains("is-active") ? "true" : "false");
    });
    tag.addEventListener("keydown", (e) => {
      if (e.key === "Enter" || e.key === " ") { e.preventDefault(); tag.click(); }
    });
  });
}

function bindExpandableAllergies() {
  const toggleBtn = document.getElementById("showMoreAllergies");
  const moreSection = document.getElementById("moreAllergyTags");
  if (!toggleBtn || !moreSection) return;
  toggleBtn.addEventListener("click", () => {
    const isExpanded = !moreSection.classList.contains("is-hidden");
    moreSection.classList.toggle("is-hidden", isExpanded);
    toggleBtn.setAttribute("aria-expanded", !isExpanded ? "true" : "false");
    toggleBtn.textContent = isExpanded ? t(state.language, "showMore") : t(state.language, "showLess");
  });
}

/* ===== RECENT SEARCHES ===== */
function refreshRecentSearchesUI() {
  const container = document.getElementById("recentSearchList");
  const wrapper = document.getElementById("recentSearches");
  if (!container || !wrapper) return;
  renderRecentSearches(container, wrapper, (entry) => {
    const locationInput = document.getElementById("locationInput");
    if (locationInput) locationInput.value = entry.location;
    selectAllergyTags(entry.allergies);
    document.getElementById("findVenuesBtn")?.click();
  });
}

/* ===== BOOTSTRAP AUTH ===== */
async function bootstrapAuth() {
  if (!state.token) { updateAuthUI(); return; }
  try {
    const me = await api.me(state.token);
    state.user = me;
    if (me.preferredLanguage) {
      setLanguage(me.preferredLanguage);
      document.getElementById("languageSelect").value = me.preferredLanguage;
    }
    if (me.savedAllergies && me.savedAllergies.length) {
      selectAllergyTags(me.savedAllergies);
    }
  } catch {
    setToken("");
    state.user = null;
  }
  updateAuthUI();
}

/* ===== ROUTER SETUP ===== */
function setupRoutes() {
  // Search page
  route("/search", () => {
    state.currentRoute = "/search";
    showPage("search");
  });

  // Also handle root
  route("/", () => {
    state.currentRoute = "/search";
    showPage("search");
  });

  // Results page
  route("/results", () => {
    state.currentRoute = "/results";
    showPage("results");
    if (state.venues.length > 0) {
      renderResultsPage();
    } else {
      showMessage(document.getElementById("resultsGrid"), t(state.language, "emptyResults"));
    }
  });

  // Venue detail page
  route("/venue/:key", async (params) => {
    state.currentRoute = "/venue/" + params.key;
    showPage("venue");
    const docContainer = document.getElementById("venueDetailContainer");
    docContainer.innerHTML = "<p>Loading dashboard details...</p>";
    
    const venueKey = decodeURIComponent(params.key);
    // Find venue from current results or saved
    const venue = state.venues.find((v) => v.venueKey === venueKey)
      || state.venues.find((v) => encodeURIComponent(v.venueKey) === params.key);
      
    if (venue) {
      state.selectedVenue = { ...venue, saved: state.savedVenueKeys.has(venue.venueKey) };
      
      // Fetch Dashboard Details explicitly
      let dashboardDetails = null;
      if (venue.placeId) {
        try {
          dashboardDetails = await api.getVenueDetails(venue.placeId, state.language);
        } catch (e) {
          console.warn("Failed to fetch deeper dashboard details:", e);
        }
      }

      renderVenueDetail(
        docContainer,
        state.selectedVenue,
        state.language,
        toggleSave,
        { dashboard: dashboardDetails }
      );
    } else {
      showMessage(docContainer, "Venue not found. Go back to results.", true);
    }
  });

  // Saved venues page
  route("/saved", () => {
    state.currentRoute = "/saved";
    showPage("saved");
    refreshSavedVenues();
  });
}

/* ===== INIT ===== */
document.addEventListener("DOMContentLoaded", async () => {
  initTheme();

  state.language = getStoredLanguage();
  setLanguage(state.language);
  bindLanguageSwitcher();

  bindAllergyTags();
  bindExpandableAllergies();
  bindAuthActions();
  bindSearch();
  bindShareButton();
  initAutocomplete();

  await bootstrapAuth();
  await refreshSavedVenues();
  refreshRecentSearchesUI();

  // Setup routes and start router
  setupRoutes();
  startRouter();
});

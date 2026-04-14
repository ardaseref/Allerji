/**
 * Safe localStorage getter to handle private browsing mode.
 */
function getStoredToken() {
  try { return localStorage.getItem("allerji.token") || ""; }
  catch { return ""; }
}

export const state = {
  token: getStoredToken(),
  user: null,
  language: (() => { try { return localStorage.getItem("allerji.lang") || "en"; } catch { return "en"; } })(),
  venues: [],
  savedVenueKeys: new Set(),
  cooldownUntilMs: 0,
  lastSearchLocation: "",
  lastSearchAllergies: [],
  selectedVenue: null,
  currentRoute: "/search",
  totalFound: 0,
  lastPayload: null
};

export function setToken(token) {
  state.token = token || "";
  try {
    if (state.token) {
      localStorage.setItem("allerji.token", state.token);
    } else {
      localStorage.removeItem("allerji.token");
    }
  } catch {
    // localStorage unavailable (private browsing)
  }
}

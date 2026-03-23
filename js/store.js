export const state = {
  token: localStorage.getItem("allergysafe.token") || "",
  user: null,
  language: localStorage.getItem("allergysafe.lang") || "en",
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
  if (state.token) {
    localStorage.setItem("allergysafe.token", state.token);
  } else {
    localStorage.removeItem("allergysafe.token");
  }
}

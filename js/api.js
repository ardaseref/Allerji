const API_BASE = window.__API_BASE__ || (location.hostname === 'localhost' || location.hostname === '127.0.0.1'
  ? 'http://localhost:8080'
  : `${location.origin}`);

async function request(path, { method = "GET", body, token } = {}) {
  const res = await fetch(`${API_BASE}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    body: body ? JSON.stringify(body) : undefined
  });
  const payload = await res.json().catch(() => ({}));
  if (!res.ok) {
    const err = new Error(payload?.message || `Request failed with ${res.status}`);
    err.code = res.status;
    throw err;
  }
  return payload;
}

/**
 * Converts a venue object from the frontend state into the shape
 * expected by the backend SavedVenueRequest DTO.
 */
function toSaveBody(venue) {
  return {
    venueName: venue.venueName || "",
    venueType: venue.venueType || "Restaurant",
    aiAnalysis: venue.aiAnalysis || "",
    riskLevel: venue.riskLevel || "Medium",
    safetyInferenceSummary: venue.safetyInferenceSummary || venue.reviewInferenceSummary || "",
    address: venue.address || "",
    district: venue.district || "",
    mapsQuery: venue.mapsQuery || venue.venueName || "",
    description: venue.description || venue.aiAnalysis || "",
    safetyTips: Array.isArray(venue.safetyTips) ? venue.safetyTips : [],
    // OpenStreetMap fields
    placeId: venue.placeId || "",
    mapsUrl: venue.mapsUrl || "",
    lat: venue.lat || 0,
    lng: venue.lng || 0,
    rating: venue.rating || 0,
    userRatingCount: venue.userRatingCount || 0
  };
}

export const api = {
  register: (body) => request("/api/auth/register", { method: "POST", body }),
  login: (body) => request("/api/auth/login", { method: "POST", body }),
  me: (token) => request("/api/user/me", { token }),
  updateLanguage: (token, language) =>
    request("/api/user/language", { method: "PATCH", token, body: { language } }),
  updateAllergies: (token, allergies) =>
    request("/api/user/allergies", { method: "PATCH", token, body: { allergies } }),
  analyze: (body) => request("/api/venues/analyze", { method: "POST", body }),
  listSaved: (token) => request("/api/saved-venues", { token }),
  saveVenue: (token, venue) => request("/api/saved-venues", { method: "POST", token, body: toSaveBody(venue) }),
  unsaveVenue: (token, venueKey) => request(`/api/saved-venues/${encodeURIComponent(venueKey)}`, { method: "DELETE", token }),
  getVenueDetails: (placeId, language) => request(`/api/venues/details/${encodeURIComponent(placeId)}?languageCode=${encodeURIComponent(language || 'en')}`)
};

import { t } from "./i18n.js";
import { navigate } from "./router.js";

export function showMessage(container, message, isError = false) {
  container.replaceChildren();
  const wrapper = document.createElement("div");
  wrapper.className = "results-message-wrap";
  const icon = document.createElement("span");
  icon.className = `results-message-icon${isError ? " results-message-icon--error" : ""}`;
  icon.textContent = isError ? "!" : "i";
  icon.setAttribute("aria-hidden", "true");
  const text = document.createElement("p");
  text.className = `results-message${isError ? " results-message--error" : ""}`;
  text.textContent = message;
  wrapper.append(icon, text);
  container.append(wrapper);
}

function riskClass(risk) {
  const normalized = String(risk || "Medium").toLowerCase();
  if (normalized === "low" || normalized === "high" || normalized === "medium") return normalized;
  return "medium";
}

/* ===== SVG STAR ICON ===== */
function createStarSVG(filled = false) {
  const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  svg.setAttribute("width", "18");
  svg.setAttribute("height", "18");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("fill", filled ? "#f59e0b" : "none");
  svg.setAttribute("stroke", "#f59e0b");
  svg.setAttribute("stroke-width", "2");
  svg.setAttribute("aria-hidden", "true");
  svg.style.verticalAlign = "middle";
  const path = document.createElementNS("http://www.w3.org/2000/svg", "path");
  path.setAttribute("d", "M12 2l3.09 6.26L22 9.27l-5 4.87L18.18 22 12 18.56 5.82 22 7 14.14 2 9.27l6.91-1.01L12 2z");
  svg.appendChild(path);
  return svg;
}

/* ===== LOCAL RATINGS ===== */
function getStoredRatings() {
  try { return JSON.parse(localStorage.getItem("allerji.ratings") || "{}"); } catch { return {}; }
}
function saveRating(venueKey, stars) {
  const ratings = getStoredRatings();
  ratings[venueKey] = stars;
  try { localStorage.setItem("allerji.ratings", JSON.stringify(ratings)); } catch { /* private browsing */ }
}

function buildRatingRow(venue, lang, onRated) {
  const wrap = document.createElement("div");
  wrap.className = "rating-wrap";
  wrap.setAttribute("role", "group");
  wrap.setAttribute("aria-label", t(lang, "rateVenue"));

  const label = document.createElement("span");
  label.className = "rating-wrap__label";
  label.textContent = t(lang, "rateVenue");
  wrap.append(label);

  const current = getStoredRatings()[venue.venueKey] || 0;
  for (let i = 1; i <= 5; i++) {
    const star = document.createElement("button");
    star.className = `rating-star${i <= current ? " is-active" : ""}`;
    star.appendChild(createStarSVG(i <= current));
    star.setAttribute("aria-label", `${i} star${i > 1 ? "s" : ""}`);
    star.setAttribute("aria-pressed", i <= current ? "true" : "false");
    star.addEventListener("click", (e) => {
      e.stopPropagation();
      saveRating(venue.venueKey, i);
      wrap.querySelectorAll(".rating-star").forEach((s, idx) => {
        const active = idx < i;
        s.classList.toggle("is-active", active);
        s.setAttribute("aria-pressed", active ? "true" : "false");
        s.replaceChildren(createStarSVG(active));
      });
      if (onRated) onRated(venue.venueKey, i);
    });
    wrap.append(star);
  }
  return wrap;
}

/* ===== GOOGLE RATING DISPLAY ===== */
function buildGoogleRating(venue) {
  if (!venue.rating || venue.rating === 0) return null;
  const wrap = document.createElement("div");
  wrap.className = "card-google-rating";
  const star = document.createElement("span");
  star.className = "card-google-rating__star";
  star.appendChild(createStarSVG(true));
  star.setAttribute("aria-hidden", "true");
  const score = document.createElement("span");
  score.textContent = venue.rating.toFixed(1);
  const count = document.createElement("span");
  count.className = "card-google-rating__count";
  count.textContent = `(${venue.userRatingCount?.toLocaleString() || 0})`;
  wrap.append(star, score, count);
  return wrap;
}

/* ===== VERIFIED BADGE ===== */
function buildVerifiedBadge(lang) {
  const badge = document.createElement("span");
  badge.className = "verified-badge";
  badge.textContent = t(lang, "verifiedLocation");
  return badge;
}

/* ===== RENDER VENUE CARDS (grid) ===== */
export function renderVenues(container, venues, lang, onSaveToggle, options = {}) {
  container.replaceChildren();
  if (!venues.length) {
    showMessage(container, t(lang, "emptyResults"));
    return;
  }

  const fragment = document.createDocumentFragment();

  venues.forEach((venue) => {
    const card = document.createElement("article");
    card.className = "venue-card";
    card.setAttribute("tabindex", "0");
    card.setAttribute("role", "button");
    card.setAttribute("aria-label", `${venue.venueName} — ${t(lang, "risk" + venue.riskLevel)}`);
    card.style.cursor = "pointer";

    // Click card → navigate to detail page
    card.addEventListener("click", (e) => {
      if (e.target.closest("button, a, details")) return; // don't navigate when clicking buttons
      navigate("/venue/" + encodeURIComponent(venue.venueKey));
    });
    card.addEventListener("keydown", (e) => {
      if (e.key === "Enter" && !e.target.closest("button, a, details")) {
        navigate("/venue/" + encodeURIComponent(venue.venueKey));
      }
    });

    const head = document.createElement("div");
    head.className = "venue-card__header";

    const titleWrap = document.createElement("div");
    const title = document.createElement("h3");
    title.className = "venue-card__title";
    title.textContent = venue.venueName;
    const type = document.createElement("p");
    type.className = "venue-card__type";
    type.textContent = `${venue.venueType} — ${venue.district}`;
    titleWrap.append(title, type);

    // Google rating
    const gRating = buildGoogleRating(venue);
    if (gRating) titleWrap.append(gRating);

    const controls = document.createElement("div");
    controls.className = "venue-controls";
    const risk = document.createElement("span");
    risk.className = `risk-badge risk-badge--${riskClass(venue.riskLevel)}`;
    risk.textContent = t(lang, `risk${venue.riskLevel}`);
    const saveBtn = document.createElement("button");
    saveBtn.className = `save-btn${venue.saved ? " save-btn--active" : ""}`;
    saveBtn.textContent = venue.saved ? t(lang, "savedBtn") : t(lang, "saveBtn");
    saveBtn.setAttribute("aria-pressed", venue.saved ? "true" : "false");
    saveBtn.addEventListener("click", (e) => { e.stopPropagation(); onSaveToggle(venue); });
    controls.append(risk, saveBtn);

    // Verified badge if placeId exists
    if (venue.placeId) controls.append(buildVerifiedBadge(lang));

    head.append(titleWrap, controls);

    const analysis = document.createElement("p");
    analysis.className = "venue-card__analysis";
    analysis.textContent = venue.aiAnalysis;

    const address = document.createElement("p");
    address.className = "venue-card__address";
    address.textContent = venue.address;

    card.append(head, analysis, address);
    fragment.append(card);
  });

  container.append(fragment);
}

/* ===== RENDER VENUE DETAIL PAGE ===== */
export function renderVenueDetail(container, venue, lang, onSaveToggle, options = {}) {
  container.replaceChildren();
  if (!venue) {
    showMessage(container, "Venue not found.", true);
    return;
  }

  const fragment = document.createDocumentFragment();

  // Header
  const header = document.createElement("div");
  header.className = "venue-detail__header";

  const name = document.createElement("h1");
  name.className = "venue-detail__name";
  name.textContent = venue.venueName;

  const type = document.createElement("p");
  type.className = "venue-detail__type";
  type.textContent = venue.venueType + " — " + venue.district;

  const meta = document.createElement("div");
  meta.className = "venue-detail__meta";

  // Risk badge
  const risk = document.createElement("span");
  risk.className = `risk-badge risk-badge--${riskClass(venue.riskLevel)}`;
  risk.textContent = t(lang, `risk${venue.riskLevel}`);
  meta.append(risk);

  // Verified badge
  if (venue.placeId) meta.append(buildVerifiedBadge(lang));

  // Google rating
  if (venue.rating && venue.rating > 0) {
    const ratingWrap = document.createElement("div");
    ratingWrap.className = "venue-detail__rating";
    const star = document.createElement("span");
    star.className = "venue-detail__rating-star";
    star.appendChild(createStarSVG(true));
    const score = document.createElement("span");
    score.textContent = venue.rating.toFixed(1);
    const count = document.createElement("span");
    count.className = "venue-detail__rating-count";
    count.textContent = `(${venue.userRatingCount?.toLocaleString() || 0} reviews)`;
    ratingWrap.append(star, score, count);
    meta.append(ratingWrap);
  }

  header.append(name, type, meta);
  fragment.append(header);

  // AI Analysis section
  const analysisSection = document.createElement("div");
  analysisSection.className = "venue-detail__section";
  const analysisTitle = document.createElement("h2");
  analysisTitle.className = "venue-detail__section-title";
  analysisTitle.textContent = t(lang, "aiAnalysisTitle");
  const analysisText = document.createElement("p");
  analysisText.className = "venue-detail__analysis";
  analysisText.textContent = venue.aiAnalysis;
  analysisSection.append(analysisTitle, analysisText);
  fragment.append(analysisSection);

  // Description section
  if (venue.description) {
    const descSection = document.createElement("div");
    descSection.className = "venue-detail__section";
    const descTitle = document.createElement("h2");
    descTitle.className = "venue-detail__section-title";
    descTitle.textContent = t(lang, "moreDetails");
    const descText = document.createElement("p");
    descText.className = "venue-detail__analysis";
    descText.textContent = venue.description;
    descSection.append(descTitle, descText);
    fragment.append(descSection);
  }

  // Safety Tips section
  if (venue.safetyTips && venue.safetyTips.length) {
    const tipsSection = document.createElement("div");
    tipsSection.className = "venue-detail__section";
    const tipsTitle = document.createElement("h2");
    tipsTitle.className = "venue-detail__section-title";
    tipsTitle.textContent = t(lang, "safetyTips");
    const tipsList = document.createElement("ul");
    tipsList.className = "tips-list";
    venue.safetyTips.forEach((tip) => {
      const li = document.createElement("li");
      li.textContent = tip;
      tipsList.append(li);
    });
    tipsSection.append(tipsTitle, tipsList);
    fragment.append(tipsSection);
  }

  // Address section
  const addrSection = document.createElement("div");
  addrSection.className = "venue-detail__section";
  const addrTitle = document.createElement("h2");
  addrTitle.className = "venue-detail__section-title";
  addrTitle.textContent = t(lang, "addressTitle");
  const addrText = document.createElement("p");
  addrText.className = "venue-detail__address";
  addrText.textContent = venue.address;
  addrSection.append(addrTitle, addrText);
  fragment.append(addrSection);

  // Your rating
  const ratingRow = buildRatingRow(venue, lang, options.onRated);
  fragment.append(ratingRow);

  // Actions row
  const actions = document.createElement("div");
  actions.className = "venue-detail__actions";

  const mapsLink = document.createElement("a");
  mapsLink.className = "primary-btn primary-btn--compact";
  mapsLink.href = venue.googleMapsUrl || venue.mapsUrl || `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(venue.mapsQuery || venue.address)}`;
  mapsLink.target = "_blank";
  mapsLink.rel = "noreferrer noopener";
  mapsLink.textContent = t(lang, "openMaps");

  const saveBtn = document.createElement("button");
  saveBtn.className = `secondary-btn${venue.saved ? " save-btn--active" : ""}`;
  saveBtn.textContent = venue.saved ? t(lang, "savedBtn") : t(lang, "saveBtn");
  saveBtn.addEventListener("click", () => onSaveToggle(venue));

  actions.append(mapsLink, saveBtn);
  fragment.append(actions);

  container.append(fragment);
}

/* ===== RENDER SAVED VENUES ===== */
export function renderSaved(container, venues, lang, onSaveToggle) {
  container.replaceChildren();
  if (!venues.length) {
    showMessage(container, t(lang, "emptySaved"));
    return;
  }
  renderVenues(container, venues, lang, onSaveToggle);
}

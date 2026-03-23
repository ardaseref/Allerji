/**
 * Recent searches — stores and displays the last 5 search queries.
 * Stores in localStorage so it works for guests and logged-in users.
 */

const STORAGE_KEY = "allergysafe.recentSearches";
const MAX_ITEMS = 5;

/**
 * @typedef {Object} SearchEntry
 * @property {string} location
 * @property {string[]} allergies
 */

/** @returns {SearchEntry[]} */
export function getRecentSearches() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    return raw ? JSON.parse(raw) : [];
  } catch {
    return [];
  }
}

/**
 * Add a new search entry to the front of the list.
 * @param {string} location
 * @param {string[]} allergies
 */
export function addRecentSearch(location, allergies) {
  const searches = getRecentSearches();
  // Dedup — remove if same location+allergies already exists
  const key = buildKey(location, allergies);
  const filtered = searches.filter((s) => buildKey(s.location, s.allergies) !== key);
  filtered.unshift({ location, allergies });
  localStorage.setItem(STORAGE_KEY, JSON.stringify(filtered.slice(0, MAX_ITEMS)));
}

/**
 * Remove a search entry by index.
 * @param {number} index
 */
export function removeRecentSearch(index) {
  const searches = getRecentSearches();
  searches.splice(index, 1);
  localStorage.setItem(STORAGE_KEY, JSON.stringify(searches));
}

function buildKey(location, allergies) {
  return `${location.toLowerCase().trim()}|${[...allergies].sort().join(",")}`;
}

/**
 * Render recent search pills into the container.
 * @param {HTMLElement} container  - #recentSearchList
 * @param {HTMLElement} wrapper    - #recentSearches (to toggle visibility)
 * @param {(entry: SearchEntry) => void} onSelect - callback when a pill is clicked
 */
export function renderRecentSearches(container, wrapper, onSelect) {
  const searches = getRecentSearches();
  container.innerHTML = "";

  if (!searches.length) {
    wrapper.classList.add("is-hidden");
    return;
  }

  wrapper.classList.remove("is-hidden");

  searches.forEach((entry, index) => {
    const pill = document.createElement("div");
    pill.className = "recent-search-pill";
    pill.setAttribute("role", "button");
    pill.setAttribute("tabindex", "0");
    pill.setAttribute("aria-label", `Search ${entry.location} for ${entry.allergies.join(", ")}`);

    const label = document.createElement("span");
    label.textContent = `${entry.location} — ${entry.allergies.join(", ")}`;

    const removeBtn = document.createElement("button");
    removeBtn.className = "recent-search-pill__remove";
    removeBtn.textContent = "✕";
    removeBtn.setAttribute("aria-label", "Remove search");
    removeBtn.addEventListener("click", (e) => {
      e.stopPropagation();
      removeRecentSearch(index);
      renderRecentSearches(container, wrapper, onSelect);
    });

    pill.append(label, removeBtn);
    pill.addEventListener("click", () => onSelect(entry));
    pill.addEventListener("keydown", (e) => {
      if (e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        onSelect(entry);
      }
    });
    container.append(pill);
  });
}

/**
 * Hash-based SPA router for Allerji.
 * Routes: #/search, #/results, #/venue/:venueKey, #/saved
 */

const routes = [];
let current = null;

/**
 * Register a route handler.
 * @param {string} pattern - route pattern, e.g. "/search", "/venue/:key"
 * @param {(params: Object) => void} handler
 */
export function route(pattern, handler) {
  const paramNames = [];
  const regexStr = pattern.replace(/:([^/]+)/g, (_, name) => {
    paramNames.push(name);
    return "([^/]+)";
  });
  routes.push({
    pattern,
    regex: new RegExp("^" + regexStr + "$"),
    paramNames,
    handler
  });
}

/**
 * Navigate to a route.
 * @param {string} path - e.g. "/results", "/venue/my-venue-key"
 */
export function navigate(path) {
  location.hash = "#" + path;
}

/**
 * Get the current hash path.
 * @returns {string}
 */
export function currentPath() {
  return location.hash.replace(/^#/, "") || "/search";
}

/**
 * Start listening for hash changes and run initial route.
 */
export function startRouter() {
  window.addEventListener("hashchange", () => resolve());
  resolve();
}

function resolve() {
  const path = currentPath();
  // Allow re-resolving if the path is the same (e.g., after new search)
  // if (path === current) return;
  current = path;

  // Hide all pages
  document.querySelectorAll("[data-page]").forEach((el) => {
    el.classList.add("is-hidden");
  });

  for (const r of routes) {
    const match = path.match(r.regex);
    if (match) {
      const params = {};
      r.paramNames.forEach((name, i) => {
        params[name] = decodeURIComponent(match[i + 1]);
      });
      r.handler(params);
      updateNav(path);
      return;
    }
  }

  // Default: show search page
  showPage("search");
  updateNav("/search");
}

/**
 * Show a specific page section by data-page attribute.
 * @param {string} pageName
 */
export function showPage(pageName) {
  const page = document.querySelector(`[data-page="${pageName}"]`);
  if (page) {
    page.classList.remove("is-hidden");
    page.style.animation = "fadeIn 200ms ease";
  }
}

function updateNav(path) {
  document.querySelectorAll(".nav__link").forEach((link) => {
    const href = link.getAttribute("href")?.replace("#", "") || "";
    link.classList.toggle("nav__link--active",
      path.startsWith(href) || (href === "/search" && (path === "/" || path === ""))
    );
  });
}

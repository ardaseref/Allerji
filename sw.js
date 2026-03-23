/**
 * Service Worker for AllergySafe Guide PWA.
 * Caches static assets for offline access.
 */

const CACHE_NAME = "allergysafe-v1";
const STATIC_ASSETS = [
  "/index.html",
  "/style.css",
  "/js/main.js",
  "/js/api.js",
  "/js/i18n.js",
  "/js/store.js",
  "/js/ui.js",
  "/js/toast.js",
  "/js/theme.js",
  "/js/autocomplete.js",
  "/js/recent-searches.js",
  "/js/share.js",
  "/manifest.json"
];

// Install — cache static assets
self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => {
      return cache.addAll(STATIC_ASSETS);
    })
  );
  self.skipWaiting();
});

// Activate — clean up old caches
self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) => {
      return Promise.all(
        keys.filter((key) => key !== CACHE_NAME).map((key) => caches.delete(key))
      );
    })
  );
  self.clients.claim();
});

// Fetch — network first, fallback to cache for static assets
self.addEventListener("fetch", (event) => {
  // Only handle GET requests
  if (event.request.method !== "GET") return;

  // Don't cache API calls
  if (event.request.url.includes("/api/")) return;

  event.respondWith(
    fetch(event.request)
      .then((response) => {
        // Clone and cache the response
        const clone = response.clone();
        caches.open(CACHE_NAME).then((cache) => {
          cache.put(event.request, clone);
        });
        return response;
      })
      .catch(() => {
        // Fallback to cache
        return caches.match(event.request);
      })
  );
});

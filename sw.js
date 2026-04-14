/**
 * Service Worker for Allerji PWA.
 * Caches static assets for offline access.
 */

const CACHE_NAME = "allerji-v2";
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
  "/js/router.js",
  "/manifest.json",
  "/icons/icon-192.png",
  "/icons/icon-512.png"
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

// Fetch — cache first, fallback to network for static assets
self.addEventListener("fetch", (event) => {
  // Only handle GET requests
  if (event.request.method !== "GET") return;

  // Don't cache API calls
  if (event.request.url.includes("/api/")) return;

  event.respondWith(
    caches.match(event.request).then((cachedResponse) => {
      // Return cached response if found
      if (cachedResponse) return cachedResponse;

      // Otherwise fetch from network
      return fetch(event.request).then((response) => {
        // Clone and cache the new response
        const clone = response.clone();
        caches.open(CACHE_NAME).then((cache) => {
          cache.put(event.request, clone);
        });
        return response;
      });
    }).catch(() => {
      // Fallback if both cache and network fail (could return an offline HTML page if we had one)
      return new Response("Offline. Please check your network connection.", {
        status: 503,
        statusText: "Service Unavailable"
      });
    })
  );
});

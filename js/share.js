/**
 * Share results utility.
 * Uses Web Share API if available, otherwise copies to clipboard.
 */

import { showToast } from "./toast.js";

/**
 * @param {Object[]} venues - array of venue objects
 * @param {string} location - searched location
 * @param {string[]} allergies - selected allergies
 * @param {string} lang - current language
 */
export async function shareResults(venues, location, allergies, lang) {
  if (!venues || !venues.length) return;

  const isRu = lang === "tr";
  const title = "AllergySafe Guide";
  const header = isRu
    ? `🛡️ ${title} — ${location} icin ${allergies.join(", ")} sonuclari:`
    : `🛡️ ${title} — Results for ${allergies.join(", ")} near ${location}:`;

  const lines = venues.map((v, i) =>
    `${i + 1}. ${v.venueName} (${v.venueType}) — ${v.riskLevel} Risk\n   ${v.aiAnalysis}`
  );

  const text = `${header}\n\n${lines.join("\n\n")}`;

  // Try native share first
  if (navigator.share) {
    try {
      await navigator.share({ title, text });
      showToast(isRu ? "Paylasim basarili!" : "Shared successfully!", "success");
      return;
    } catch (e) {
      if (e.name === "AbortError") return; // user cancelled
    }
  }

  // Fallback: copy to clipboard
  try {
    await navigator.clipboard.writeText(text);
    showToast(isRu ? "Sonuclar panoya kopyalandi!" : "Results copied to clipboard!", "success");
  } catch {
    showToast(isRu ? "Kopyalama basarisiz." : "Failed to copy.", "error");
  }
}

/**
 * Share results utility.
 * Uses Web Share API if available, otherwise copies to clipboard.
 */

import { showToast } from "./toast.js";
import { t } from "./i18n.js";

/**
 * @param {Object[]} venues - array of venue objects
 * @param {string} location - searched location
 * @param {string[]} allergies - selected allergies
 * @param {string} lang - current language
 */
export async function shareResults(venues, location, allergies, lang) {
  if (!venues || !venues.length) return;

  const isTr = lang === "tr";
  const title = "Allerji";
  const header = isTr
    ? `🛡️ ${title} — ${location} için ${allergies.join(", ")} sonuçları:`
    : `🛡️ ${title} — Results for ${allergies.join(", ")} near ${location}:`;

  const lines = venues.map((v, i) =>
    `${i + 1}. ${v.venueName} (${v.venueType}) — ${t(lang, `risk${v.riskLevel}`)}\n   ${v.aiAnalysis}`
  );

  const text = `${header}\n\n${lines.join("\n\n")}`;

  // Try native share first
  if (navigator.share) {
    try {
      await navigator.share({ title, text });
      showToast(t(lang, "shareSuccess"), "success");
      return;
    } catch (e) {
      if (e.name === "AbortError") return; // user cancelled
    }
  }

  // Fallback: copy to clipboard
  try {
    await navigator.clipboard.writeText(text);
    showToast(t(lang, "shareCopied"), "success");
  } catch {
    showToast(t(lang, "shareFail"), "error");
  }
}

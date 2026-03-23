/**
 * Toast notification system.
 * Shows slide-in notifications at the bottom-right with auto-dismiss.
 */

const TOAST_DURATION_MS = 3500;

/**
 * @param {string} message
 * @param {'success'|'error'|'info'} type
 */
export function showToast(message, type = "info") {
  const container = document.getElementById("toastContainer");
  if (!container) return;

  const icons = { success: "✓", error: "✕", info: "ℹ" };

  const toast = document.createElement("div");
  toast.className = `toast toast--${type}`;
  toast.setAttribute("role", "status");

  const icon = document.createElement("span");
  icon.className = "toast__icon";
  icon.textContent = icons[type] || icons.info;
  icon.setAttribute("aria-hidden", "true");

  const text = document.createElement("span");
  text.textContent = message;

  toast.append(icon, text);
  container.append(toast);

  // Auto dismiss
  const timer = setTimeout(() => dismissToast(toast), TOAST_DURATION_MS);

  // Click to dismiss early
  toast.addEventListener("click", () => {
    clearTimeout(timer);
    dismissToast(toast);
  });
}

function dismissToast(toast) {
  if (toast.classList.contains("toast--exit")) return;
  toast.classList.add("toast--exit");
  toast.addEventListener("animationend", () => toast.remove(), { once: true });
}

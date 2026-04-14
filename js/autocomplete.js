/**
 * Location autocomplete with a curated list of popular Turkish locations.
 */

const LOCATIONS = [
  "Kadıköy, Istanbul",
  "Beşiktaş, Istanbul",
  "Beyoğlu, Istanbul",
  "Üsküdar, Istanbul",
  "Bakırköy, Istanbul",
  "Şişli, Istanbul",
  "Fatih, Istanbul",
  "Sarıyer, Istanbul",
  "Ataşehir, Istanbul",
  "Maltepe, Istanbul",
  "Kartal, Istanbul",
  "Pendik, Istanbul",
  "Beykoz, Istanbul",
  "Taksim, Istanbul",
  "Eminönü, Istanbul",
  "Moda, Istanbul",
  "Çankaya, Ankara",
  "Kızılay, Ankara",
  "Keçiören, Ankara",
  "Alsancak, Izmir",
  "Konak, Izmir",
  "Bornova, Izmir",
  "Karşıyaka, Izmir",
  "Lara, Antalya",
  "Konyaaltı, Antalya",
  "Muratpaşa, Antalya",
  "Nilüfer, Bursa",
  "Osmangazi, Bursa",
  "Selçuklu, Konya",
  "Seyhan, Adana",
  "Atakum, Samsun",
  "Ortahisar, Trabzon",
  "Pamukkale, Denizli",
  "Bodrum, Muğla",
  "Fethiye, Muğla",
  "Marmaris, Muğla",
  "Kuşadası, Aydın",
  "Çeşme, Izmir",
  "Alanya, Antalya",
  "Kaş, Antalya",
  "Göreme, Nevşehir",
  "Eskişehir Merkez, Eskişehir",
  "Sapanca, Sakarya",
  "Odunpazarı, Eskişehir",
  "Edirne Merkez, Edirne",
  "Gaziantep Merkez, Gaziantep",
  "Şanlıurfa Merkez, Şanlıurfa",
  "Mardin Merkez, Mardin",
  "Diyarbakır Merkez, Diyarbakır",
  "Van Merkez, Van"
];

let activeIndex = -1;

export function initAutocomplete() {
  const input = document.getElementById("locationInput");
  const list = document.getElementById("locationSuggestions");
  const wrap = input?.closest(".autocomplete-wrap");
  if (!input || !list || !wrap) return;

  input.addEventListener("input", () => {
    const query = input.value.trim().toLowerCase();
    if (query.length < 2) {
      closeSuggestions(list, wrap);
      return;
    }
    const matches = LOCATIONS.filter((loc) =>
      loc.toLowerCase().includes(query)
    ).slice(0, 8);

    if (!matches.length) {
      closeSuggestions(list, wrap);
      return;
    }

    renderSuggestions(list, matches, input, wrap);
  });

  input.addEventListener("keydown", (e) => {
    if (!list.classList.contains("is-open")) return;
    const items = list.querySelectorAll("li");
    if (e.key === "ArrowDown") {
      e.preventDefault();
      activeIndex = Math.min(activeIndex + 1, items.length - 1);
      updateFocus(items);
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      activeIndex = Math.max(activeIndex - 1, 0);
      updateFocus(items);
    } else if (e.key === "Enter" && activeIndex >= 0) {
      e.preventDefault();
      selectItem(items[activeIndex], input, list, wrap);
    } else if (e.key === "Escape") {
      closeSuggestions(list, wrap);
    }
  });

  document.addEventListener("click", (e) => {
    if (!wrap.contains(e.target)) {
      closeSuggestions(list, wrap);
    }
  });
}

function renderSuggestions(list, matches, input, wrap) {
  list.replaceChildren();
  activeIndex = -1;
  matches.forEach((loc, index) => {
    const li = document.createElement("li");
    li.textContent = loc;
    li.setAttribute("role", "option");
    li.setAttribute("id", `loc-option-${index}`);
    li.addEventListener("click", () => selectItem(li, input, list, wrap));
    li.addEventListener("mouseenter", () => {
      activeIndex = index;
      updateFocus(list.querySelectorAll("li"));
    });
    list.append(li);
  });
  list.classList.add("is-open");
  wrap.setAttribute("aria-expanded", "true");
}

function selectItem(li, input, list, wrap) {
  input.value = li.textContent;
  closeSuggestions(list, wrap);
  input.focus();
}

function closeSuggestions(list, wrap) {
  list.classList.remove("is-open");
  list.replaceChildren();
  activeIndex = -1;
  if (wrap) wrap.setAttribute("aria-expanded", "false");
}

function updateFocus(items) {
  items.forEach((item, i) => {
    item.classList.toggle("is-focused", i === activeIndex);
  });
}

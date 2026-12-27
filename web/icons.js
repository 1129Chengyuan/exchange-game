"use strict";
/** One set of line icons, drawn on a 24 by 24 grid. */
const icon = (() => {
  const P = {
    play: '<path class="fill" d="M8 5.5v13l10.5-6.5z"/>', pause: '<path class="fill" d="M7 5.5h3.4v13H7zM13.6 5.5H17v13h-3.4z"/>', prev: '<path d="M15 6l-6 6 6 6"/>', next: '<path d="M9 6l6 6-6 6"/>', end: '<path d="M6 6l6 6-6 6M12.500 6l6 6-6 6"/>', replay: '<path d="M5 12a7 7 0 1 0 2.300-5.200M5 4.500V8h3.500"/>',
    map: '<circle cx="6" cy="6" r="2.300"/><circle cx="18" cy="18" r="2.300"/><path d="M8.300 6H15a3 3 0 0 1 3 3v6.700"/>', search: '<circle cx="10.800" cy="10.800" r="5.800"/><path d="M15.200 15.200L20 20"/>', history: '<circle cx="12" cy="12" r="7.500"/><path d="M12 7.500V12l3 2"/>', restart: '<path d="M4.500 9h10a4.500 4.500 0 0 1 0 9H8M8 5.500L4.500 9 8 12.500"/>',
    chart: '<path d="M4 18l5-6 4 3 7-9"/>', day: '<path d="M4 9.500h16M5.500 5.500h13A1.500 1.500 0 0 1 20 7v11.500H4V7a1.500 1.500 0 0 1 1.500-1.500zM8 3.500v3.500M16 3.500v3.500"/>', menu: '<path d="M4 7h16M4 12h16M4 17h10"/>', back: '<path d="M19 12H5M11 6l-6 6 6 6"/>', go: '<path d="M5 12h14M13 6l6 6-6 6"/>', up: '<path d="M12 19V5M6 11l6-6 6 6"/>', down: '<path d="M12 5v14M6 13l6 6 6-6"/>',
    stop: '<rect class="fill" x="7" y="7" width="10" height="10" rx="1.500"/>', step: '<path d="M5 5v7a3 3 0 0 0 3 3h10M14 11l4 4-4 4"/>', copy: '<rect x="8.500" y="8.500" width="11" height="11" rx="2"/><path d="M15.500 5.500v-1h-11v11h1"/>', check: '<path d="M5 12.500l4.500 4.500L19 7.500"/>', edit: '<path d="M12 5H5v14h14v-7M10 14l.600-3L18 3.700 20.300 6l-7.300 7.400z"/>',
    book: '<path d="M12 6.500C10 5 7.500 4.800 4.500 5v13c3-.200 5.500 0 7.500 1.500 2-1.500 4.500-1.700 7.500-1.500V5c-3-.200-5.500 0-7.500 1.500zM12 6.500v13"/>', file: '<path d="M6 3.500h8l4 4v13H6zM14 3.500v4h4"/>', swap: '<path d="M4 8h14M14 4l4 4-4 4M20 16H6M10 12l-4 4 4 4"/>', bulb: '<path d="M9 17.500h6M10 20.500h4M8.500 14.500A6 6 0 1 1 15.500 14.500c-.500.500-.500 1.500-.500 3H9c0-1.500 0-2.500-.500-3z"/>', close: '<path d="M6 6l12 12M18 6L6 18"/>',
  };
  return (name, size = 20) => { const s = document.createElementNS("http://www.w3.org/2000/svg", "svg"); s.setAttribute("viewBox", "0 0 24 24"); s.setAttribute("width", size); s.setAttribute("height", size); s.setAttribute("aria-hidden", "true"); s.setAttribute("class", "ico"); s.innerHTML = P[name] || ""; return s; };
})();

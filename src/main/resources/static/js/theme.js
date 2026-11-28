// Light / dark theme switching.
//
// Loaded as an EXTERNAL script in <head> (not inline) because the site's
// Content-Security-Policy forbids inline scripts. Because it runs before the
// page body is painted, the saved/system theme is applied immediately and
// there is no flash of the wrong colors on load.
//
// Priority: 1) the user's saved choice, 2) the operating system preference
// (prefers-color-scheme), 3) light.
(function () {
  var STORAGE_KEY = "theme";

  function systemPrefersDark() {
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
  }

  function currentTheme() {
    var saved = null;
    try { saved = localStorage.getItem(STORAGE_KEY); } catch (e) { /* storage blocked */ }
    if (saved === "light" || saved === "dark") return saved;
    return systemPrefersDark() ? "dark" : "light";
  }

  function paintToggleButtons(theme) {
    document.querySelectorAll("[data-theme-toggle]").forEach(function (btn) {
      // Show the icon of the mode you would switch TO.
      btn.textContent = theme === "dark" ? "\u2600\uFE0F" : "\uD83C\uDF19";
      btn.setAttribute("aria-pressed", theme === "dark" ? "true" : "false");
    });
  }

  function setTheme(theme, persist) {
    document.documentElement.setAttribute("data-theme", theme);
    if (persist) {
      try { localStorage.setItem(STORAGE_KEY, theme); } catch (e) { /* ignore */ }
    }
    paintToggleButtons(theme);
    // Lets charts (which draw on a canvas and cannot use CSS variables
    // directly) re-render with the new colors.
    document.dispatchEvent(new CustomEvent("themechange", { detail: { theme: theme } }));
  }

  // Apply right away (before first paint).
  document.documentElement.setAttribute("data-theme", currentTheme());

  document.addEventListener("DOMContentLoaded", function () {
    paintToggleButtons(currentTheme());
    document.querySelectorAll("[data-theme-toggle]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        var next = document.documentElement.getAttribute("data-theme") === "dark" ? "light" : "dark";
        setTheme(next, true);
      });
    });
  });

  // Follow live OS theme changes, but only if the user never chose manually.
  if (window.matchMedia) {
    var mq = window.matchMedia("(prefers-color-scheme: dark)");
    var onChange = function (e) {
      var saved = null;
      try { saved = localStorage.getItem(STORAGE_KEY); } catch (err) { /* ignore */ }
      if (!saved) setTheme(e.matches ? "dark" : "light", false);
    };
    if (mq.addEventListener) mq.addEventListener("change", onChange);
  }
})();

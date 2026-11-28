// Vanilla JS dashboard - no build step required. Talks to the REST API
// under /api/v1/*, the GraphQL endpoint at /graphql, and live updates via
// STOMP-over-SockJS at /ws. Deliberately framework-free so the whole
// frontend can be opened straight from Spring Boot's static resources
// with zero npm/webpack tooling - appropriate for a course project.

const API_BASE = "";
let accessToken = sessionStorage.getItem("accessToken") || null;
let refreshToken = sessionStorage.getItem("refreshToken") || null;
let currentRole = sessionStorage.getItem("role") || null;
let stompClient = null;
let analyticsChart = null;

// ---------- API helper ----------

async function api(path, options = {}) {
  const headers = Object.assign({ "Content-Type": "application/json" }, options.headers || {});
  if (accessToken) headers["Authorization"] = "Bearer " + accessToken;

  const tokenUsed = accessToken;
  let res = await fetch(API_BASE + path, Object.assign({}, options, { headers }));

  if (res.status === 401 && refreshToken) {
    // If another request already refreshed the session while this one was in
    // flight, just retry with the new token instead of refreshing again.
    const refreshed = (accessToken !== tokenUsed) ? true : await tryRefresh();
    if (refreshed) {
      headers["Authorization"] = "Bearer " + accessToken;
      res = await fetch(API_BASE + path, Object.assign({}, options, { headers }));
    }
  }

  if (res.status === 401) {
    // Session is no longer valid (token expired and refresh failed/unavailable).
    clearSession();
    showLogin();
    throw new Error(i18n.t("session_expired"));
  }

  if (!res.ok) {
    let message = res.statusText;
    try {
      const body = await res.json();
      message = body.message || body.error || message;
    } catch (_) { /* non-JSON error body */ }
    throw new Error(message);
  }
  const contentType = res.headers.get("content-type") || "";
  return contentType.includes("application/json") ? res.json() : res;
}

// Refresh tokens are single-use on the server (rotation): using the same one
// twice is treated as theft and ends the whole session. So only ONE refresh
// may ever be in flight; every caller that needs a new token awaits that same
// request.
let refreshInFlight = null;

function tryRefresh() {
  if (!refreshInFlight) {
    refreshInFlight = doRefresh().finally(() => { refreshInFlight = null; });
  }
  return refreshInFlight;
}

async function doRefresh() {
  try {
    const res = await fetch(API_BASE + "/api/v1/auth/refresh", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ refreshToken }),
    });
    if (!res.ok) return false;
    const data = await res.json();
    setSession(data.accessToken, data.refreshToken, data.role);
    return true;
  } catch (_) {
    return false;
  }
}

function setSession(access, refresh, role) {
  accessToken = access;
  refreshToken = refresh;
  currentRole = role;
  sessionStorage.setItem("accessToken", access);
  sessionStorage.setItem("refreshToken", refresh);
  sessionStorage.setItem("role", role);
}

function clearSession() {
  accessToken = refreshToken = currentRole = null;
  sessionStorage.removeItem("accessToken");
  sessionStorage.removeItem("refreshToken");
  sessionStorage.removeItem("role");
}

// Username of the logged-in user, read from the JWT subject (display only - the server decides everything).
function currentUsername() {
  try {
    const payload = accessToken.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
    return JSON.parse(atob(payload)).sub || "";
  } catch (_) {
    return "";
  }
}

// ---------- Auth screen ----------

function showLogin() {
  document.getElementById("login-screen").classList.remove("hidden");
  document.getElementById("app-screen").classList.add("hidden");
}

function showApp() {
  document.getElementById("login-screen").classList.add("hidden");
  document.getElementById("app-screen").classList.remove("hidden");
  document.getElementById("current-role").textContent = i18n.t("role") + ": " + currentRole;
  buildNav();
  connectWebSocket();
  navigateTo(defaultViewForRole());
}

document.getElementById("login-form").addEventListener("submit", async (e) => {
  e.preventDefault();
  const username = document.getElementById("login-username").value.trim();
  const password = document.getElementById("login-password").value;
  const errorEl = document.getElementById("login-error");
  errorEl.className = "";
  errorEl.textContent = "";
  try {
    const data = await api("/api/v1/auth/login", { method: "POST", body: JSON.stringify({ username, password }) });
    setSession(data.accessToken, data.refreshToken, data.role);
    showApp();
  } catch (err) {
    errorEl.textContent = i18n.t("login_error");
  }
});

// ---------- Patient self-registration (login page) ----------

function showRegisterForm(show) {
  document.getElementById("login-form").classList.toggle("hidden", show);
  document.getElementById("register-form").classList.toggle("hidden", !show);
  document.getElementById("show-register").classList.toggle("hidden", show);
  document.getElementById("show-login").classList.toggle("hidden", !show);
  const heading = document.querySelector("#login-screen .login-card h2");
  heading.setAttribute("data-i18n", show ? "register_button" : "login");
  heading.textContent = i18n.t(show ? "register_button" : "login");
}
document.getElementById("show-register").addEventListener("click", () => showRegisterForm(true));
document.getElementById("show-login").addEventListener("click", () => showRegisterForm(false));

document.getElementById("register-form").addEventListener("submit", async (e) => {
  e.preventDefault();
  const messageEl = document.getElementById("register-message");
  messageEl.className = "";
  messageEl.textContent = "";
  const username = document.getElementById("reg-username").value.trim();
  const password = document.getElementById("reg-password").value;
  const password2 = document.getElementById("reg-password2").value;
  if (password !== password2) {
    messageEl.className = "bad";
    messageEl.textContent = i18n.t("passwords_do_not_match");
    return;
  }
  try {
    await api("/api/v1/auth/register", { method: "POST", body: JSON.stringify({ username, password }) });
    e.target.reset();
    messageEl.className = "ok";
    messageEl.textContent = i18n.t("register_success");
    document.getElementById("login-username").value = username;
    showRegisterForm(false);
    const loginMessage = document.getElementById("login-error");
    loginMessage.className = "ok";
    loginMessage.textContent = i18n.t("register_success");
  } catch (err) {
    messageEl.className = "bad";
    messageEl.textContent = err.message;
  }
});

document.getElementById("logout-btn").addEventListener("click", async () => {
  // Tell the server to revoke both tokens, so a copy of them stops working
  // immediately (best effort: we log out locally even if the request fails).
  try {
    if (accessToken) {
      await fetch(API_BASE + "/api/v1/auth/logout", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + accessToken },
        body: JSON.stringify({ refreshToken }),
      });
    }
  } catch (_) { /* offline or server down - still log out locally */ }
  clearSession();
  if (stompClient) { stompClient.deactivate(); stompClient = null; }
  showLogin();
});

// ---------- Navigation ----------

const NAV_ITEMS = [
  { key: "dashboard", label: "nav_dashboard", roles: ["ADMINISTRATOR", "VERIFIER", "LAB_TECHNICIAN", "SECURITY_AUDITOR"] },
  { key: "orders", label: "nav_orders", roles: ["CLINICIAN", "ADMINISTRATOR"] },
  { key: "myresults", label: "nav_my_results", roles: ["CLINICIAN", "ADMINISTRATOR"] },
  { key: "specimens", label: "nav_specimens", roles: ["LAB_TECHNICIAN", "ADMINISTRATOR"] },
  { key: "results", label: "nav_results", roles: ["VERIFIER", "ADMINISTRATOR"] },
  { key: "catalog", label: "nav_catalog", roles: ["ADMINISTRATOR"] },
  { key: "audit", label: "nav_audit", roles: ["SECURITY_AUDITOR", "ADMINISTRATOR"] },
  { key: "patient", label: "nav_patient", roles: ["PATIENT"] },
  { key: "users", label: "nav_users", roles: ["ADMINISTRATOR"] },
  { key: "account", label: "nav_account", roles: ["ADMINISTRATOR", "VERIFIER", "LAB_TECHNICIAN", "SECURITY_AUDITOR", "CLINICIAN", "PATIENT"] },
];

function defaultViewForRole() {
  const first = NAV_ITEMS.find((item) => item.roles.includes(currentRole));
  return first ? first.key : "dashboard";
}

function buildNav() {
  const nav = document.getElementById("side-nav");
  nav.innerHTML = "";
  NAV_ITEMS.filter((item) => item.roles.includes(currentRole)).forEach((item) => {
    const btn = document.createElement("button");
    btn.textContent = i18n.t(item.label);
    btn.dataset.view = item.key;
    btn.addEventListener("click", () => navigateTo(item.key));
    nav.appendChild(btn);
  });
}

const VIEW_RENDERERS = {
  dashboard: renderDashboard,
  orders: renderOrders,
  myresults: renderMyResults,
  specimens: renderSpecimens,
  results: renderResults,
  catalog: renderCatalog,
  audit: renderAudit,
  patient: renderPatientPortal,
  users: renderUsers,
  account: renderAccount,
};

function navigateTo(view) {
  document.querySelectorAll("#side-nav button").forEach((b) => b.classList.toggle("active", b.dataset.view === view));
  const main = document.getElementById("main-content");
  main.innerHTML = "";
  (VIEW_RENDERERS[view] || renderDashboard)(main);
}

// ---------- Dashboard / Analytics ----------

async function renderDashboard(main) {
  main.innerHTML = `
    <div class="card">
      <h2 data-i18n="analytics">${i18n.t("analytics")}</h2>
      <div class="metrics" id="metric-cards"></div>
      <canvas id="workload-chart" height="90"></canvas>
    </div>
    <div class="card">
      <h2 data-i18n="queue_depths">${i18n.t("queue_depths")}</h2>
      <table><thead><tr><th>Queue</th><th>Depth</th></tr></thead><tbody id="queue-body"></tbody></table>
    </div>`;

  try {
    const summary = await api("/api/v1/analytics/summary");
    document.getElementById("metric-cards").innerHTML = `
      <div class="metric"><div class="value">${summary.averageTurnaroundMinutes}</div><div class="label">${i18n.t("avg_turnaround")}</div></div>
      <div class="metric"><div class="value">${summary.qcFailureRatePercent}%</div><div class="label">${i18n.t("qc_failure_rate")}</div></div>
      <div class="metric"><div class="value">${summary.totalResults}</div><div class="label">${i18n.t("total_results")}</div></div>`;

    const labels = Object.keys(summary.workloadByAnalyzer);
    const values = Object.values(summary.workloadByAnalyzer);
    if (analyticsChart) analyticsChart.destroy();
    if (window.Chart && labels.length) {
      // Canvas drawing cannot use CSS variables directly, so read the active
      // theme's colors from the document and hand them to Chart.js.
      const css = getComputedStyle(document.documentElement);
      const primary = css.getPropertyValue("--primary").trim() || "#1d4ed8";
      const muted = css.getPropertyValue("--text-muted").trim() || "#55688c";
      const grid = css.getPropertyValue("--border").trim() || "#d5e1f7";
      analyticsChart = new Chart(document.getElementById("workload-chart"), {
        type: "bar",
        data: { labels, datasets: [{ label: "Results per analyzer", data: values, backgroundColor: primary, borderRadius: 6 }] },
        options: {
          responsive: true,
          plugins: { legend: { display: false } },
          scales: {
            x: { ticks: { color: muted }, grid: { color: grid } },
            y: { ticks: { color: muted }, grid: { color: grid }, beginAtZero: true },
          },
        },
      });
    }
  } catch (err) {
    document.getElementById("metric-cards").textContent = err.message;
  }

  try {
    const depths = await api("/api/v1/analytics/queue-depths");
    document.getElementById("queue-body").innerHTML = Object.entries(depths)
      .map(([name, depth]) => `<tr><td>${escapeHtml(name)}</td><td>${depth}</td></tr>`)
      .join("") || `<tr><td colspan="2">-</td></tr>`;
  } catch (_) { /* queue depths are non-critical for the dashboard */ }
}

// Re-draw the dashboard (so the chart picks up new colors) when the theme is switched.
document.addEventListener("themechange", () => {
  const active = document.querySelector("#side-nav button.active");
  if (active && active.dataset.view === "dashboard") {
    renderDashboard(document.getElementById("main-content"));
  }
});

// ---------- Orders ----------

function renderOrders(main) {
  main.innerHTML = `
    <div class="card">
      <h2>${i18n.t("place_order")}</h2>
      <form class="inline" id="order-form">
        <div class="field"><label>${i18n.t("patient_reference")}</label><input name="patientReference" required></div>
        <div class="field"><label>${i18n.t("ordering_clinician")}</label><input name="orderingClinician"></div>
        <div class="field"><label>${i18n.t("test_code")}</label><input name="testCode" required placeholder="GLU"></div>
        <div class="field"><label>${i18n.t("patient_username_optional")}</label><input name="patientUsername"></div>
        <button type="submit">${i18n.t("submit")}</button>
      </form>
      <p id="order-result"></p>
    </div>`;

  document.getElementById("order-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const form = new FormData(e.target);
    const body = Object.fromEntries(form.entries());
    const resultEl = document.getElementById("order-result");
    try {
      const specimen = await api("/api/v1/orders", { method: "POST", body: JSON.stringify(body) });
      resultEl.innerHTML = `<span class="badge ok">OK</span> ${i18n.t("barcode")}: <b>${escapeHtml(specimen.barcode)}</b>`;
      e.target.reset();
    } catch (err) {
      resultEl.innerHTML = `<span class="badge bad">${escapeHtml(err.message)}</span>`;
    }
  });
}

// ---------- Specimens ----------

function renderSpecimens(main) {
  main.innerHTML = `
    <div class="card">
      <h2>${i18n.t("scan_specimen")}</h2>
      <form class="inline" id="scan-form">
        <div class="field"><label>${i18n.t("barcode")}</label><input name="barcode" required></div>
        <div class="field"><label>${i18n.t("target_stage")}</label>
          <select name="targetStage">
            <option>COLLECTED</option><option>IN_TRANSIT</option><option>RECEIVED</option><option>IN_ANALYSIS</option>
          </select>
        </div>
        <div class="field"><label>${i18n.t("location")}</label><input name="location"></div>
        <button type="submit">${i18n.t("scan")}</button>
      </form>
      <p id="scan-result"></p>
    </div>
    <div class="card">
      <h2>${i18n.t("custody_history")}</h2>
      <form class="inline" id="history-form">
        <div class="field"><label>${i18n.t("barcode")}</label><input name="barcode" required></div>
        <button type="submit">${i18n.t("submit")}</button>
      </form>
      <table><thead><tr><th>${i18n.t("when")}</th><th>Stage</th><th>${i18n.t("actor")}</th><th>${i18n.t("location")}</th></tr></thead>
        <tbody id="history-body"></tbody></table>
    </div>
    <div class="card">
      <h2>${i18n.t("analyzer_simulator")}</h2>
      <p>${i18n.t("analyzer_simulator_hint")}</p>
      <form class="inline" id="simulator-form">
        <div class="field"><label>${i18n.t("barcode")}</label><input name="specimenBarcode" required></div>
        <div class="field"><label>${i18n.t("test_code")}</label><input name="testCode" value="GLU" required></div>
        <div class="field"><label>${i18n.t("result_value")}</label><input name="resultValue" inputmode="decimal" required></div>
        <div class="field"><label>${i18n.t("unit")}</label><input name="unit" value="mg/dL"></div>
        <button type="submit">${i18n.t("send_result")}</button>
      </form>
      <p id="simulator-result"></p>
    </div>`;

  document.getElementById("scan-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const { barcode, targetStage, location } = Object.fromEntries(new FormData(e.target).entries());
    const resultEl = document.getElementById("scan-result");
    try {
      const specimen = await api(`/api/v1/specimens/${encodeURIComponent(barcode)}/scan`, {
        method: "POST", body: JSON.stringify({ targetStage, location }),
      });
      resultEl.innerHTML = `<span class="badge ok">${specimen.state}</span>`;
    } catch (err) {
      resultEl.innerHTML = `<span class="badge bad">${escapeHtml(err.message)}</span>`;
    }
  });

  document.getElementById("simulator-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const body = Object.fromEntries(new FormData(e.target).entries());
    const resultEl = document.getElementById("simulator-result");
    try {
      const outcome = await api("/api/v1/analyzer-simulator/results", {
        method: "POST", body: JSON.stringify(body),
      });
      const cls = outcome.accepted ? "ok" : "bad";
      const text = outcome.accepted ? outcome.qcStatus : outcome.message;
      resultEl.innerHTML = `<span class="badge ${cls}">${escapeHtml(text)}</span>`;
    } catch (err) {
      resultEl.innerHTML = `<span class="badge bad">${escapeHtml(err.message)}</span>`;
    }
  });

  document.getElementById("history-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const { barcode } = Object.fromEntries(new FormData(e.target).entries());
    try {
      const events = await api(`/api/v1/specimens/${encodeURIComponent(barcode)}/custody-history`);
      document.getElementById("history-body").innerHTML = events.map((ev) => `
        <tr><td>${new Date(ev.occurredAt).toLocaleString()}</td><td>${ev.stage}</td>
        <td>${escapeHtml(ev.actorUsername)}</td><td>${escapeHtml(ev.location || "")}</td></tr>`).join("");
    } catch (err) {
      document.getElementById("history-body").innerHTML = `<tr><td colspan="4">${escapeHtml(err.message)}</td></tr>`;
    }
  });
}

// ---------- Results (verifier work list) ----------

const RESULTS_TABS = [
  { state: "PENDING_VERIFICATION", label: "pending_verification", action: "verify" },
  { state: "VERIFIED", label: "verified_awaiting_release", action: "release" },
  { state: "RELEASED", label: "released", action: "correct" },
  { state: "AMENDED", label: "amended", action: "correct" },
  { state: "QC_FAILED", label: "qc_failed_tab", action: "requeue" },
];
let activeResultsTab = "PENDING_VERIFICATION";

async function renderResults(main) {
  main.innerHTML = `
    <div class="card">
      <h2 id="results-heading"></h2>
      <div class="tabs" id="results-tabs"></div>
      <table><thead><tr><th>ID</th><th>Barcode</th><th>Value</th><th>State</th><th></th></tr></thead>
        <tbody id="results-body"></tbody></table>
    </div>`;

  const tabsEl = document.getElementById("results-tabs");
  RESULTS_TABS.forEach((tab) => {
    const btn = document.createElement("button");
    btn.textContent = i18n.t(tab.label);
    btn.className = "secondary";
    btn.dataset.state = tab.state;
    btn.addEventListener("click", () => {
      activeResultsTab = tab.state;
      renderResultsTabs();
      loadResults();
    });
    tabsEl.appendChild(btn);
  });
  renderResultsTabs();
  await loadResults();
}

function renderResultsTabs() {
  document.querySelectorAll("#results-tabs button").forEach((b) =>
    b.classList.toggle("active", b.dataset.state === activeResultsTab));
  const tab = RESULTS_TABS.find((t) => t.state === activeResultsTab);
  document.getElementById("results-heading").textContent = i18n.t(tab.label);
}

async function loadResults() {
  const body = document.getElementById("results-body");
  if (!body) return;
  const tab = RESULTS_TABS.find((t) => t.state === activeResultsTab);
  try {
    const page = await api(`/api/v1/results?state=${activeResultsTab}&size=50`);
    body.innerHTML = page.content.map((r) => `
      <tr>
        <td>${r.id}</td>
        <td>${escapeHtml(r.specimen.barcode)}</td>
        <td>${escapeHtml(r.currentValue)} ${escapeHtml(r.unit || "")}</td>
        <td><span class="badge info">${r.state}</span>
          ${r.state === "QC_FAILED" && r.qcFailureReason ? `<div>${escapeHtml(r.qcFailureReason)}</div>` : ""}
          ${r.state === "VERIFIED" && r.verifiedByUsername ? `<div>${i18n.t("verified_by")}: ${escapeHtml(r.verifiedByUsername)}</div>` : ""}</td>
        <td class="row-actions">
          ${tab.action === "verify" ? `<button data-action="verify" data-id="${r.id}">${i18n.t("verify")}</button>` : ""}
          ${tab.action === "verify" ? `<button class="secondary" data-action="reject" data-id="${r.id}">${i18n.t("reject")}</button>` : ""}
          ${tab.action === "release" ? (r.verifiedByUsername === currentUsername()
              ? `<button disabled title="${escapeHtml(i18n.t("release_other_user"))}">${i18n.t("release")}</button><div>${i18n.t("release_other_user")}</div>`
              : `<button data-action="release" data-id="${r.id}">${i18n.t("release")}</button>`) : ""}
          ${tab.action === "requeue" ? `<button data-action="requeue" data-id="${r.id}">${i18n.t("requeue")}</button>` : ""}
          ${tab.action === "correct" ? `<button class="secondary" data-action="correct" data-id="${r.id}">${i18n.t("correct")}</button>` : ""}
          ${tab.action === "correct" ? `<button class="secondary" data-action="report" data-id="${r.id}">${i18n.t("download_report")}</button>` : ""}
          ${tab.action === "correct" ? `<button class="secondary" data-action="fhir" data-id="${r.id}">${i18n.t("view_fhir")}</button>` : ""}
        </td>
      </tr>`).join("") || `<tr><td colspan="5">-</td></tr>`;

    body.querySelectorAll("button[data-action='verify']").forEach((btn) => {
      btn.addEventListener("click", async () => {
        try {
          await api(`/api/v1/results/${btn.dataset.id}/verify`, { method: "POST" });
          await loadResults();
        } catch (err) {
          alert(err.message);
        }
      });
    });
    body.querySelectorAll("button[data-action='release']").forEach((btn) => {
      btn.addEventListener("click", async () => {
        try {
          await api(`/api/v1/results/${btn.dataset.id}/release`, { method: "POST" });
          await loadResults();
        } catch (err) {
          alert(err.message);
        }
      });
    });
    body.querySelectorAll("button[data-action='reject']").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const reason = prompt(i18n.t("reason"));
        if (reason === null || reason.trim() === "") { alert(i18n.t("reason")); return; }
        try {
          await api(`/api/v1/results/${btn.dataset.id}/reject`, {
            method: "POST", body: JSON.stringify({ reason: reason.trim() }),
          });
          await loadResults();
        } catch (err) {
          alert(err.message);
        }
      });
    });
    body.querySelectorAll("button[data-action='requeue']").forEach((btn) => {
      btn.addEventListener("click", async () => {
        if (!window.confirm(i18n.t("confirm_requeue"))) return;
        try {
          await api(`/api/v1/results/${btn.dataset.id}/requeue`, { method: "POST" });
          await loadResults();
        } catch (err) {
          alert(err.message);
        }
      });
    });
    body.querySelectorAll("button[data-action='correct']").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const newValue = prompt(i18n.t("new_value"));
        if (newValue === null) return;
        const reason = prompt(i18n.t("reason"));
        if (reason === null || reason.trim() === "") { alert(i18n.t("reason")); return; }
        try {
          await api(`/api/v1/results/${btn.dataset.id}/correct`, {
            method: "POST", body: JSON.stringify({ newValue, reason }),
          });
          await loadResults();
        } catch (err) {
          alert(err.message);
        }
      });
    });
    // Downloads/opens use fetch + Blob rather than a plain <a href>, so the
    // JWT travels only in the Authorization header - never in the URL,
    // where it would leak into browser history and server access logs.
    body.querySelectorAll("button[data-action='report']").forEach((btn) => {
      btn.addEventListener("click", () => downloadReport(btn.dataset.id));
    });
    body.querySelectorAll("button[data-action='fhir']").forEach((btn) => {
      btn.addEventListener("click", () => viewFhir(btn.dataset.id));
    });
  } catch (err) {
    body.innerHTML = `<tr><td colspan="5">${escapeHtml(err.message)}</td></tr>`;
  }
}

async function downloadReport(resultId) {
  try {
    const res = await fetch(`/api/v1/results/${resultId}/report.pdf`, {
      headers: { Authorization: "Bearer " + accessToken },
    });
    if (!res.ok) throw new Error("HTTP " + res.status);
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `result-${resultId}-report.pdf`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 10000);
  } catch (err) {
    alert(err.message);
  }
}

async function viewFhir(resultId) {
  try {
    const observation = await api(`/api/v1/results/${resultId}/fhir`);
    const blob = new Blob([JSON.stringify(observation, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    window.open(url, "_blank");
    setTimeout(() => URL.revokeObjectURL(url), 10000);
  } catch (err) {
    alert(err.message);
  }
}

// ---------- Test catalog ----------

async function renderCatalog(main) {
  main.innerHTML = `
    <div class="card">
      <h2>${i18n.t("add_test")}</h2>
      <form class="inline" id="test-form">
        <div class="field"><label>${i18n.t("test_code")}</label><input name="testCode" required></div>
        <div class="field"><label>${i18n.t("test_name")}</label><input name="testName" required></div>
        <div class="field"><label>${i18n.t("specimen_type")}</label><input name="specimenType" required></div>
        <div class="field"><label>${i18n.t("unit")}</label><input name="unit"></div>
        <div class="field"><label>${i18n.t("turnaround_minutes")}</label><input name="turnaroundTargetMinutes" type="number" value="60" required></div>
        <button type="submit">${i18n.t("submit")}</button>
      </form>
      <p id="test-form-result"></p>
    </div>
    <div class="card">
      <h2>${i18n.t("test_catalog")}</h2>
      <table><thead><tr><th>${i18n.t("test_code")}</th><th>${i18n.t("test_name")}</th><th>${i18n.t("specimen_type")}</th><th>${i18n.t("unit")}</th></tr></thead>
        <tbody id="catalog-body"></tbody></table>
    </div>`;

  async function reload() {
    const tests = await api("/api/v1/catalog");
    document.getElementById("catalog-body").innerHTML = tests.map((t) => `
      <tr><td>${escapeHtml(t.testCode)}</td><td>${escapeHtml(t.testName)}</td>
      <td>${escapeHtml(t.specimenType)}</td><td>${escapeHtml(t.unit || "")}</td></tr>`).join("");
  }
  await reload();

  document.getElementById("test-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const body = Object.fromEntries(new FormData(e.target).entries());
    body.turnaroundTargetMinutes = Number(body.turnaroundTargetMinutes);
    const resultEl = document.getElementById("test-form-result");
    try {
      await api("/api/v1/catalog", { method: "POST", body: JSON.stringify(body) });
      resultEl.innerHTML = `<span class="badge ok">OK</span>`;
      e.target.reset();
      await reload();
    } catch (err) {
      resultEl.innerHTML = `<span class="badge bad">${escapeHtml(err.message)}</span>`;
    }
  });
}

// ---------- User management (administrator) ----------

const ALL_ROLES = ["CLINICIAN", "LAB_TECHNICIAN", "VERIFIER", "ADMINISTRATOR", "SECURITY_AUDITOR", "PATIENT"];

async function renderUsers(main) {
  const roleOptions = (selected) => ALL_ROLES
    .map((r) => `<option value="${r}"${r === selected ? " selected" : ""}>${r}</option>`).join("");
  main.innerHTML = `
    <div class="card">
      <h2>${i18n.t("add_user")}</h2>
      <form class="inline" id="user-form">
        <div class="field"><label>${i18n.t("username")}</label><input name="username" required minlength="3" maxlength="32" autocomplete="off"></div>
        <div class="field"><label>${i18n.t("password")}</label><input name="password" type="password" required minlength="12" maxlength="128" autocomplete="new-password"></div>
        <div class="field"><label>${i18n.t("role")}</label><select name="role">${roleOptions("CLINICIAN")}</select></div>
        <button type="submit">${i18n.t("submit")}</button>
      </form>
      <p id="user-form-result"></p>
    </div>
    <div class="card">
      <h2>${i18n.t("nav_users")}</h2>
      <p id="users-message"></p>
      <table><thead><tr><th>${i18n.t("username")}</th><th>${i18n.t("role")}</th><th>${i18n.t("status")}</th>
        <th>${i18n.t("new_password")}</th><th></th></tr></thead>
        <tbody id="users-body"></tbody></table>
    </div>`;

  const messageEl = document.getElementById("users-message");
  const show = (cls, text) => { messageEl.innerHTML = `<span class="badge ${cls}">${escapeHtml(text)}</span>`; };

  async function reload() {
    const users = await api("/api/v1/admin/users");
    document.getElementById("users-body").innerHTML = users.map((u) => `
      <tr data-id="${u.id}" data-enabled="${u.enabled}">
        <td>${escapeHtml(u.username)}</td>
        <td><select class="role-select">${roleOptions(u.role)}</select></td>
        <td><span class="badge ${u.enabled ? "ok" : "bad"}">${i18n.t(u.enabled ? "enabled" : "disabled")}</span></td>
        <td><input class="inline-pw" type="password" minlength="12" maxlength="128" autocomplete="new-password">
            <button type="button" data-action="password">${i18n.t("save")}</button></td>
        <td><button type="button" data-action="toggle">${i18n.t(u.enabled ? "disable" : "enable")}</button>
            <button type="button" data-action="delete">${i18n.t("delete")}</button></td>
      </tr>`).join("");
  }

  async function send(id, method, body) {
    try {
      await api("/api/v1/admin/users/" + id, { method, body: body ? JSON.stringify(body) : undefined });
      show("ok", "OK");
    } catch (err) {
      show("bad", err.message);
    }
    await reload();
  }

  await reload();

  document.getElementById("user-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const body = Object.fromEntries(new FormData(e.target).entries());
    const resultEl = document.getElementById("user-form-result");
    try {
      await api("/api/v1/admin/users", { method: "POST", body: JSON.stringify(body) });
      resultEl.innerHTML = `<span class="badge ok">OK</span>`;
      e.target.reset();
      await reload();
    } catch (err) {
      resultEl.innerHTML = `<span class="badge bad">${escapeHtml(err.message)}</span>`;
    }
  });

  const tbody = document.getElementById("users-body");
  tbody.addEventListener("change", (e) => {
    if (!e.target.classList.contains("role-select")) return;
    const row = e.target.closest("tr");
    send(row.dataset.id, "PUT", { role: e.target.value });
  });
  tbody.addEventListener("click", (e) => {
    const button = e.target.closest("button[data-action]");
    if (!button) return;
    const row = button.closest("tr");
    const id = row.dataset.id;
    const action = button.dataset.action;
    if (action === "toggle") {
      send(id, "PUT", { enabled: row.dataset.enabled !== "true" });
    } else if (action === "delete") {
      if (window.confirm(i18n.t("confirm_delete_user"))) send(id, "DELETE");
    } else if (action === "password") {
      const input = row.querySelector(".inline-pw");
      if (input.value.length < 12) { show("bad", i18n.t("password_too_short")); return; }
      send(id, "PUT", { password: input.value });
    }
  });
}

// ---------- My account (every role): change own password ----------

function renderAccount(main) {
  main.innerHTML = `
    <div class="card">
      <h2>${i18n.t("change_password")}</h2>
      <form class="inline" id="password-form">
        <div class="field"><label>${i18n.t("current_password")}</label><input name="currentPassword" type="password" required maxlength="128" autocomplete="current-password"></div>
        <div class="field"><label>${i18n.t("new_password")}</label><input name="newPassword" type="password" required minlength="12" maxlength="128" autocomplete="new-password"></div>
        <div class="field"><label>${i18n.t("confirm_password")}</label><input name="newPassword2" type="password" required minlength="12" maxlength="128" autocomplete="new-password"></div>
        <button type="submit">${i18n.t("save")}</button>
      </form>
      <p id="password-form-result"></p>
    </div>`;
  document.getElementById("password-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(e.target).entries());
    const resultEl = document.getElementById("password-form-result");
    if (data.newPassword !== data.newPassword2) {
      resultEl.innerHTML = `<span class="badge bad">${escapeHtml(i18n.t("passwords_do_not_match"))}</span>`;
      return;
    }
    try {
      await api("/api/v1/account/password", {
        method: "POST",
        body: JSON.stringify({ currentPassword: data.currentPassword, newPassword: data.newPassword }),
      });
      // The server revoked every token of this user, so log in again with the new password.
      clearSession();
      if (stompClient) { stompClient.deactivate(); stompClient = null; }
      showLogin();
      const loginMessage = document.getElementById("login-error");
      loginMessage.className = "ok";
      loginMessage.textContent = i18n.t("password_changed_login_again");
    } catch (err) {
      resultEl.innerHTML = `<span class="badge bad">${escapeHtml(err.message)}</span>`;
    }
  });
}

// ---------- Audit log ----------

async function renderAudit(main) {
  main.innerHTML = `
    <div class="card">
      <h2>${i18n.t("audit_log")}</h2>
      <table><thead><tr><th>${i18n.t("when")}</th><th>${i18n.t("actor")}</th><th>${i18n.t("action")}</th><th>Target</th><th>${i18n.t("allowed")}</th></tr></thead>
        <tbody id="audit-body"></tbody></table>
    </div>`;
  try {
    const page = await api("/api/v1/audit?size=50");
    document.getElementById("audit-body").innerHTML = page.content.map((a) => `
      <tr>
        <td>${new Date(a.occurredAt).toLocaleString()}</td>
        <td>${escapeHtml(a.actorUsername)}</td>
        <td>${escapeHtml(a.action)}</td>
        <td>${escapeHtml(a.targetType || "")} ${escapeHtml(a.targetId || "")}</td>
        <td><span class="badge ${a.allowed ? "ok" : "bad"}">${a.allowed}</span></td>
      </tr>`).join("");
  } catch (err) {
    document.getElementById("audit-body").innerHTML = `<tr><td colspan="5">${escapeHtml(err.message)}</td></tr>`;
  }
}

// ---------- Patient portal ----------

// ---------- Clinician: results of my orders ----------

async function renderMyResults(main) {
  main.innerHTML = `
    <div class="card">
      <h2>${i18n.t("nav_my_results")}</h2>
      <table><thead><tr><th>${i18n.t("order_number")}</th><th>${i18n.t("patient_reference")}</th><th>${i18n.t("test_code")}</th>
        <th>${i18n.t("result_value")}</th><th>${i18n.t("status")}</th><th></th></tr></thead>
        <tbody id="my-results-body"></tbody></table>
    </div>`;
  const body = document.getElementById("my-results-body");
  try {
    const results = await api("/api/v1/clinician/my-results");
    body.innerHTML = results.map((r) => `
      <tr>
        <td>${escapeHtml(r.orderNumber)}</td>
        <td>${escapeHtml(r.patientReference)}</td>
        <td>${escapeHtml(r.testCode)}</td>
        <td>${escapeHtml(r.value)} ${escapeHtml(r.unit || "")}</td>
        <td><span class="badge ok">${r.state}</span></td>
        <td class="row-actions">
          <button class="secondary" data-action="report" data-id="${r.id}">${i18n.t("download_report")}</button>
          <button class="secondary" data-action="fhir" data-id="${r.id}">${i18n.t("view_fhir")}</button>
        </td>
      </tr>`).join("") || `<tr><td colspan="6">-</td></tr>`;
    body.querySelectorAll("button[data-action='report']").forEach((btn) => {
      btn.addEventListener("click", () => downloadReport(btn.dataset.id));
    });
    body.querySelectorAll("button[data-action='fhir']").forEach((btn) => {
      btn.addEventListener("click", () => viewFhir(btn.dataset.id));
    });
  } catch (err) {
    body.innerHTML = `<tr><td colspan="6">${escapeHtml(err.message)}</td></tr>`;
  }
}

async function renderPatientPortal(main) {
  main.innerHTML = `
    <div class="card">
      <h2>${i18n.t("my_results")}</h2>
      <table><thead><tr><th>${i18n.t("test_code")}</th><th>Value</th><th>State</th><th></th></tr></thead>
        <tbody id="patient-body"></tbody></table>
    </div>`;
  try {
    const results = await api("/api/v1/patient-portal/my-results");
    document.getElementById("patient-body").innerHTML = results.map((r) => `
      <tr>
        <td>${escapeHtml(r.specimen.order.testDefinition.testCode)}</td>
        <td>${escapeHtml(r.currentValue)} ${escapeHtml(r.unit || "")}</td>
        <td><span class="badge ok">${r.state}</span></td>
        <td><button class="secondary" data-action="report" data-id="${r.id}">${i18n.t("download_report")}</button></td>
      </tr>`).join("") || `<tr><td colspan="4">-</td></tr>`;
    document.querySelectorAll("#patient-body button[data-action='report']").forEach((btn) => {
      btn.addEventListener("click", () => downloadReport(btn.dataset.id));
    });
  } catch (err) {
    document.getElementById("patient-body").innerHTML = `<tr><td colspan="4">${escapeHtml(err.message)}</td></tr>`;
  }
}

// ---------- WebSocket (live updates) ----------

// Roles allowed to subscribe to the lab-internal live topics
// (/topic/notifications, /topic/results, /topic/work-queue), kept in sync
// with StompAuthChannelInterceptor.LAB_STAFF_ROLES / RESTRICTED_TOPICS and
// ResultsController/NotificationController on the backend. A
// CLINICIAN/PATIENT client must not even attempt these subscriptions: the
// backend rejects an unauthorized SUBSCRIBE with a STOMP ERROR frame, and
// per the STOMP protocol an ERROR frame closes the whole connection - so
// one bad subscription would silently kill every live update for that
// session, not just the restricted topic.
const LAB_STAFF_ROLES = ["LAB_TECHNICIAN", "VERIFIER", "ADMINISTRATOR", "SECURITY_AUDITOR"];

function connectWebSocket() {
  if (!window.SockJS || !window.StompJs) return; // CDN unreachable - dashboard still works via polling/manual refresh
  const statusEl = document.getElementById("ws-status");
  statusEl.textContent = i18n.t("connecting");

  stompClient = new StompJs.Client({
    webSocketFactory: () => new SockJS("/ws"),
    connectHeaders: { Authorization: "Bearer " + accessToken },
    reconnectDelay: 5000,
    onConnect: () => {
      statusEl.textContent = i18n.t("connected");
      if (LAB_STAFF_ROLES.includes(currentRole)) {
        stompClient.subscribe("/topic/notifications", (msg) => showToast(JSON.parse(msg.body)));
        stompClient.subscribe("/topic/results", () => { if (document.querySelector("#side-nav button.active")?.dataset.view === "results") loadResults(); });
        stompClient.subscribe("/topic/work-queue", () => { /* dashboard/specimens views can react here if desired */ });
      }
    },
    onWebSocketClose: () => { statusEl.textContent = i18n.t("disconnected"); },
  });
  stompClient.activate();
}

function showToast(notification) {
  const panel = document.getElementById("notif-panel");
  const toast = document.createElement("div");
  const sev = (notification.severity || "INFO").toLowerCase();
  toast.className = "toast " + (sev === "critical" || sev === "bad" ? "bad" : sev === "warning" ? "warn" : "");
  toast.textContent = notification.message;
  panel.appendChild(toast);
  setTimeout(() => toast.remove(), 8000);
}

// ---------- utils ----------

function escapeHtml(str) {
  return String(str ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

// ---------- language switcher ----------

document.querySelectorAll(".lang-switch button").forEach((btn) => {
  btn.addEventListener("click", () => {
    i18n.setLang(btn.dataset.lang);
    document.querySelectorAll(".lang-switch button").forEach((b) => b.classList.toggle("active", b === btn));
  });
});

// ---------- boot ----------

applyTranslations();
document.documentElement.dir = i18n.lang === "en" ? "ltr" : "rtl";
document.querySelectorAll(".lang-switch button").forEach((b) => b.classList.toggle("active", b.dataset.lang === i18n.lang));

if (accessToken && currentRole) {
  showApp();
} else {
  showLogin();
}

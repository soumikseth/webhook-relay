/* webhook-relay dashboard.
 * All rendering goes through createElement + textContent: webhook bodies and
 * headers are untrusted, so innerHTML would be an injection vector. */

const TOKEN_KEY = "relay.adminToken";

const state = {
  endpoints: [],
  events: [],
  status: "",
  selected: null,
  loading: false,
};

const $ = (sel, root = document) => root.querySelector(sel);

const drawer = $("#drawer");
const drawerBody = $("#drawer-body");
const drawerTitle = $("#drawer-title");
const modal = $("#modal");
const form = $("#endpoint-form");
const formError = $("#form-error");
const tokenInput = $("#token");
const toastEl = $("#toast");

function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(attrs)) {
    if (value === undefined || value === null) continue;
    if (key === "class") node.className = value;
    else if (key === "text") node.textContent = value;
    else if (key.startsWith("on") && typeof value === "function") {
      node.addEventListener(key.slice(2).toLowerCase(), value);
    } else {
      node.setAttribute(key, value);
    }
  }
  for (const child of children.flat()) {
    if (child === undefined || child === null || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

let toastTimer = null;
function toast(message, kind = "info") {
  toastEl.textContent = message;
  toastEl.className = "toast" + (kind === "error" ? " error" : "");
  toastEl.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    toastEl.hidden = true;
  }, 4200);
}

function getToken() {
  return sessionStorage.getItem(TOKEN_KEY) || "";
}

async function api(path, { method = "GET", body } = {}) {
  const headers = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (method !== "GET") headers["X-Admin-Token"] = getToken();

  const res = await fetch(path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });

  if (res.status === 204) return null;

  const data = await res.json().catch(() => null);
  if (!res.ok) {
    const error = new Error(data?.message || data?.error || `Request failed (${res.status})`);
    error.status = res.status;
    error.fields = data?.fields;
    throw error;
  }
  return data;
}

function handleError(error) {
  if (error.status === 401) {
    tokenInput.focus();
    toast("Admin token required. The dev default is `dev-token`.", "error");
    return;
  }
  toast(error.message || "Something went wrong.", "error");
}

/* ---------- data ---------- */

async function refresh() {
  if (state.loading) return;
  state.loading = true;
  try {
    const query = state.status
      ? `?status=${encodeURIComponent(state.status)}&limit=100`
      : "?limit=100";
    const [stats, endpoints, events] = await Promise.all([
      api("/api/stats"),
      api("/api/endpoints"),
      api("/api/events" + query),
    ]);
    state.endpoints = endpoints;
    state.events = events;
    renderStats(stats);
    renderEndpoints();
    renderEvents();
  } catch (error) {
    handleError(error);
  } finally {
    state.loading = false;
  }
}

/* ---------- rendering ---------- */

function formatTime(iso) {
  if (!iso) return "—";
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString();
}

function prettyBody(body) {
  if (!body) return "(empty body)";
  try {
    return JSON.stringify(JSON.parse(body), null, 2);
  } catch {
    return body;
  }
}

function renderStats(stats) {
  const container = $("#stats");
  container.replaceChildren();
  const cards = [
    ["Total", stats.total],
    ["Delivered", stats.delivered],
    ["Retrying", stats.retrying],
    ["Pending", stats.pending],
    ["Dead", stats.dead],
  ];
  for (const [label, value] of cards) {
    container.append(
      el("dl", { class: "stat" },
        el("dt", { text: label }),
        el("dd", { text: value })
      )
    );
  }
}

function renderEndpoints() {
  const container = $("#endpoints");
  const empty = $("#endpoints-empty");
  container.replaceChildren();
  empty.hidden = state.endpoints.length > 0;

  for (const endpoint of state.endpoints) {
    const ingestPath = `/in/${endpoint.slug}`;
    container.append(
      el("div", { class: "endpoint" },
        el("div", {},
          el("div", { class: "endpoint-title" },
            el("strong", { text: endpoint.name }),
            el("span", { class: "slug", text: ingestPath })
          ),
          el("div", { class: "endpoint-target", text: "→ " + endpoint.targetUrl }),
          el("div", { class: "endpoint-meta" },
            el("span", { class: "chip " + (endpoint.active ? "on" : "off"), text: endpoint.active ? "active" : "paused" }),
            el("span", { class: "chip", text: endpoint.maxAttempts + " attempts" }),
            el("span", { class: "chip", text: endpoint.hasSecret ? "signed" : "unsigned" })
          )
        ),
        el("div", { class: "endpoint-actions" },
          el("button", { class: "btn small", type: "button", "data-copy": ingestPath, text: "Copy URL" }),
          el("button", { class: "btn small danger", type: "button", "data-delete": endpoint.id, text: "Delete" })
        )
      )
    );
  }
}

function renderEvents() {
  const body = $("#events-body");
  const empty = $("#events-empty");
  body.replaceChildren();
  empty.hidden = state.events.length > 0;

  for (const event of state.events) {
    const row = el("tr", { "data-id": event.id },
      el("td", {}, el("span", { class: "status " + event.status, text: event.status })),
      el("td", { class: "cell-mono", text: event.endpointSlug }),
      el("td", { class: "cell-mono", text: event.method }),
      el("td", { class: "cell-time", text: formatTime(event.receivedAt) }),
      el("td", { class: "cell-mono", text: `${event.attemptCount}/${event.maxAttempts}` }),
      el("td", { class: "cell-error", text: event.lastError || "" })
    );
    body.append(row);
  }
}

function meta(label, value) {
  return el("dl", { class: "meta" }, el("dt", { text: label }), el("dd", { text: value }));
}

function renderDrawer(detail) {
  const s = detail.summary;
  drawerTitle.textContent = s.id;

  const replay = el("button", { class: "btn primary small", type: "button", text: "Replay event" });
  replay.addEventListener("click", async () => {
    replay.disabled = true;
    replay.textContent = "Queuing…";
    try {
      await api(`/api/events/${s.id}/replay`, { method: "POST" });
      toast("Replay queued");
      closeDrawer();
      refresh();
    } catch (error) {
      handleError(error);
      replay.disabled = false;
      replay.textContent = "Replay event";
    }
  });

  const headerRows = Object.entries(detail.headers || {}).map(([name, values]) =>
    el("tr", {}, el("td", { text: name }), el("td", { text: (values || []).join(", ") }))
  );

  const attempts = (detail.attempts || []).map((a) =>
    el("div", { class: "attempt" },
      el("div", { class: "attempt-head" },
        el("strong", { text: `Attempt ${a.attemptNo}` }),
        el("span", { class: "cell-mono", text: `${a.statusCode ?? "—"} · ${a.durationMs} ms · ${formatTime(a.attemptedAt)}` })
      ),
      a.error ? el("div", { class: "attempt-error", text: a.error }) : null,
      a.responseBody ? el("pre", { class: "code", text: a.responseBody }) : null
    )
  );

  drawerBody.replaceChildren(
    el("div", { class: "meta-grid" },
      meta("Status", s.status),
      meta("Endpoint", s.endpointSlug),
      meta("Method", s.method),
      meta("Attempts", `${s.attemptCount}/${s.maxAttempts}`),
      meta("Received", formatTime(s.receivedAt)),
      meta("Next attempt", formatTime(s.nextAttemptAt)),
      meta("Delivered", formatTime(s.deliveredAt)),
      meta("Last error", s.lastError || "—")
    ),
    el("div", { class: "section-title" }, "Actions"),
    replay,
    el("div", { class: "section-title" }, "Payload"),
    el("pre", { class: "code", text: prettyBody(detail.body) }),
    el("div", { class: "section-title" }, "Headers"),
    headerRows.length
      ? el("table", { class: "headers" }, el("tbody", {}, ...headerRows))
      : el("p", { class: "empty", text: "No headers captured." }),
    el("div", { class: "section-title" }, "Delivery attempts"),
    attempts.length ? el("div", {}, ...attempts) : el("p", { class: "empty", text: "No attempts yet." })
  );
}

/* ---------- interactions ---------- */

async function openDetail(id) {
  try {
    const detail = await api(`/api/events/${id}`);
    state.selected = detail;
    renderDrawer(detail);
    drawer.hidden = false;
    requestAnimationFrame(() => drawer.classList.add("open"));
  } catch (error) {
    handleError(error);
  }
}

function closeDrawer() {
  drawer.classList.remove("open");
  setTimeout(() => {
    drawer.hidden = true;
  }, 220);
  state.selected = null;
}

function openModal() {
  form.reset();
  formError.hidden = true;
  modal.hidden = false;
  $("input[name=name]", form)?.focus();
}

function closeModal() {
  modal.hidden = true;
}

async function copyText(value) {
  try {
    await navigator.clipboard.writeText(value);
    toast("Copied");
  } catch {
    const area = el("textarea", {});
    area.value = value;
    document.body.append(area);
    area.select();
    try {
      document.execCommand("copy");
      toast("Copied");
    } catch {
      toast("Copy failed — select the URL manually.", "error");
    }
    area.remove();
  }
}

$("#endpoints").addEventListener("click", async (event) => {
  const copy = event.target.closest("[data-copy]");
  if (copy) {
    await copyText(location.origin + copy.getAttribute("data-copy"));
    return;
  }
  const remove = event.target.closest("[data-delete]");
  if (remove) {
    if (!confirm("Delete this endpoint and all of its events?")) return;
    try {
      await api(`/api/endpoints/${remove.getAttribute("data-delete")}`, { method: "DELETE" });
      toast("Endpoint deleted");
      refresh();
    } catch (error) {
      handleError(error);
    }
  }
});

$("#events-body").addEventListener("click", (event) => {
  const row = event.target.closest("tr[data-id]");
  if (row) openDetail(row.getAttribute("data-id"));
});

$("#drawer-close").addEventListener("click", closeDrawer);
$("#new-endpoint").addEventListener("click", openModal);
$("#modal-close").addEventListener("click", closeModal);
$("#modal-cancel").addEventListener("click", closeModal);

modal.addEventListener("click", (event) => {
  if (event.target === modal) closeModal();
});

$("#status-filter").addEventListener("change", (event) => {
  state.status = event.target.value;
  refresh();
});

tokenInput.value = getToken();
tokenInput.addEventListener("change", () => {
  sessionStorage.setItem(TOKEN_KEY, tokenInput.value.trim());
  toast("Token saved for this tab");
});

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  formError.hidden = true;
  const data = new FormData(form);
  const payload = {
    name: String(data.get("name") || "").trim(),
    slug: String(data.get("slug") || "").trim() || null,
    targetUrl: String(data.get("targetUrl") || "").trim(),
    secret: String(data.get("secret") || "").trim() || null,
    maxAttempts: Number(data.get("maxAttempts")) || 6,
    active: data.get("active") === "on",
  };

  const submit = $("button[type=submit]", form);
  submit.disabled = true;
  try {
    await api("/api/endpoints", { method: "POST", body: payload });
    closeModal();
    toast("Endpoint created");
    refresh();
  } catch (error) {
    if (error.fields) {
      formError.textContent = Object.entries(error.fields)
        .map(([field, message]) => `${field}: ${message}`)
        .join(" · ");
      formError.hidden = false;
    } else {
      handleError(error);
    }
  } finally {
    submit.disabled = false;
  }
});

document.addEventListener("keydown", (event) => {
  if (event.key === "Escape") {
    if (!modal.hidden) closeModal();
    else if (!drawer.hidden) closeDrawer();
  }
});

refresh();
setInterval(() => {
  if (!document.hidden) refresh();
}, 3000);

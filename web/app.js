import {
  CLIPBOARD_SOURCE_NAME,
  CLIPBOARD_SOURCE_URL,
  DEFAULT_SOURCE_NAME,
  DEFAULT_SOURCE_URL,
  formatDisplayLine,
  formatShareableUri,
  normalizeSourceUrl,
  parseLines,
  shortSecretPreview,
  sortProxies,
} from "./parser.js";

const STORAGE_SOURCES_KEY = "proxy_scanner_sources_v1";
const STORAGE_ACTIVE_KEY = "proxy_scanner_active_source_v1";
const STORAGE_BANNER_DISMISSED_KEY = "proxy_scanner_ios_banner_dismissed";
const STORAGE_CACHED_TEXT_PREFIX = "proxy_scanner_cache_";

const el = {
  activeSourceChip: document.getElementById("activeSourceChip"),
  activeSourceLabel: document.getElementById("activeSourceLabel"),
  refreshBtn: document.getElementById("refreshBtn"),
  clipboardBtn: document.getElementById("clipboardBtn"),
  sourcesBtn: document.getElementById("sourcesBtn"),
  iosInstallBanner: document.getElementById("iosInstallBanner"),
  dismissInstallBanner: document.getElementById("dismissInstallBanner"),
  totalCount: document.getElementById("totalCount"),
  typeBreakdown: document.getElementById("typeBreakdown"),
  validCount: document.getElementById("validCount"),
  avgLatencyLabel: document.getElementById("avgLatencyLabel"),
  probeMeta: document.getElementById("probeMeta"),
  searchInput: document.getElementById("searchInput"),
  loadingBox: document.getElementById("loadingBox"),
  emptyBox: document.getElementById("emptyBox"),
  emptyTitle: document.getElementById("emptyTitle"),
  emptyHint: document.getElementById("emptyHint"),
  retryBtn: document.getElementById("retryBtn"),
  proxyList: document.getElementById("proxyList"),
  sourcesModal: document.getElementById("sourcesModal"),
  closeSourcesBtn: document.getElementById("closeSourcesBtn"),
  txtFileInput: document.getElementById("txtFileInput"),
  modalPasteBtn: document.getElementById("modalPasteBtn"),
  addSourceForm: document.getElementById("addSourceForm"),
  sourceNameInput: document.getElementById("sourceNameInput"),
  sourceUrlInput: document.getElementById("sourceUrlInput"),
  sourcesList: document.getElementById("sourcesList"),
  pasteModal: document.getElementById("pasteModal"),
  closePasteBtn: document.getElementById("closePasteBtn"),
  cancelPasteBtn: document.getElementById("cancelPasteBtn"),
  applyPasteBtn: document.getElementById("applyPasteBtn"),
  pasteTextarea: document.getElementById("pasteTextarea"),
  toast: document.getElementById("toast"),
  filterPills: Array.from(document.querySelectorAll(".pill[data-filter]")),
};

const state = {
  sources: loadSources(),
  activeSource: null,
  proxies: [],
  checkedAt: null,
  filter: "ALL",
  search: "",
};

state.activeSource = resolveActiveSource();

let toastTimer = null;

function showToast(message) {
  el.toast.textContent = message;
  el.toast.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.toast.classList.add("hidden"), 2200);
}

function loadSources() {
  const defaultSource = {
    id: "default",
    name: DEFAULT_SOURCE_NAME,
    url: DEFAULT_SOURCE_URL,
    isDefault: true,
  };
  try {
    const raw = localStorage.getItem(STORAGE_SOURCES_KEY);
    if (!raw) return [defaultSource];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [defaultSource];
    const custom = parsed.filter((s) => s && !s.isDefault && s.url && s.name);
    return [defaultSource, ...custom];
  } catch {
    return [defaultSource];
  }
}

function saveSources() {
  localStorage.setItem(STORAGE_SOURCES_KEY, JSON.stringify(state.sources));
}

function resolveActiveSource() {
  const savedUrl = localStorage.getItem(STORAGE_ACTIVE_KEY);
  return (
    state.sources.find((s) => s.url === savedUrl) ||
    state.sources[0]
  );
}

function setActiveSource(source) {
  state.activeSource = source;
  localStorage.setItem(STORAGE_ACTIVE_KEY, source.url);
  el.activeSourceLabel.textContent = source.name;
}

function maybeShowIosBanner() {
  const isIos =
    /iPhone|iPad|iPod/i.test(navigator.userAgent) ||
    (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  const isStandalone =
    window.navigator.standalone === true ||
    window.matchMedia("(display-mode: standalone)").matches;
  const dismissed = localStorage.getItem(STORAGE_BANNER_DISMISSED_KEY) === "1";

  if (isIos && !isStandalone && !dismissed) {
    el.iosInstallBanner.classList.remove("hidden");
  }
}

async function fetchCheckedDefault() {
  try {
    const resp = await fetch("./data/checked-default.json", { cache: "no-cache" });
    if (!resp.ok) return null;
    return await resp.json();
  } catch {
    return null;
  }
}

function formatAge(isoString) {
  if (!isoString) return "";
  const ms = Date.now() - Date.parse(isoString);
  if (Number.isNaN(ms) || ms < 0) return "";
  const mins = Math.floor(ms / 60000);
  if (mins < 1) return "just now";
  if (mins < 60) return `${mins}m ago`;
  const hrs = Math.floor(mins / 60);
  if (hrs < 24) return `${hrs}h ago`;
  return `${Math.floor(hrs / 24)}d ago`;
}

async function loadActiveSource() {
  const source = state.activeSource;
  el.activeSourceLabel.textContent = source.name;
  el.loadingBox.classList.remove("hidden");
  el.emptyBox.classList.add("hidden");
  el.proxyList.innerHTML = "";

  let proxies = [];
  let checkedAt = null;
  let errorHint = null;

  try {
    if (source.url === CLIPBOARD_SOURCE_URL) {
      proxies = parseLines(source.rawText || "", source.url);
    } else if (source.rawText && source.url.startsWith("local://")) {
      proxies = parseLines(source.rawText, source.url);
    } else {
      let checkedPayload = null;
      if (source.url === DEFAULT_SOURCE_URL) {
        checkedPayload = await fetchCheckedDefault();
      }

      try {
        const resp = await fetch(source.url, { cache: "no-cache" });
        if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
        const text = await resp.text();
        localStorage.setItem(STORAGE_CACHED_TEXT_PREFIX + source.url, text);
        proxies = parseLines(text, source.url);
      } catch (err) {
        const cachedText = localStorage.getItem(STORAGE_CACHED_TEXT_PREFIX + source.url);
        if (cachedText) {
          proxies = parseLines(cachedText, source.url);
          showToast("Showing cached proxy list (offline)");
        } else if (checkedPayload?.proxies?.length) {
          proxies = checkedPayload.proxies.map((p) => ({
            uniqueKey: p.unique_key,
            server: p.server,
            port: p.port,
            type: p.type,
            secret: p.secret || null,
            username: null,
            password: null,
            sourceUrl: source.url,
            status: p.status || "UNTESTED",
            latencyMs: p.latency_ms ?? null,
          }));
        } else {
          errorHint =
            "Could not fetch this URL directly from the browser (it may be offline or block CORS). Try pasting the list or importing a .txt file.";
        }
      }

      if (checkedPayload?.proxies?.length && proxies.length) {
        checkedAt = checkedPayload.checked_at || null;
        const byKey = new Map(
          checkedPayload.proxies.map((item) => [item.unique_key, item])
        );
        proxies = proxies.map((proxy) => {
          const match = byKey.get(proxy.uniqueKey);
          if (!match) return proxy;
          return {
            ...proxy,
            status: match.status || "UNTESTED",
            latencyMs: match.latency_ms ?? null,
          };
        });
      }
    }
  } finally {
    el.loadingBox.classList.add("hidden");
  }

  state.proxies = sortProxies(proxies);
  state.checkedAt = checkedAt;
  renderDiscovery(errorHint);
}

function renderDiscovery(errorHint = null) {
  const total = state.proxies.length;
  const mtCount = state.proxies.filter((p) => p.type === "MTPROTO").length;
  const s5Count = state.proxies.filter((p) => p.type === "SOCKS5").length;
  const hpCount = state.proxies.filter((p) => p.type === "HTTP").length;
  const validProxies = state.proxies.filter((p) => p.status === "VALID");

  el.totalCount.textContent = String(total);
  el.typeBreakdown.textContent =
    total === 0
      ? "MTProto · SOCKS5 · HTTP"
      : `MT:${mtCount}  S5:${s5Count}  HP:${hpCount}`;
  el.validCount.textContent = String(validProxies.length);

  const latencies = validProxies
    .map((p) => p.latencyMs)
    .filter((v) => typeof v === "number");
  if (latencies.length > 0) {
    const avg = Math.round(latencies.reduce((a, b) => a + b, 0) / latencies.length);
    el.avgLatencyLabel.textContent = `${avg}ms avg`;
    el.avgLatencyLabel.classList.add("valid-text");
  } else {
    el.avgLatencyLabel.textContent = "-- ms avg";
    el.avgLatencyLabel.classList.remove("valid-text");
  }

  if (state.checkedAt) {
    const age = formatAge(state.checkedAt);
    el.probeMeta.textContent = `Remote check ${age ? `· ${age} ` : ""}via GitHub Actions (SoliSpirit verified.txt)`;
  } else if (state.activeSource.url === DEFAULT_SOURCE_URL) {
    el.probeMeta.textContent = "Live SoliSpirit verified.txt feed";
  } else {
    el.probeMeta.textContent = "Parsed locally in your browser (tap Telegram to connect)";
  }

  const query = state.search.trim().toLowerCase();
  const filtered = state.proxies.filter((proxy) => {
    if (state.filter === "VALID" && proxy.status !== "VALID") return false;
    if (state.filter === "MTPROTO" && proxy.type !== "MTPROTO") return false;
    if (state.filter === "SOCKS5" && proxy.type !== "SOCKS5") return false;
    if (query) {
      const hay = `${proxy.server}:${proxy.port} ${proxy.type}`.toLowerCase();
      if (!hay.includes(query)) return false;
    }
    return true;
  });

  el.proxyList.innerHTML = "";
  if (filtered.length === 0) {
    el.emptyBox.classList.remove("hidden");
    if (errorHint) {
      el.emptyTitle.textContent = "Unable to load source";
      el.emptyHint.textContent = errorHint;
    } else if (total > 0) {
      el.emptyTitle.textContent = "No matching proxies";
      el.emptyHint.textContent = "Try clearing the filter or search query.";
    } else {
      el.emptyTitle.textContent = "No proxies found";
      el.emptyHint.textContent =
        "Try refreshing the active source, pasting a proxy list, or switching sources.";
    }
    return;
  }

  el.emptyBox.classList.add("hidden");
  const frag = document.createDocumentFragment();
  for (const proxy of filtered) {
    frag.appendChild(createProxyRow(proxy));
  }
  el.proxyList.appendChild(frag);
}

function statusGlyph(status) {
  if (status === "VALID") return "✓";
  if (status === "TIMEOUT") return "◷";
  if (status === "INVALID") return "✕";
  return "◎";
}

function createProxyRow(proxy) {
  const li = document.createElement("li");
  li.className = `proxy-row status-${proxy.status}`;

  const badge = document.createElement("span");
  badge.className = `status-badge ${proxy.status}`;
  badge.textContent = statusGlyph(proxy.status);
  badge.title = proxy.status;

  const info = document.createElement("div");
  info.className = "proxy-info";

  const endpoint = document.createElement("div");
  endpoint.className = "proxy-endpoint";
  endpoint.textContent = formatDisplayLine(proxy);

  const metaRow = document.createElement("div");
  metaRow.className = "proxy-meta-row";

  const metaText = document.createElement("span");
  metaText.className = "proxy-meta-text";
  if (proxy.type === "MTPROTO") {
    const preview = shortSecretPreview(proxy.secret);
    metaText.textContent = preview ? `MTPROTO | Secret: ${preview}` : "MTPROTO | Secret: None";
  } else {
    const hasAuth = Boolean(proxy.username || proxy.password);
    metaText.textContent = `${proxy.type} | Auth: ${hasAuth ? "Yes" : "No"}`;
  }
  metaRow.appendChild(metaText);

  if (proxy.status === "VALID" && typeof proxy.latencyMs === "number") {
    const lat = document.createElement("span");
    lat.className = "latency-chip";
    lat.textContent = `${proxy.latencyMs}ms`;
    metaRow.appendChild(lat);
  }

  info.append(endpoint, metaRow);

  const actions = document.createElement("div");
  actions.className = "row-actions";

  const shareUri = formatShareableUri(proxy);
  const copyBtn = document.createElement("button");
  copyBtn.type = "button";
  copyBtn.className = "row-action-btn";
  copyBtn.setAttribute("aria-label", "Copy proxy URL");
  copyBtn.title = "Copy proxy URL";
  copyBtn.innerHTML =
    '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z"/></svg>';
  copyBtn.addEventListener("click", () => copyText(shareUri));
  actions.appendChild(copyBtn);

  if (proxy.type === "MTPROTO" || proxy.type === "SOCKS5") {
    const tgLink = document.createElement("a");
    tgLink.className = "row-action-btn telegram";
    tgLink.href = shareUri;
    tgLink.setAttribute("aria-label", "Open in Telegram");
    tgLink.title = "Open in Telegram";
    tgLink.innerHTML =
      '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2.01 21L23 12 2.01 3 2 10l15 2-15 2z"/></svg>';
    actions.appendChild(tgLink);
  }

  li.append(badge, info, actions);
  return li;
}

async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text);
    showToast("Copied to clipboard");
    return;
  } catch {
    const ta = document.createElement("textarea");
    ta.value = text;
    ta.style.position = "fixed";
    ta.style.opacity = "0";
    document.body.appendChild(ta);
    ta.select();
    document.execCommand("copy");
    document.body.removeChild(ta);
    showToast("Copied to clipboard");
  }
}

function renderSourcesList() {
  el.sourcesList.innerHTML = "";
  for (const source of state.sources) {
    const isActive = state.activeSource.url === source.url;
    const li = document.createElement("li");
    li.className = `source-card${isActive ? " active" : ""}`;

    const top = document.createElement("div");
    top.className = "source-card-top";

    const name = document.createElement("span");
    name.className = "source-card-name";
    name.textContent = source.name;
    top.appendChild(name);

    if (!source.isDefault) {
      const del = document.createElement("button");
      del.type = "button";
      del.className = "danger-link";
      del.textContent = "Delete";
      del.addEventListener("click", () => {
        state.sources = state.sources.filter((s) => s.url !== source.url);
        saveSources();
        if (isActive) {
          setActiveSource(state.sources[0]);
          loadActiveSource();
        }
        renderSourcesList();
      });
      top.appendChild(del);
    }

    const urlBox = document.createElement("div");
    urlBox.className = "source-url-box";
    urlBox.textContent = source.url;

    const actions = document.createElement("div");
    actions.className = "source-card-actions";
    const useBtn = document.createElement("button");
    useBtn.type = "button";
    useBtn.className = isActive ? "primary-pill-btn" : "tonal-btn";
    useBtn.textContent = isActive ? "Active" : "Use";
    useBtn.addEventListener("click", () => {
      setActiveSource(source);
      closeModal(el.sourcesModal);
      loadActiveSource();
    });
    actions.appendChild(useBtn);

    li.append(top, urlBox, actions);
    el.sourcesList.appendChild(li);
  }
}

function openModal(modal) {
  modal.classList.remove("hidden");
}

function closeModal(modal) {
  modal.classList.add("hidden");
}

async function handleClipboardAction() {
  if (navigator.clipboard?.readText) {
    try {
      const text = await navigator.clipboard.readText();
      if (text && text.trim()) {
        applyPastedText(text);
        return;
      }
      showToast("Clipboard is empty");
      return;
    } catch {
      // iOS Safari may deny programmatic clipboard read; open manual paste sheet.
    }
  }
  el.pasteTextarea.value = "";
  openModal(el.pasteModal);
  el.pasteTextarea.focus();
}

function applyPastedText(rawText) {
  const clipSource = {
    id: "clipboard",
    name: CLIPBOARD_SOURCE_NAME,
    url: CLIPBOARD_SOURCE_URL,
    rawText,
    isDefault: false,
  };
  setActiveSource(clipSource);
  closeModal(el.pasteModal);
  closeModal(el.sourcesModal);
  loadActiveSource();
}

function wireEvents() {
  el.refreshBtn.addEventListener("click", () => loadActiveSource());
  el.retryBtn.addEventListener("click", () => loadActiveSource());
  el.clipboardBtn.addEventListener("click", handleClipboardAction);

  const openSources = () => {
    renderSourcesList();
    openModal(el.sourcesModal);
  };
  el.sourcesBtn.addEventListener("click", openSources);
  el.activeSourceChip.addEventListener("click", openSources);
  el.closeSourcesBtn.addEventListener("click", () => closeModal(el.sourcesModal));
  el.sourcesModal.addEventListener("click", (e) => {
    if (e.target === el.sourcesModal) closeModal(el.sourcesModal);
  });

  el.modalPasteBtn.addEventListener("click", () => {
    closeModal(el.sourcesModal);
    el.pasteTextarea.value = "";
    openModal(el.pasteModal);
    el.pasteTextarea.focus();
  });
  el.closePasteBtn.addEventListener("click", () => closeModal(el.pasteModal));
  el.cancelPasteBtn.addEventListener("click", () => closeModal(el.pasteModal));
  el.pasteModal.addEventListener("click", (e) => {
    if (e.target === el.pasteModal) closeModal(el.pasteModal);
  });
  el.applyPasteBtn.addEventListener("click", () => {
    const txt = el.pasteTextarea.value;
    if (!txt.trim()) {
      showToast("Paste at least one proxy line");
      return;
    }
    applyPastedText(txt);
  });

  el.txtFileInput.addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const text = await file.text();
    const localUrl = `local://${file.name}`;
    const existing = state.sources.find((s) => s.url === localUrl);
    const localSource = existing || {
      id: `local-${Date.now()}`,
      name: file.name,
      url: localUrl,
      rawText: text,
      isDefault: false,
    };
    localSource.rawText = text;
    if (!existing) {
      state.sources.push(localSource);
    }
    saveSources();
    setActiveSource(localSource);
    closeModal(el.sourcesModal);
    loadActiveSource();
    showToast(`Imported ${file.name}`);
    el.txtFileInput.value = "";
  });

  el.addSourceForm.addEventListener("submit", (e) => {
    e.preventDefault();
    const name = el.sourceNameInput.value.trim();
    const normalizedUrl = normalizeSourceUrl(el.sourceUrlInput.value);
    if (!name || !/^https?:\/\//i.test(normalizedUrl)) {
      showToast("Enter a valid name and http(s):// URL");
      return;
    }
    const existing = state.sources.find((s) => s.url === normalizedUrl);
    const src =
      existing || {
        id: `src-${Date.now()}`,
        name,
        url: normalizedUrl,
        isDefault: false,
      };
    if (!existing) {
      state.sources.push(src);
      saveSources();
    }
    setActiveSource(src);
    el.sourceNameInput.value = "";
    el.sourceUrlInput.value = "";
    closeModal(el.sourcesModal);
    loadActiveSource();
    showToast("Proxy source saved");
  });

  el.filterPills.forEach((pill) => {
    pill.addEventListener("click", () => {
      el.filterPills.forEach((p) => p.classList.remove("active"));
      pill.classList.add("active");
      state.filter = pill.dataset.filter || "ALL";
      renderDiscovery();
    });
  });

  el.searchInput.addEventListener("input", () => {
    state.search = el.searchInput.value;
    renderDiscovery();
  });

  el.dismissInstallBanner.addEventListener("click", () => {
    localStorage.setItem(STORAGE_BANNER_DISMISSED_KEY, "1");
    el.iosInstallBanner.classList.add("hidden");
  });
}

if ("serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("./sw.js").catch(() => {});
  });
}

wireEvents();
maybeShowIosBanner();
loadActiveSource();

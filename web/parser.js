export const DEFAULT_SOURCE_NAME = "SoliSpirit Verified";
export const DEFAULT_SOURCE_URL =
  "https://raw.githubusercontent.com/SoliSpirit/mtproto/master/verified.txt";
export const CLIPBOARD_SOURCE_URL = "clipboard://paste";
export const CLIPBOARD_SOURCE_NAME = "Clipboard";

/**
 * Decode RFC 3986 %XX UTF-8 escapes while preserving literal '+' characters
 * commonly found in unencoded Base64 MTProto secrets.
 */
export function percentDecode(input) {
  if (!input || !input.includes("%")) return input || "";
  const bytes = [];
  for (let i = 0; i < input.length; i++) {
    const ch = input[i];
    if (ch === "%" && i + 2 < input.length) {
      const hex = input.slice(i + 1, i + 3);
      if (/^[0-9a-fA-F]{2}$/.test(hex)) {
        bytes.push(parseInt(hex, 16));
        i += 2;
        continue;
      }
    }
    const encoded = new TextEncoder().encode(ch);
    for (const b of encoded) bytes.push(b);
  }
  return new TextDecoder("utf-8", { fatal: false }).decode(new Uint8Array(bytes));
}

export function normalizeSourceUrl(rawUrl) {
  const trimmed = (rawUrl || "").trim();
  const match = trimmed.match(
    /^https?:\/\/github\.com\/([^/]+)\/([^/]+)\/blob\/(.+)$/i
  );
  if (match) {
    const [, owner, repo, rest] = match;
    return `https://raw.githubusercontent.com/${owner}/${repo}/${rest}`;
  }
  return trimmed;
}

export function isValidHost(host) {
  if (!host || !host.trim() || host.length > 253) return false;
  if (/[\s/?#]/.test(host)) return false;
  return (
    host.includes(".") ||
    host.includes(":") ||
    host.toLowerCase() === "localhost"
  );
}

export function splitHostPort(hostPort) {
  const trimmed = (hostPort || "").trim();
  if (!trimmed) return null;

  if (trimmed.startsWith("[")) {
    const closeIdx = trimmed.indexOf("]");
    if (closeIdx <= 1) return null;
    const host = trimmed.slice(1, closeIdx);
    const remainder = trimmed.slice(closeIdx + 1);
    if (!remainder.startsWith(":")) return null;
    const portStr = remainder.slice(1).trim();
    if (!/^\d+$/.test(portStr)) return null;
    return [host, Number(portStr)];
  }

  const colonIdx = trimmed.lastIndexOf(":");
  if (colonIdx <= 0 || colonIdx === trimmed.length - 1) return null;
  if (trimmed.indexOf(":") !== colonIdx) return null;

  const host = trimmed.slice(0, colonIdx).trim();
  const portStr = trimmed.slice(colonIdx + 1).trim();
  if (!/^\d+$/.test(portStr)) return null;
  return [host, Number(portStr)];
}

function parseQueryParams(query) {
  const params = new Map();
  for (const pair of query.split("&")) {
    if (!pair.trim()) continue;
    const eqIdx = pair.indexOf("=");
    if (eqIdx > 0) {
      const key = percentDecode(pair.slice(0, eqIdx)).toLowerCase();
      const val = percentDecode(pair.slice(eqIdx + 1));
      params.set(key, val);
    }
  }
  return params;
}

function makeProxy({
  server,
  port,
  type,
  secret = null,
  username = null,
  password = null,
  sourceUrl = null,
}) {
  const uniqueKey = `${type}|${server.toLowerCase()}:${port}|${secret || ""}|${
    username || ""
  }`;
  return {
    uniqueKey,
    server,
    port,
    type,
    secret,
    username,
    password,
    sourceUrl,
    status: "UNTESTED",
    latencyMs: null,
  };
}

function parseTelegramQueryProxy(url, type, sourceUrl) {
  const qIdx = url.indexOf("?");
  if (qIdx < 0 || qIdx === url.length - 1) return null;
  const queryPart = url.slice(qIdx + 1).split("#")[0];
  const params = parseQueryParams(queryPart);

  const server = (params.get("server") || "").trim();
  const portStr = (params.get("port") || "").trim();
  if (!/^\d+$/.test(portStr)) return null;
  const port = Number(portStr);
  if (!isValidHost(server) || port < 1 || port > 65535) return null;

  if (type === "MTPROTO") {
    const secret = (params.get("secret") || "").trim() || null;
    return makeProxy({ server, port, type, secret, sourceUrl });
  }
  if (type === "SOCKS5") {
    const username = params.get("user") || null;
    const password = params.get("pass") || null;
    return makeProxy({ server, port, type, username, password, sourceUrl });
  }
  return null;
}

function parseAuthorityProxy(raw, type, sourceUrl) {
  const authority = raw.split(/[/?#]/)[0].trim();
  if (!authority) return null;

  const atIdx = authority.lastIndexOf("@");
  const userInfo = atIdx >= 0 ? authority.slice(0, atIdx) : null;
  const hostPort = atIdx >= 0 ? authority.slice(atIdx + 1) : authority;

  const parsed = splitHostPort(hostPort);
  if (!parsed) return null;
  const [host, port] = parsed;
  if (!isValidHost(host) || port < 1 || port > 65535) return null;

  let username = null;
  let password = null;
  if (userInfo) {
    const colonIdx = userInfo.indexOf(":");
    if (colonIdx >= 0) {
      username = percentDecode(userInfo.slice(0, colonIdx)) || null;
      password = percentDecode(userInfo.slice(colonIdx + 1)) || null;
    } else {
      username = percentDecode(userInfo) || null;
    }
  }

  return makeProxy({
    server: host,
    port,
    type,
    username,
    password,
    sourceUrl,
  });
}

export function parseLine(rawLine, sourceUrl = null) {
  const trimmed = (rawLine || "").trim();
  if (!trimmed || trimmed.startsWith("#") || trimmed.startsWith("//")) {
    return null;
  }

  const candidate = trimmed.replace(/^[<>"',;]+|[<>"',;]+$/g, "");
  if (!candidate) return null;
  const lower = candidate.toLowerCase();

  if (
    lower.startsWith("tg://proxy") ||
    lower.startsWith("https://t.me/proxy") ||
    lower.startsWith("http://t.me/proxy") ||
    lower.startsWith("https://telegram.me/proxy") ||
    lower.startsWith("http://telegram.me/proxy")
  ) {
    return parseTelegramQueryProxy(candidate, "MTPROTO", sourceUrl);
  }

  if (
    lower.startsWith("tg://socks") ||
    lower.startsWith("https://t.me/socks") ||
    lower.startsWith("http://t.me/socks") ||
    lower.startsWith("https://telegram.me/socks") ||
    lower.startsWith("http://telegram.me/socks")
  ) {
    return parseTelegramQueryProxy(candidate, "SOCKS5", sourceUrl);
  }

  if (lower.startsWith("socks5://") || lower.startsWith("socks5h://")) {
    return parseAuthorityProxy(
      candidate.slice(candidate.indexOf("://") + 3),
      "SOCKS5",
      sourceUrl
    );
  }

  if (lower.startsWith("http://") || lower.startsWith("https://")) {
    return parseAuthorityProxy(
      candidate.slice(candidate.indexOf("://") + 3),
      "HTTP",
      sourceUrl
    );
  }

  if (candidate.includes("://") || /\s/.test(candidate)) return null;
  const parsed = splitHostPort(candidate);
  if (!parsed) return null;
  const [host, port] = parsed;
  if (!isValidHost(host) || port < 1 || port > 65535) return null;

  return makeProxy({ server: host, port, type: "SOCKS5", sourceUrl });
}

export function parseLines(rawText, sourceUrl = null) {
  if (!rawText || !rawText.trim()) return [];
  const seen = new Map();
  for (const line of rawText.split(/\r?\n/)) {
    const proxy = parseLine(line, sourceUrl);
    if (proxy && !seen.has(proxy.uniqueKey)) {
      seen.set(proxy.uniqueKey, proxy);
    }
  }
  return Array.from(seen.values());
}

function formatHost(host) {
  return host.includes(":") && !host.startsWith("[") ? `[${host}]` : host;
}

export function formatDisplayLine(proxy) {
  if (proxy.type === "MTPROTO") {
    return `tg://proxy?server=${proxy.server}&port=${proxy.port}`;
  }
  if (proxy.type === "SOCKS5") {
    return `tg://socks?server=${proxy.server}&port=${proxy.port}`;
  }
  return `http://${formatHost(proxy.server)}:${proxy.port}`;
}

export function shortSecretPreview(secret) {
  if (!secret || !secret.trim()) return null;
  return secret.length > 8 ? `${secret.slice(0, 8)}...` : secret;
}

export function formatShareableUri(proxy) {
  if (proxy.type === "MTPROTO") {
    let uri = `tg://proxy?server=${encodeURIComponent(proxy.server)}&port=${
      proxy.port
    }`;
    if (proxy.secret) {
      uri += `&secret=${encodeURIComponent(proxy.secret)}`;
    }
    return uri;
  }

  if (proxy.type === "SOCKS5") {
    let uri = `tg://socks?server=${encodeURIComponent(proxy.server)}&port=${
      proxy.port
    }`;
    if (proxy.username) {
      uri += `&user=${encodeURIComponent(proxy.username)}`;
    }
    if (proxy.password) {
      uri += `&pass=${encodeURIComponent(proxy.password)}`;
    }
    return uri;
  }

  let auth = "";
  if (proxy.username) {
    auth = encodeURIComponent(proxy.username);
    if (proxy.password) {
      auth += `:${encodeURIComponent(proxy.password)}`;
    }
    auth += "@";
  }
  return `http://${auth}${formatHost(proxy.server)}:${proxy.port}`;
}

const STATUS_PRIORITY = {
  VALID: 0,
  UNTESTED: 1,
  TIMEOUT: 2,
  INVALID: 3,
};

export function sortProxies(proxies) {
  return [...proxies].sort((a, b) => {
    const pa = STATUS_PRIORITY[a.status] ?? 9;
    const pb = STATUS_PRIORITY[b.status] ?? 9;
    if (pa !== pb) return pa - pb;
    if (a.status === "VALID") {
      const la = a.latencyMs ?? Number.MAX_SAFE_INTEGER;
      const lb = b.latencyMs ?? Number.MAX_SAFE_INTEGER;
      return la - lb;
    }
    return 0;
  });
}

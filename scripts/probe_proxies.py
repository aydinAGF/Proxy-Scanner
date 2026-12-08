#!/usr/bin/env python3
"""Fetch and probe MTProto, SOCKS5, and HTTP proxies for the Proxy Scanner PWA."""

from __future__ import annotations

import argparse
import asyncio
import json
import os
import time
import urllib.request
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Iterable

DEFAULT_SOURCE_NAME = "SoliSpirit Verified"
DEFAULT_SOURCE_URL = "https://raw.githubusercontent.com/SoliSpirit/mtproto/master/verified.txt"
CONNECT_TIMEOUT_SEC = 3.0
MTPROTO_READ_TIMEOUT_SEC = 0.5
MAX_CONCURRENT_CHECKS = 24
SOCKS5_GREETING = b"\x05\x01\x00"
FORBIDDEN_PREFIXES = (b"POST", b"GET ", b"HEAD", b"HTTP")


@dataclass(frozen=True)
class ProxyEntry:
    server: str
    port: int
    proxy_type: str
    secret: str | None = None
    username: str | None = None
    password: str | None = None

    @property
    def unique_key(self) -> str:
        return (
            f"{self.proxy_type}|{self.server.lower()}:{self.port}"
            f"|{self.secret or ''}|{self.username or ''}"
        )


def percent_decode(value: str) -> str:
    """Decode RFC 3986 %XX sequences as UTF-8 while preserving literal '+'."""
    if "%" not in value:
        return value
    out = bytearray()
    i = 0
    length = len(value)
    while i < length:
        ch = value[i]
        if ch == "%" and i + 2 < length:
            hex_part = value[i + 1 : i + 3]
            try:
                out.append(int(hex_part, 16))
                i += 3
                continue
            except ValueError:
                pass
        out.extend(ch.encode("utf-8"))
        i += 1
    return out.decode("utf-8", errors="replace")


def is_valid_host(host: str) -> bool:
    if not host or not host.strip() or len(host) > 253:
        return False
    if any(ch.isspace() or ch in "/?#" for ch in host):
        return False
    return "." in host or ":" in host or host.lower() == "localhost"


def split_host_port(host_port: str) -> tuple[str, int] | None:
    trimmed = host_port.strip()
    if not trimmed:
        return None
    if trimmed.startswith("["):
        close_idx = trimmed.find("]")
        if close_idx <= 1:
            return None
        host = trimmed[1:close_idx]
        rest = trimmed[close_idx + 1 :]
        if not rest.startswith(":"):
            return None
        try:
            port = int(rest[1:])
        except ValueError:
            return None
        return host, port

    colon_idx = trimmed.rfind(":")
    if colon_idx <= 0 or colon_idx == len(trimmed) - 1:
        return None
    if trimmed.find(":") != colon_idx:
        return None
    host = trimmed[:colon_idx].strip()
    try:
        port = int(trimmed[colon_idx + 1 :].strip())
    except ValueError:
        return None
    return host, port


def parse_query_params(query: str) -> dict[str, str]:
    params: dict[str, str] = {}
    for pair in query.split("&"):
        if not pair.strip() or "=" not in pair:
            continue
        key, val = pair.split("=", 1)
        if key:
            params[percent_decode(key).lower()] = percent_decode(val)
    return params


def parse_line(raw_line: str) -> ProxyEntry | None:
    trimmed = raw_line.strip()
    if not trimmed or trimmed.startswith("#") or trimmed.startswith("//"):
        return None
    candidate = trimmed.strip("<>\"',;")
    if not candidate:
        return None
    lower = candidate.lower()

    if lower.startswith(
        (
            "tg://proxy",
            "https://t.me/proxy",
            "http://t.me/proxy",
            "https://telegram.me/proxy",
            "http://telegram.me/proxy",
        )
    ):
        return _parse_telegram_query(candidate, "MTPROTO")

    if lower.startswith(
        (
            "tg://socks",
            "https://t.me/socks",
            "http://t.me/socks",
            "https://telegram.me/socks",
            "http://telegram.me/socks",
        )
    ):
        return _parse_telegram_query(candidate, "SOCKS5")

    if lower.startswith(("socks5://", "socks5h://")):
        return _parse_authority_proxy(candidate.split("://", 1)[1], "SOCKS5")

    if lower.startswith(("http://", "https://")):
        return _parse_authority_proxy(candidate.split("://", 1)[1], "HTTP")

    if "://" in candidate or any(ch.isspace() for ch in candidate):
        return None
    parsed = split_host_port(candidate)
    if not parsed:
        return None
    host, port = parsed
    if not is_valid_host(host) or not (1 <= port <= 65535):
        return None
    return ProxyEntry(server=host, port=port, proxy_type="SOCKS5")


def _parse_telegram_query(url: str, proxy_type: str) -> ProxyEntry | None:
    q_idx = url.find("?")
    if q_idx < 0 or q_idx == len(url) - 1:
        return None
    query_part = url[q_idx + 1 :].split("#", 1)[0]
    params = parse_query_params(query_part)
    server = params.get("server", "").strip()
    try:
        port = int(params.get("port", "").strip())
    except ValueError:
        return None
    if not is_valid_host(server) or not (1 <= port <= 65535):
        return None
    if proxy_type == "MTPROTO":
        secret = params.get("secret", "").strip() or None
        return ProxyEntry(server=server, port=port, proxy_type="MTPROTO", secret=secret)
    user = params.get("user") or None
    password = params.get("pass") or None
    return ProxyEntry(
        server=server, port=port, proxy_type="SOCKS5", username=user, password=password
    )


def _parse_authority_proxy(raw: str, proxy_type: str) -> ProxyEntry | None:
    authority = raw.split("/", 1)[0].split("?", 1)[0].split("#", 1)[0].strip()
    if not authority:
        return None
    if "@" in authority:
        user_info, host_port = authority.rsplit("@", 1)
    else:
        user_info, host_port = None, authority
    parsed = split_host_port(host_port)
    if not parsed:
        return None
    host, port = parsed
    if not is_valid_host(host) or not (1 <= port <= 65535):
        return None
    username = None
    password = None
    if user_info:
        if ":" in user_info:
            u_part, p_part = user_info.split(":", 1)
            username = percent_decode(u_part) or None
            password = percent_decode(p_part) or None
        else:
            username = percent_decode(user_info) or None
    return ProxyEntry(
        server=host,
        port=port,
        proxy_type=proxy_type,
        username=username,
        password=password,
    )


def parse_lines(raw_text: str) -> list[ProxyEntry]:
    seen: dict[str, ProxyEntry] = {}
    for line in raw_text.splitlines():
        entry = parse_line(line)
        if entry is not None and entry.unique_key not in seen:
            seen[entry.unique_key] = entry
    return list(seen.values())


def is_valid_obfuscated2_header(payload: bytes) -> bool:
    if len(payload) != 64:
        return False
    if payload[0] == 0xEF:
        return False
    if payload[:4] in FORBIDDEN_PREFIXES:
        return False
    if payload[4:8] == b"\x00\x00\x00\x00":
        return False
    return True


def generate_obfuscated2_payload() -> bytes:
    while True:
        payload = os.urandom(64)
        if is_valid_obfuscated2_header(payload):
            return payload


async def _close_writer(writer: asyncio.StreamWriter | None) -> None:
    if writer is None:
        return
    try:
        writer.close()
        await asyncio.wait_for(writer.wait_closed(), timeout=0.5)
    except Exception:
        pass


def _elapsed_ms(start_ns: int) -> int:
    return max(1, (time.monotonic_ns() - start_ns) // 1_000_000)


async def check_proxy(
    proxy: ProxyEntry,
    connect_timeout: float = CONNECT_TIMEOUT_SEC,
    mtproto_read_timeout: float = MTPROTO_READ_TIMEOUT_SEC,
) -> tuple[str, int | None]:
    writer: asyncio.StreamWriter | None = None
    start_ns = time.monotonic_ns()
    try:
        reader, writer = await asyncio.wait_for(
            asyncio.open_connection(proxy.server, proxy.port),
            timeout=connect_timeout,
        )
        if proxy.proxy_type == "MTPROTO":
            writer.write(generate_obfuscated2_payload())
            await asyncio.wait_for(writer.drain(), timeout=connect_timeout)
            latency_ms = _elapsed_ms(start_ns)
            try:
                chunk = await asyncio.wait_for(reader.read(1), timeout=mtproto_read_timeout)
                if chunk == b"":
                    return "INVALID", None
                return "VALID", latency_ms
            except asyncio.TimeoutError:
                return "VALID", latency_ms

        if proxy.proxy_type == "SOCKS5":
            writer.write(SOCKS5_GREETING)
            await asyncio.wait_for(writer.drain(), timeout=connect_timeout)
            response = await asyncio.wait_for(reader.readexactly(2), timeout=connect_timeout)
            if len(response) == 2 and response[0] == 0x05:
                return "VALID", _elapsed_ms(start_ns)
            return "INVALID", None

        return "VALID", _elapsed_ms(start_ns)
    except asyncio.TimeoutError:
        return "TIMEOUT", None
    except (asyncio.IncompleteReadError, OSError, ValueError):
        return "INVALID", None
    finally:
        await _close_writer(writer)


async def probe_all(
    proxies: Iterable[ProxyEntry],
    concurrency: int = MAX_CONCURRENT_CHECKS,
    connect_timeout: float = CONNECT_TIMEOUT_SEC,
) -> list[dict[str, object]]:
    semaphore = asyncio.Semaphore(concurrency)

    async def run_one(proxy: ProxyEntry) -> dict[str, object]:
        async with semaphore:
            status, latency_ms = await check_proxy(proxy, connect_timeout=connect_timeout)
            item: dict[str, object] = {
                "unique_key": proxy.unique_key,
                "server": proxy.server,
                "port": proxy.port,
                "type": proxy.proxy_type,
                "status": status,
                "latency_ms": latency_ms,
            }
            if proxy.secret:
                item["secret"] = proxy.secret
            return item

    return await asyncio.gather(*(run_one(p) for p in proxies))


def fetch_feed(url: str, timeout: float = 20.0) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": "ProxyScannerPWA/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read().decode("utf-8", errors="replace")


def main() -> int:
    parser = argparse.ArgumentParser(description="Probe default proxy list for PWA")
    parser.add_argument("--url", default=DEFAULT_SOURCE_URL, help="Proxy list URL")
    parser.add_argument(
        "--output",
        default="web/data/checked-default.json",
        help="Output JSON file path",
    )
    parser.add_argument("--concurrency", type=int, default=MAX_CONCURRENT_CHECKS)
    args = parser.parse_args()

    raw_text = fetch_feed(args.url)
    proxies = parse_lines(raw_text)
    results = asyncio.run(probe_all(proxies, concurrency=args.concurrency))

    valid_count = sum(1 for item in results if item["status"] == "VALID")
    payload = {
        "source_name": DEFAULT_SOURCE_NAME,
        "source_url": args.url,
        "checked_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "total_count": len(results),
        "valid_count": valid_count,
        "proxies": results,
    }

    output_path = Path(args.output)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")
    print(f"Probed {len(results)} proxies ({valid_count} valid) -> {output_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

import assert from "node:assert/strict";
import test from "node:test";
import {
  formatShareableUri,
  normalizeSourceUrl,
  parseLines,
  sortProxies,
} from "./parser.js";

test("parseLines supports all proxy formats and percent decoding", () => {
  const raw = [
    "# Comment line",
    "// Another comment",
    "tg://proxy?server=mt1.example.com&port=443&secret=ee1234567890abcdef%3D%3D",
    "https://t.me/proxy?server=198.51.100.10&port=8443&secret=dddeadbeef+001122",
    "tg://socks?server=socks1.example.com&port=1080&user=alice%40mail&pass=p%40ss%21",
    "https://t.me/socks?server=198.51.100.20&port=1081",
    "socks5://bob:s3cr%25t@198.51.100.30:9050",
    "http://admin:qwerty@198.51.100.40:8080",
    "https://198.51.100.41:8443/path",
    "203.0.113.55:1080",
    "invalid line without port",
    "badhost:99999",
  ].join("\n");

  const proxies = parseLines(raw, "https://example.com/list.txt");
  assert.equal(proxies.length, 8);

  assert.equal(proxies[0].type, "MTPROTO");
  assert.equal(proxies[0].server, "mt1.example.com");
  assert.equal(proxies[0].port, 443);
  assert.equal(proxies[0].secret, "ee1234567890abcdef==");

  assert.equal(proxies[1].type, "MTPROTO");
  assert.equal(proxies[1].secret, "dddeadbeef+001122");

  assert.equal(proxies[2].type, "SOCKS5");
  assert.equal(proxies[2].username, "alice@mail");
  assert.equal(proxies[2].password, "p@ss!");

  assert.equal(proxies[3].type, "SOCKS5");
  assert.equal(proxies[3].username, null);

  assert.equal(proxies[4].type, "SOCKS5");
  assert.equal(proxies[4].username, "bob");
  assert.equal(proxies[4].password, "s3cr%t");
  assert.equal(proxies[4].port, 9050);

  assert.equal(proxies[5].type, "HTTP");
  assert.equal(proxies[5].username, "admin");
  assert.equal(proxies[5].password, "qwerty");

  assert.equal(proxies[6].type, "HTTP");
  assert.equal(proxies[6].port, 8443);

  assert.equal(proxies[7].type, "SOCKS5");
  assert.equal(proxies[7].server, "203.0.113.55");
  assert.equal(proxies[7].port, 1080);
});

test("normalizeSourceUrl converts GitHub blob URLs to raw URLs", () => {
  assert.equal(
    normalizeSourceUrl(
      "https://github.com/SoliSpirit/mtproto/blob/master/verified.txt"
    ),
    "https://raw.githubusercontent.com/SoliSpirit/mtproto/master/verified.txt"
  );
  assert.equal(
    normalizeSourceUrl("https://example.com/proxies.txt"),
    "https://example.com/proxies.txt"
  );
});

test("formatShareableUri and sortProxies match Android behavior", () => {
  const mt = parseLines(
    "https://t.me/proxy?server=1.2.3.4&port=443&secret=ddabc"
  )[0];
  assert.equal(
    formatShareableUri(mt),
    "tg://proxy?server=1.2.3.4&port=443&secret=ddabc"
  );

  const sorted = sortProxies([
    { server: "a.com", status: "INVALID", latencyMs: null },
    { server: "b.com", status: "VALID", latencyMs: 180 },
    { server: "c.com", status: "UNTESTED", latencyMs: null },
    { server: "d.com", status: "VALID", latencyMs: 45 },
  ]);
  assert.deepEqual(
    sorted.map((p) => p.server),
    ["d.com", "b.com", "c.com", "a.com"]
  );
});

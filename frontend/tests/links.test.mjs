import assert from "node:assert/strict";
import test from "node:test";
import {
  ApiError,
  expiryLimit,
  getReportedLink,
  isValidAlias,
  MAX_ALIAS,
  normalizeUrl,
  publicShortUrl,
  reportLink,
  shortCodeFrom,
  shortenUrl,
  updateLink,
} from "../src/services/api.ts";

test("aliases preserve case and support the generator's alphabet and limits", () => {
  for (const alias of ["A", "0", "Mixed_Case-4", "x".repeat(MAX_ALIAS)]) {
    assert.equal(isValidAlias(alias), true, alias);
  }
  for (const alias of [
    "",
    "AdMiN",
    "api",
    "VERIFY",
    "a_",
    "-a",
    "a b",
    "x".repeat(MAX_ALIAS + 1),
  ]) {
    assert.equal(isValidAlias(alias), false, alias);
  }
});

test("lookup extracts the exact code and ignores access queries and fragments", () => {
  const code = "a_C-9z";
  assert.equal(shortCodeFrom(` ${code} `), code);
  assert.equal(shortCodeFrom(`${publicShortUrl(code)}?access=test#fragment`), code);
  assert.equal(shortCodeFrom(`/${code}`), code);
  assert.equal(shortCodeFrom("bad/code/extra"), "");
  assert.equal(shortCodeFrom("x".repeat(33)), "");
});

test("HTTP destinations allow local hosts, IPv6 and encoded paths", () => {
  for (const url of ["https://example.org/a%20b?q=a", "http://intranet", "http://[::1]:8080/a"]) {
    assert.equal(normalizeUrl(` ${url} `), url);
  }
});

test("invalid URIs, self-shortening and excessive encoded lengths are rejected", () => {
  for (const url of [
    "example.org",
    "file:///etc",
    "javascript:alert(1)",
    "https://user:pass@example.org",
    "https://example.org:0",
    "https://example.org:65536",
    "http://a_b.com",
    "http://bad/path with spaces",
    "https://bad/%ZZ",
    "https://example.org/" + "é".repeat(500),
    publicShortUrl("abc"),
  ])
    assert.equal(normalizeUrl(url), null, url);
});

test("creation rejects short passwords; patch enforces UTF-8 byte limit", async () => {
  await assert.rejects(
    shortenUrl({ url: "https://example.org", password: "short" }),
    (e) => e instanceof ApiError && e.code === "INVALID_INPUT",
  );
  assert.throws(() => updateLink(1, { password: "é".repeat(65) }), /128 bytes/);
  assert.throws(() => updateLink(1, { password: "    " }), /non-blank/);
});

test("expiry must be in the future within the configured window", async () => {
  const beyond = new Date(Date.now() + (expiryLimit(true) + 1) * 86400000).toISOString();
  await assert.rejects(shortenUrl({ url: "https://example.org", expiresAt: beyond }), /expiration/);
  assert.throws(() => updateLink(1, { expiresAt: new Date(0).toISOString() }), /expiration/);
});

test("reports reject bad reasons, invalid codes and oversized details", () => {
  assert.throws(() => reportLink("Abc", "invalid", ""), ApiError);
  assert.throws(() => reportLink("../", "abuse", ""), ApiError);
  assert.throws(() => reportLink("Abc", "other", "a".repeat(1001)), ApiError);
});

test("review looks up the reported link ID across admin pages without visiting URLs", async (t) => {
  const pages = [];
  const target = { id: 42, shortCode: "Target", destinationUrl: "https://example.org/" };
  t.mock.method(globalThis, "fetch", async (url, init) => {
    const { pathname, searchParams } = new URL(url);
    assert.equal(pathname, "/api/v1/admin/links");
    assert.equal(init.method, "GET");
    const page = Number(searchParams.get("page"));
    pages.push(page);
    return Response.json({ items: page === 1 ? [target] : [{ id: 7 }], pages: 3 });
  });
  const signal = new AbortController().signal;
  assert.deepEqual(await getReportedLink(42, signal), target);
  assert.deepEqual(pages, [0, 1]);
  await assert.rejects(getReportedLink(99, signal), (e) => e.code === "NOT_FOUND");
});

test("closing a report review stops additional admin page requests", async (t) => {
  const controller = new AbortController();
  const fetch = t.mock.method(globalThis, "fetch", async () => {
    controller.abort();
    return Response.json({ items: [{ id: 7 }], pages: 8 });
  });
  await assert.rejects(getReportedLink(42, controller.signal), { name: "AbortError" });
  assert.equal(fetch.mock.callCount(), 1);
});

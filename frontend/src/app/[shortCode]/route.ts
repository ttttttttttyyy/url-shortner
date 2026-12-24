import { resolveShortLink } from "@/services/api";

const headers = {
  "Cache-Control": "no-store",
  "Referrer-Policy": "no-referrer",
  "X-Robots-Tag": "noindex",
};

// Spring serves HTML rather than a status DTO. Preserve its HTTP status and
// distinguish outcomes sharing a status by the messages in LinkStatusPage.
function unavailable(status: number, body: string, code: string) {
  let title = "Link unavailable";
  let message = "This link cannot be opened right now.";
  if (status === 404) {
    title = "Link not found";
    message = "Check the spelling and capitalization of your short link.";
  } else if (status === 410 && body.includes("has expired")) {
    title = "Link expired";
    message = "Ask the link owner for a new link.";
  } else if (status === 410 && body.includes("no longer available")) {
    title = "Link deleted";
  } else if (status === 403 && body.includes("currently unavailable")) {
    title = "Link disabled";
  } else if (status === 403 && body.includes("This short link is unavailable.")) {
    title = "Link blocked";
  }
  return new Response(
    `<!doctype html><html lang="en"><head>
    <meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
    <title>${title} — Shortly</title><style>
      body{margin:0;min-height:100dvh;display:grid;place-items:center;font:16px/1.6 Inter,system-ui,sans-serif;
        background:radial-gradient(ellipse at top,#372163,#0c0b1e 70%);color:#f8f2ff}
      main{max-width:26rem;margin:1rem;padding:2rem;border:1px solid #ffffff22;border-radius:1.5rem;
        background:#ffffff09;box-shadow:0 18px 60px #0c0b1e66}
      a{color:#c084fc}h1{font-size:1.6rem;letter-spacing:-.03em}p{color:#cbc2de}
      strong{font-size:1.25rem;color:#d8b4fe}
    </style></head><body><main><a href="/"><strong>Shortly</strong></a>
    <h1>${title}</h1><p>${message}</p><a href="/report?code=${code}">Report a suspicious link</a>
    </main></body></html>`,
    {
      status,
      headers: { ...headers, "Content-Type": "text/html; charset=utf-8" },
    },
  );
}

async function resolve(request: Request, context: RouteContext<"/[shortCode]">) {
  const { shortCode } = await context.params;
  if (!/^[a-z0-9_-]{1,32}$/i.test(shortCode)) return unavailable(404, "", "");
  try {
    const response = await resolveShortLink(shortCode, request);
    if (request.method === "GET") {
      if (response.status === 401) {
        return new Response(null, {
          status: 303,
          headers: { ...headers, Location: `/verify?code=${shortCode}` },
        });
      }
      if ([403, 404, 410].includes(response.status)) {
        return unavailable(response.status, await response.text(), shortCode);
      }
    }
    // Pass through ads, their security policy, continuation cookies and 302s.
    const forwarded = new Headers(response.headers);
    for (const key of [
      "connection",
      "transfer-encoding",
      "content-length",
      "content-encoding",
      "keep-alive",
    ]) {
      forwarded.delete(key);
    }
    forwarded.set("Cache-Control", "no-store");
    return new Response(response.body, { status: response.status, headers: forwarded });
  } catch {
    return unavailable(502, "", shortCode);
  }
}

export { resolve as GET, resolve as HEAD };

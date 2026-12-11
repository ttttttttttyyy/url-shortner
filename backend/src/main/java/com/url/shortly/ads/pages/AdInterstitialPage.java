package com.url.shortly.ads.pages;

import com.url.shortly.ads.support.AdProviderPolicyResolver;
import com.url.shortly.ads.support.AdTarget;
import com.url.shortly.ads.support.AdInterstitialPageRenderer;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import com.url.shortly.shared.config.AppProperties;

/**
 * Full-viewport FR-14 interstitial: two ads on each side, one under the
 * centred Continue action. The destination is never rendered; it lives only in
 * a data attribute that the inline script uses to create the Continue link
 * after the wait. No continue cookie is written here — it is set on redirect.
 */
@Component
public class AdInterstitialPage implements AdInterstitialPageRenderer {

    private final AppProperties properties;
    private final AdProviderPolicyResolver policies;

    public AdInterstitialPage(AppProperties properties, AdProviderPolicyResolver policies) {
        this.properties = properties;
        this.policies = policies;
    }

    @Override
    public ResponseEntity<String> render(AdTarget target, String continueToken) {
        AppProperties.Ads.Interstitial config = properties.ads().interstitial();
        String code = escape(target.shortCode());
        String token = escape(continueToken);
        String continueUrl = "/" + code + "?continue=" + token;
        int wait = policies.activePolicy().waitSeconds();

        boolean gpt = "gpt-test".equalsIgnoreCase(config.provider());
        int adCount = gpt ? Math.max(1, Math.min(config.adCount(), 10)) : 0;
        int leftCount = adCount / 2;
        int centerCount = adCount % 2;
        int rightCount = adCount - leftCount - centerCount;
        List<String> leftIds = slotIds(1, leftCount);
        List<String> centerIds = slotIds(1 + leftCount, centerCount);
        List<String> rightIds = slotIds(1 + leftCount + centerCount, rightCount);
        List<String> allIds = new ArrayList<>();
        allIds.addAll(leftIds);
        allIds.addAll(centerIds);
        allIds.addAll(rightIds);

        StringBuilder html = new StringBuilder("""
                <!doctype html><html lang="en"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="robots" content="noindex">
                <title>Advertisement · Shortly</title>
                <style>
                :root { color-scheme: dark; --ink:#0c0b1e; --surface:#17112d; --brand:#9147ff;
                  --brand-soft:#c084fc; --glow:#d946ef; --paper:#fff; --muted:#b8b4c7;
                  --hairline:rgba(255,255,255,.12); }
                * { box-sizing:border-box; }
                html,body { margin:0; min-height:100%; }
                body { min-height:100vh; display:flex; flex-direction:column; overflow-x:hidden;
                  background:var(--ink); color:var(--paper);
                  font-family:Inter,ui-sans-serif,system-ui,-apple-system,"Segoe UI",
                  Roboto,Helvetica,Arial,sans-serif; -webkit-font-smoothing:antialiased; }
                body::before { content:""; position:fixed; inset:0; z-index:-1; pointer-events:none;
                  background:radial-gradient(closest-side at 12% 8%,rgba(145,71,255,.32),transparent 72%),
                    radial-gradient(closest-side at 88% 88%,rgba(217,70,239,.2),transparent 75%); }
                header { position:relative; z-index:1; display:flex; align-items:center;
                  justify-content:space-between; gap:20px; padding:18px 28px;
                  border-bottom:1px solid var(--hairline); background:rgba(12,11,30,.55);
                  backdrop-filter:blur(14px); -webkit-backdrop-filter:blur(14px); }
                .brand { display:flex; align-items:center; gap:10px; font-weight:600;
                  font-size:16px; letter-spacing:-.02em; }
                .mark { width:32px; height:32px; border-radius:999px; display:grid; place-items:center;
                  background:linear-gradient(135deg,#c084fc,#9147ff,#6d28d9);
                  box-shadow:0 8px 24px -8px rgba(145,71,255,.95),inset 0 0 0 1px rgba(255,255,255,.25); }
                .mark svg { width:17px; height:17px; }
                .label { margin:0; font-size:12px; font-weight:700; letter-spacing:.18em;
                  text-transform:uppercase; color:var(--brand-soft); }
                .stage { position:relative; z-index:1; flex:1; width:min(100%,1600px); margin:0 auto;
                  padding:28px; display:grid;
                  grid-template-columns:minmax(280px,1fr) minmax(360px,440px) minmax(280px,1fr);
                  gap:24px; align-items:center; }
                .side { display:flex; flex-direction:column; align-items:center; justify-content:center;
                  gap:18px; }
                .ad-slot { display:grid; place-items:center; width:100%; max-width:320px; height:250px;
                  border-radius:16px; border:1px solid var(--hairline);
                  background:rgba(255,255,255,.035); overflow:hidden; }
                .placeholder { margin:0; color:var(--muted); font-size:14px; }
                .center { display:flex; flex-direction:column; align-items:center;
                  justify-content:center; gap:12px; text-align:center; }
                .center h1 { margin:0; font-size:28px; line-height:1.15; letter-spacing:-.03em; }
                .lede { margin:0; font-size:14px; line-height:1.6; color:var(--muted); }
                .timeout { margin:8px 0 0; min-height:22px; font-size:14px; color:var(--muted); }
                .timeout b { color:var(--paper); font-variant-numeric:tabular-nums; }
                .actions { display:grid; place-items:center; min-height:56px; width:100%; }
                .continue { display:inline-flex; align-items:center; justify-content:center; height:48px;
                  padding:0 30px; border-radius:12px; text-decoration:none; font-size:15px;
                  font-weight:600; color:#fff;
                  background:linear-gradient(90deg,#9147ff,#a855f7,#c084fc);
                  box-shadow:0 10px 30px -10px rgba(145,71,255,.95);
                  transition:transform .3s ease,box-shadow .3s ease; }
                .continue:hover { transform:translateY(-2px);
                  box-shadow:0 14px 38px -8px rgba(217,70,239,.85); }
                .continue:focus-visible { outline:2px solid var(--brand-soft); outline-offset:2px; }
                .note { margin:0; font-size:12px; color:var(--muted); }
                @media (max-width:1000px) {
                  .stage { grid-template-columns:1fr; gap:20px; }
                  .side { flex-direction:row; flex-wrap:wrap; justify-content:center; }
                  .center { padding:20px 0; }
                }
                @media (prefers-reduced-motion:reduce) {
                  .continue { transition:none; }
                  .continue:hover { transform:none; }
                }
                </style></head><body>
                """);

        html.append("""
                <header><div class="brand"><span class="mark" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1"
                  stroke-linecap="round" stroke-linejoin="round">
                <path d="M10 13a5 5 0 0 0 7.07 0l2.83-2.83a5 5 0 0 0-7.07-7.07L11.5 4.5"/>
                <path d="M14 11a5 5 0 0 0-7.07 0L4.1 13.83a5 5 0 0 0 7.07 7.07L12.5 19.5"/>
                </svg></span>Shortly</div><p class="label">Advertisement</p></header>
                <main class="stage" data-continue-url=""")
                .append("\"").append(continueUrl).append("\">");

        html.append("<div class=\"side left\">");
        appendSlots(html, leftIds);
        html.append("</div><div class=\"center\">")
                .append("<h1>Your link is supported by advertising</h1>")
                .append("<p class=\"lede\">Your destination will open after a short wait.</p>")
                .append("<p class=\"timeout\" id=\"shortly-countdown\">")
                .append("Continue available in <b id=\"shortly-seconds\">").append(wait).append("</b>s</p>")
                .append("<div class=\"actions\" id=\"shortly-continue-slot\"></div>")
                .append("<noscript><div class=\"actions\"><a class=\"continue\" href=\"")
                .append(continueUrl).append("\">Continue to your destination</a></div></noscript>");
        appendSlots(html, centerIds);
        html.append("<p class=\"note\">Supported by advertising</p>")
                .append("</div><div class=\"side right\">");
        appendSlots(html, rightIds);
        html.append("</div></main>");

        if (gpt) {
            String scriptUrl = config.gptScriptUrl() == null || config.gptScriptUrl().isBlank()
                    ? "https://securepubads.g.doubleclick.net/tag/js/gpt.js"
                    : config.gptScriptUrl();
            String slot = config.adSlot() == null || config.adSlot().isBlank()
                    ? "/6355419/Travel/Europe/France/Paris"
                    : config.adSlot();
            html.append("<script async src=\"").append(escape(scriptUrl)).append("\"></script>")
                    .append("<script>googletag=window.googletag||{cmd:[]};")
                    .append("googletag.cmd.push(function(){");
            for (String id : allIds) {
                html.append("googletag.defineSlot(").append(javaScriptString(slot))
                        .append(",[300,250],\"").append(id).append("\").addService(googletag.pubads());");
            }
            html.append("googletag.enableServices();");
            for (String id : allIds) {
                html.append("googletag.display(\"").append(id).append("\");");
            }
            html.append("});</script>");
        } else if (config.scriptUrl() != null && !config.scriptUrl().isBlank()
                && !"none".equalsIgnoreCase(config.provider())) {
            html.append("<script src=\"").append(escape(config.scriptUrl())).append("\" async></script>");
        } else {
            html.append("<p class=\"placeholder\" style=\"text-align:center\">Sponsored message</p>");
        }

        html.append("<script>(function(){var left=").append(wait)
                .append(";var root=document.querySelector('[data-continue-url]');")
                .append("var countdown=document.getElementById('shortly-countdown');")
                .append("var seconds=document.getElementById('shortly-seconds');")
                .append("var slot=document.getElementById('shortly-continue-slot');")
                .append("if(!root||!countdown||!slot)return;")
                .append("function tick(){if(left<=0){")
                .append("countdown.textContent='Ready to continue';")
                .append("var link=document.createElement('a');")
                .append("link.className='continue';link.href=root.dataset.continueUrl;")
                .append("link.textContent='Continue to your destination';slot.appendChild(link);return;}")
                .append("seconds.textContent=String(left);left-=1;window.setTimeout(tick,1000);}")
                .append("tick();})();</script></body></html>");

        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_HTML)
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .header("X-Robots-Tag", "noindex")
                .body(html.toString());
    }

    private static List<String> slotIds(int start, int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add("shortly-gpt-ad-" + (start + i));
        }
        return ids;
    }

    private static void appendSlots(StringBuilder html, List<String> ids) {
        for (String id : ids) {
            html.append("<div class=\"ad-slot\" id=\"").append(id).append("\"></div>");
        }
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /** A quoted JavaScript string literal, safe to embed in the inline GPT call. */
    private static String javaScriptString(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '<' -> out.append("\\u003C");
                case '>' -> out.append("\\u003E");
                case '&' -> out.append("\\u0026");
                default -> {
                    if (c < 0x20 || c == '\u2028' || c == '\u2029') {
                        out.append(String.format("\\u%04X", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}

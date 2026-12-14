import Link from "next/link";
import { ArrowUpRight } from "lucide-react";

import { BrandMark } from "@/components/Navbar";

interface FooterColumn {
  title: string;
  links: { label: string; href: string }[];
}

/**
 * Anchor links are written as `/#section` so they resolve from any route —
 * the footer is rendered on `/dashboard` too, where a bare `#section` would
 * have nothing to scroll to.
 */
const COLUMNS: FooterColumn[] = [
  {
    title: "Product",
    links: [
      { label: "Shortener", href: "/#shorten" },
      { label: "Features", href: "/#features" },
      { label: "Analytics", href: "/#analytics" },
      { label: "QR codes", href: "/#features" },
    ],
  },
  {
    title: "Company",
    links: [
      { label: "About", href: "/#about" },
      { label: "Changelog", href: "/#about" },
      { label: "Contact", href: "/#about" },
    ],
  },
  {
    title: "Legal",
    links: [
      { label: "Privacy", href: "/#about" },
      { label: "Terms", href: "/#about" },
      { label: "Acceptable use", href: "/#about" },
    ],
  },
];

/**
 * Resolved once when the module loads, so the copyright line never reads the
 * clock during a prerendered render pass.
 */
const YEAR = new Date().getFullYear();

/** Footer has no interactivity, so it stays a server component. */
export default function Footer() {

  return (
    <footer
      id="about"
      className="relative scroll-mt-24 border-t border-hairline bg-surface/40"
    >
      {/* soft glow bleeding up from the footer */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-x-0 -top-24 h-48 opacity-40 blur-3xl"
        style={{
          background:
            "radial-gradient(ellipse 60% 100% at 50% 100%, rgba(145,71,255,0.4), transparent 70%)",
        }}
      />

      <div className="relative mx-auto w-full max-w-7xl px-5 py-16 sm:px-8">
        <div className="grid gap-12 lg:grid-cols-[minmax(0,1.4fr)_minmax(0,2fr)]">
          {/* Brand */}
          <div className="max-w-sm">
            <div className="flex items-center gap-2.5">
              <BrandMark />
              <span className="text-[19px] font-semibold tracking-tight text-paper">
                Shortly
              </span>
            </div>
            <p className="mt-4 text-sm leading-relaxed text-muted">
              A fast, focused URL shortener with the analytics that matter —
              built on a Spring Boot API and a Next.js interface.
            </p>
            <a
              href="https://github.com/ttttttttttyyy/url-shortner"
              target="_blank"
              rel="noopener noreferrer"
              className="mt-5 inline-flex items-center gap-1.5 text-sm text-brand-soft transition-colors hover:text-paper"
            >
              View the source
              <ArrowUpRight className="size-4" />
            </a>
          </div>

          {/* Link columns */}
          <div className="grid grid-cols-2 gap-8 sm:grid-cols-3">
            {COLUMNS.map((column) => (
              <nav key={column.title} aria-label={column.title}>
                <h3 className="text-[11px] font-semibold uppercase tracking-[0.16em] text-muted/70">
                  {column.title}
                </h3>
                <ul className="mt-4 space-y-2.5">
                  {column.links.map((link) => (
                    <li key={link.label}>
                      <Link
                        href={link.href}
                        className="text-sm text-muted transition-colors hover:text-paper"
                      >
                        {link.label}
                      </Link>
                    </li>
                  ))}
                </ul>
              </nav>
            ))}
          </div>
        </div>

        <div className="mt-14 flex flex-col gap-3 border-t border-hairline pt-7 text-[13px] text-muted/70 sm:flex-row sm:items-center sm:justify-between">
          <p>© {YEAR} Shortly. All rights reserved.</p>
          <p>
            Built with Next.js, TypeScript, Tailwind CSS, Framer Motion and
            shadcn/ui.
          </p>
        </div>
      </div>
    </footer>
  );
}

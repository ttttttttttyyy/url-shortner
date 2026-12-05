"use client";

import * as React from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { Menu, X } from "lucide-react";

import { Button } from "@/components/ui/button";
import { useAuth } from "@/components/AuthProvider";
import type { UserProfile } from "@/services/api";
import { cn } from "@/lib/utils";

interface NavItem {
  label: string;
  href: string;
}

/** Marketing anchors — they point at sections of the home page. */
const NAV_ITEMS: NavItem[] = [
  { label: "Home", href: "#home" },
  { label: "Features", href: "#features" },
  { label: "Analytics", href: "#analytics" },
  { label: "About", href: "#about" },
];

/** The one route that exists outside the home page. */
const DASHBOARD_ITEM: NavItem = { label: "Dashboard", href: "/dashboard" };

/** Brand mark: a link glyph inside a glossy purple disc. */
export function BrandMark({ className }: { className?: string }) {
  return (
    <span
      className={cn(
        "relative grid size-9 place-items-center rounded-full",
        "bg-gradient-to-br from-[#C084FC] via-[#9147FF] to-[#6D28D9]",
        "shadow-[0_8px_24px_-8px_rgba(145,71,255,0.95)] ring-1 ring-white/20",
        className,
      )}
      aria-hidden="true"
    >
      <span className="absolute inset-[3px] rounded-full bg-gradient-to-b from-white/35 to-transparent" />
      <svg
        viewBox="0 0 24 24"
        className="relative size-[18px] text-white"
        fill="none"
        stroke="currentColor"
        strokeWidth="2.1"
        strokeLinecap="round"
        strokeLinejoin="round"
      >
        <path d="M10 13a5 5 0 0 0 7.07 0l2.83-2.83a5 5 0 0 0-7.07-7.07L11.5 4.5" />
        <path d="M14 11a5 5 0 0 0-7.07 0L4.1 13.83a5 5 0 0 0 7.07 7.07L12.5 19.5" />
      </svg>
    </span>
  );
}

/** Monogram for the signed-in chip: name initials, falling back to the email. */
function initialsOf(user: UserProfile): string {
  const source = user.displayName?.trim() || user.email;
  const parts = source.split(/[\s@._-]+/).filter(Boolean);
  const first = parts[0]?.[0] ?? "?";
  const second = parts[1]?.[0];
  return second ? `${first}${second}`.toUpperCase() : first.toUpperCase();
}

export default function Navbar() {
  const [scrolled, setScrolled] = React.useState(false);
  const [open, setOpen] = React.useState(false);
  const reduceMotion = useReducedMotion();
  const { status, user, openAuth, signOut } = useAuth();

  const pathname = usePathname();
  const onHome = pathname === "/";

  /* A `#section` link only resolves on the home page. Anywhere else it has
     to route back to `/` first, or the click silently does nothing. */
  const hrefFor = (href: string) =>
    href.startsWith("#") && !onHome ? `/${href}` : href;

  const items = [...NAV_ITEMS, DASHBOARD_ITEM];

  React.useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 12);
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  React.useEffect(() => {
    document.body.style.overflow = open ? "hidden" : "";
    return () => {
      document.body.style.overflow = "";
    };
  }, [open]);

  return (
    <header
      className={cn(
        "fixed inset-x-0 top-0 z-50 transition-all duration-500",
        scrolled
          ? "border-b border-hairline bg-ink/70 backdrop-blur-xl"
          : "border-b border-transparent bg-transparent",
      )}
    >
      <nav
        aria-label="Main"
        className="mx-auto flex h-20 w-full max-w-7xl items-center justify-between gap-6 px-5 sm:px-8"
      >
        {/* Brand */}
        <Link
          href={onHome ? "#home" : "/"}
          className="group flex items-center gap-2.5"
          aria-label="Shortly — home"
        >
          <BrandMark className="transition-transform duration-500 group-hover:-rotate-12 group-hover:scale-105" />
          <span className="text-[19px] font-semibold tracking-tight text-paper">
            Shortly
          </span>
        </Link>

        {/* Desktop links */}
        <ul className="hidden items-center gap-1 lg:flex">
          {items.map((item) => (
            <li key={item.href}>
              <Link
                href={hrefFor(item.href)}
                className="relative rounded-lg px-4 py-2 text-sm text-muted transition-colors duration-300 hover:text-paper"
              >
                {item.label}
              </Link>
            </li>
          ))}
        </ul>

        {/* Desktop actions */}
        <div className="hidden min-h-9 items-center gap-2 lg:flex">
          {status === "authenticated" && user ? (
            <>
              <span
                title={user.email}
                className="flex max-w-[14rem] items-center gap-2 rounded-full border border-hairline bg-white/[0.04] py-1 pl-1 pr-3.5"
              >
                <span
                  aria-hidden="true"
                  className="grid size-7 shrink-0 place-items-center rounded-full bg-gradient-to-br from-[#C084FC] to-[#6D28D9] text-[11px] font-semibold text-white"
                >
                  {initialsOf(user)}
                </span>
                <span className="truncate text-[13px] font-medium text-paper">
                  {user.displayName || user.email}
                </span>
              </span>
              <Button
                variant="ghost"
                size="sm"
                onClick={() => void signOut()}
              >
                Sign out
              </Button>
            </>
          ) : status === "anonymous" ? (
            <>
              <Button
                variant="ghost"
                size="sm"
                onClick={() => openAuth("signin")}
              >
                Log in
              </Button>
              <Button size="sm" onClick={() => openAuth("signup")}>
                Sign up
              </Button>
            </>
          ) : null}
        </div>

        {/* Mobile toggle */}
        <button
          type="button"
          onClick={() => setOpen((value) => !value)}
          aria-expanded={open}
          aria-controls="mobile-menu"
          aria-label={open ? "Close menu" : "Open menu"}
          className="grid size-10 place-items-center rounded-xl border border-hairline bg-white/[0.04] text-paper transition-colors hover:bg-white/[0.08] lg:hidden"
        >
          {open ? <X className="size-5" /> : <Menu className="size-5" />}
        </button>
      </nav>

      {/* Mobile menu */}
      <AnimatePresence>
        {open && (
          <motion.div
            id="mobile-menu"
            initial={reduceMotion ? false : { opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: "auto" }}
            exit={reduceMotion ? { opacity: 0 } : { opacity: 0, height: 0 }}
            transition={{ duration: 0.32, ease: [0.22, 1, 0.36, 1] }}
            className="overflow-hidden border-t border-hairline bg-ink/95 backdrop-blur-xl lg:hidden"
          >
            <div className="mx-auto w-full max-w-7xl px-5 py-6 sm:px-8">
              <ul className="flex flex-col gap-1">
                {items.map((item, index) => (
                  <motion.li
                    key={item.href}
                    initial={reduceMotion ? false : { opacity: 0, x: -12 }}
                    animate={{ opacity: 1, x: 0 }}
                    transition={{ delay: 0.05 * index + 0.06, duration: 0.3 }}
                  >
                    <Link
                      href={hrefFor(item.href)}
                      onClick={() => setOpen(false)}
                      className="block rounded-xl px-4 py-3 text-[15px] text-muted transition-colors hover:bg-white/[0.06] hover:text-paper"
                    >
                      {item.label}
                    </Link>
                  </motion.li>
                ))}
              </ul>

              <div className="mt-5 flex items-center gap-3 border-t border-hairline pt-5">
                {status === "authenticated" && user ? (
                  <>
                    <span
                      title={user.email}
                      className="min-w-0 flex-1 truncate text-sm text-muted"
                    >
                      {user.displayName || user.email}
                    </span>
                    <Button
                      variant="outline"
                      onClick={() => {
                        setOpen(false);
                        void signOut();
                      }}
                    >
                      Sign out
                    </Button>
                  </>
                ) : status === "anonymous" ? (
                  <>
                    <Button
                      variant="outline"
                      className="flex-1"
                      onClick={() => {
                        setOpen(false);
                        openAuth("signin");
                      }}
                    >
                      Log in
                    </Button>
                    <Button
                      className="flex-1"
                      onClick={() => {
                        setOpen(false);
                        openAuth("signup");
                      }}
                    >
                      Sign up
                    </Button>
                  </>
                ) : null}
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </header>
  );
}

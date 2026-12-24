"use client";

import * as React from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { ChevronDown, LayoutDashboard, LogOut, Menu, X } from "lucide-react";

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
  { label: "Report abuse", href: "/report" },
];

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

/**
 * The signed-in account menu. The chip is a real `<button>` — chevron, hover
 * lift and cursor all read as clickable — and it holds Dashboard and Sign out,
 * so the account actions live with the account instead of in the marketing nav.
 */
export function ProfileMenu({ user, onSignOut, compact = false }: {
  user: UserProfile;
  onSignOut: () => void;
  compact?: boolean;
}) {
  const [open, setOpen] = React.useState(false);
  const reduceMotion = useReducedMotion();
  const pathname = usePathname();
  const wrapRef = React.useRef<HTMLDivElement>(null);

  /* Fold away on any click outside the chip, or on Escape. */
  React.useEffect(() => {
    if (!open) return undefined;

    const onPointerDown = (event: MouseEvent) => {
      if (!wrapRef.current?.contains(event.target as Node)) setOpen(false);
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setOpen(false);
    };

    document.addEventListener("mousedown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("mousedown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  /* Navigating anywhere — Dashboard included — must fold it away. This is the
     documented "adjust state during render" pattern; an effect would warn. */
  const [lastPath, setLastPath] = React.useState(pathname);
  if (lastPath !== pathname) {
    setLastPath(pathname);
    setOpen(false);
  }

  return (
    <div ref={wrapRef} className="relative">
      <button
        type="button"
        aria-label={`Account menu for ${user.displayName || user.email}`}
        onClick={() => setOpen((value) => !value)}
        aria-expanded={open}
        aria-haspopup="true"
        aria-controls="profile-menu"
        className={cn(
          "group flex max-w-[14rem] cursor-pointer items-center gap-2 rounded-full border py-1 pl-1 pr-2.5",
          compact && "max-w-44 max-sm:pr-1",
          "transition-all duration-300 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-soft",
          open
            ? "border-white/25 bg-white/[0.09]"
            : "border-hairline bg-white/[0.04] hover:border-white/20 hover:bg-white/[0.08]",
        )}
      >
        <span
          aria-hidden="true"
          className="grid size-7 shrink-0 place-items-center rounded-full bg-gradient-to-br from-[#C084FC] to-[#6D28D9] text-[11px] font-semibold text-white"
        >
          {initialsOf(user)}
        </span>
        <span title={user.email} className={cn("truncate text-[13px] font-medium text-paper", compact && "max-sm:hidden")}>
          {user.displayName || user.email}
        </span>
        <ChevronDown
          aria-hidden="true"
          className={cn(
            "size-3.5 shrink-0 text-muted transition-all duration-300 group-hover:text-paper",
            compact && "max-sm:hidden",
            open && "rotate-180 text-paper",
          )}
        />
      </button>

      <AnimatePresence>
        {open && (
          <motion.div
            id="profile-menu"
            role="menu"
            initial={reduceMotion ? false : { opacity: 0, y: -8, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={reduceMotion ? { opacity: 0 } : { opacity: 0, y: -6, scale: 0.98 }}
            transition={{ duration: 0.2, ease: [0.22, 1, 0.36, 1] }}
            className="absolute right-0 top-[calc(100%+0.75rem)] w-60 origin-top-right rounded-2xl border border-hairline bg-ink/95 p-1.5 shadow-[0_28px_70px_-28px_rgba(0,0,0,0.95)] backdrop-blur-xl"
          >
            <div className="border-b border-hairline px-3 pb-2.5 pt-1.5">
              <p className="truncate text-[13px] font-medium text-paper">
                {user.displayName || user.email}
              </p>
              <p className="mt-0.5 truncate text-[11px] text-muted">{user.email}</p>
            </div>

            <Link
              href="/dashboard"
              role="menuitem"
              onClick={() => setOpen(false)}
              className="mt-1.5 flex items-center gap-2.5 rounded-xl px-3 py-2.5 text-sm text-muted transition-colors duration-200 hover:bg-white/[0.07] hover:text-paper"
            >
              <LayoutDashboard className="size-4" />
              Dashboard
            </Link>
            {user.role === "ADMIN" && (
              <Link href="/admin" role="menuitem" onClick={() => setOpen(false)}
                className="block rounded-xl px-3 py-2.5 text-sm text-muted hover:bg-white/[0.07] hover:text-paper">
                Administration
              </Link>
            )}

            <button
              type="button"
              role="menuitem"
              onClick={() => {
                setOpen(false);
                onSignOut();
              }}
              className="flex w-full cursor-pointer items-center gap-2.5 rounded-xl px-3 py-2.5 text-sm text-muted transition-colors duration-200 hover:bg-white/[0.07] hover:text-paper"
            >
              <LogOut className="size-4" />
              Sign out
            </button>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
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
          {NAV_ITEMS.map((item) => (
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
            <ProfileMenu user={user} onSignOut={() => void signOut()} />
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
                {NAV_ITEMS.map((item, index) => (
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
                  <div className="w-full">
                    <span
                      title={user.email}
                      className="block truncate text-sm text-muted"
                    >
                      {user.displayName || user.email}
                    </span>
                    {user.role === "ADMIN" && (
                      <Link href="/admin" className="mt-3 block text-sm text-brand-soft" onClick={() => setOpen(false)}>Administration</Link>
                    )}
                    <div className="mt-3 flex gap-2">
                      <Button
                        asChild
                        variant="outline"
                        className="flex-1"
                        onClick={() => setOpen(false)}
                      >
                        <Link href="/dashboard">Dashboard</Link>
                      </Button>
                      <Button
                        variant="outline"
                        className="flex-1"
                        onClick={() => {
                          setOpen(false);
                          void signOut();
                        }}
                      >
                        Sign out
                      </Button>
                    </div>
                  </div>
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

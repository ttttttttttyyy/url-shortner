import type { Metadata, Viewport } from "next";
import { Inter } from "next/font/google";
import { MotionConfig } from "framer-motion";

import { AuthProvider } from "@/components/AuthProvider";

import "./globals.css";

const inter = Inter({
  subsets: ["latin"],
  variable: "--font-inter",
  display: "swap",
});

export const metadata: Metadata = {
  metadataBase: new URL("https://shortly.app"),
  title: "Shortly — Long URLs. Short links. Big impact.",
  description:
    "Turn long, unwieldy URLs into short, memorable links. Custom aliases, real-time click analytics, QR codes and secure redirects in one elegant workspace.",
  keywords: [
    "url shortener",
    "short links",
    "link analytics",
    "qr code",
    "custom alias",
  ],
  openGraph: {
    title: "Shortly — Long URLs. Short links. Big impact.",
    description:
      "Turn long, unwieldy URLs into short, memorable links with analytics, QR codes and custom aliases.",
    type: "website",
    locale: "en_US",
    siteName: "Shortly",
  },
};

export const viewport: Viewport = {
  themeColor: "#0C0B1E",
  width: "device-width",
  initialScale: 1,
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en" className={inter.variable}>
      <body className="antialiased">
        {/* `reducedMotion="user"` makes every Framer Motion animation honour
            the OS-level "reduce motion" setting; CSS animations are handled
            in globals.css by the same media query.

            Auth is mounted here rather than per page so the home and
            dashboard routes share one recovered session instead of each
            calling `/auth/refresh` on mount. */}
        <MotionConfig reducedMotion="user">
          <AuthProvider>{children}</AuthProvider>
        </MotionConfig>
      </body>
    </html>
  );
}

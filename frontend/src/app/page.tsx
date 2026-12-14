import { MotionConfig } from "framer-motion";

import Navbar from "@/components/Navbar";
import Hero from "@/components/Hero";
import RecentLinks from "@/components/RecentLinks";
import Features from "@/components/Features";
import Footer from "@/components/Footer";
import { AuthProvider } from "@/components/AuthProvider";
import { LinkStoreProvider } from "@/components/LinkStore";

export default function Home() {
  return (
    /* `reducedMotion="user"` makes every Framer Motion animation honour the
       OS-level "reduce motion" setting; CSS animations are handled in
       globals.css by the same media query. */
    <MotionConfig reducedMotion="user">
      {/* Auth sits outside the link store: the store re-reads the backend
          whenever the session changes. */}
      <AuthProvider>
        <LinkStoreProvider>
          <Navbar />

          <main>
            <Hero />
            <RecentLinks />
            <Features />
          </main>

          <Footer />
        </LinkStoreProvider>
      </AuthProvider>
    </MotionConfig>
  );
}

import Navbar from "@/components/Navbar";
import Hero from "@/components/Hero";
import RecentLinks from "@/components/RecentLinks";
import Features from "@/components/Features";
import Footer from "@/components/Footer";
import { LinkStoreProvider } from "@/components/LinkStore";

export default function Home() {
  return (
    /* MotionConfig and AuthProvider live in the root layout, so both routes
       share one session and one reduced-motion setting. Auth sits outside the
       link store: the store re-reads the backend whenever the session changes. */
    <LinkStoreProvider>
      <Navbar />

      <main>
        <Hero />
        <RecentLinks />
        <Features />
      </main>

      <Footer />
    </LinkStoreProvider>
  );
}

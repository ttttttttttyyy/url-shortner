import type { Metadata } from "next";

import Navbar from "@/components/Navbar";
import Footer from "@/components/Footer";
import Dashboard from "@/components/Dashboard";

export const metadata: Metadata = {
  title: "Dashboard — Shortly",
  description:
    "Account-wide link counts, daily click charts and settings for your Shortly account.",
};

/**
 * The dashboard route. `<AuthProvider>` lives in the root layout, so the
 * session recovered from the refresh cookie is shared with the home page
 * instead of being resolved twice.
 */
export default function DashboardPage() {
  return (
    <>
      <Navbar />

      <main>
        <Dashboard />
      </main>

      <Footer />
    </>
  );
}

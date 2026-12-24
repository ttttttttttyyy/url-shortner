import Link from "next/link";
import PublicCard from "@/components/PublicCard";

export default function Cancel() {
  return (
    <PublicCard title="Checkout cancelled">
      <p className="text-muted">
        You left PayPal before completing checkout. You can review plans again in your dashboard.
      </p>
      <Link className="block text-brand-soft underline" href="/dashboard">
        Return to dashboard
      </Link>
    </PublicCard>
  );
}

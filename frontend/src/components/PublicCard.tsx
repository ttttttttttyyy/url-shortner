import Link from "next/link";
import { BrandMark } from "./Navbar";

export default function PublicCard({
  title,
  headerAction,
  children,
}: {
  title: string;
  headerAction?: React.ReactNode;
  children: React.ReactNode;
}) {
  return (
    <main className="grid min-h-dvh place-items-center bg-[radial-gradient(ellipse_at_top,#372163_0%,#0c0b1e_70%)] px-4 py-12 text-paper">
      <section className="glass glow-edge w-full min-w-0 max-w-md space-y-5 rounded-3xl p-6 sm:p-8">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <Link href="/" className="inline-flex items-center gap-2 text-lg font-semibold">
            <BrandMark /> Shortly
          </Link>
          {headerAction}
        </div>
        <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
        {children}
      </section>
    </main>
  );
}

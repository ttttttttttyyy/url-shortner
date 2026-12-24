"use client";

import { ArrowLeft } from "lucide-react";
import { useRouter } from "next/navigation";
import { Button } from "./ui/button";

export default function GoBackButton({
  fallback = "/",
}: {
  fallback?: "/" | "/admin" | "/dashboard";
}) {
  const router = useRouter();

  function goBack() {
    // The Navigation API only exposes history entries from this origin.
    const { navigation } = window as Window & { navigation?: { canGoBack: boolean } };
    if (navigation?.canGoBack ?? window.history.length > 1) router.back();
    else router.replace(fallback);
  }

  return (
    <Button type="button" size="sm" variant="outline" onClick={goBack}>
      <ArrowLeft className="size-4" aria-hidden="true" />
      Go back
    </Button>
  );
}

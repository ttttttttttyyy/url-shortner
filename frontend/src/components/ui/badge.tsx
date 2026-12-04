import * as React from "react";

import { cn } from "@/lib/utils";

/** Small uppercase section eyebrow used above headings. */
const Badge = React.forwardRef<
  HTMLSpanElement,
  React.HTMLAttributes<HTMLSpanElement>
>(({ className, ...props }, ref) => (
  <span
    ref={ref}
    className={cn(
      "inline-flex items-center gap-2 rounded-full border border-brand/30 bg-brand/10 px-3.5 py-1.5",
      "text-[11px] font-semibold uppercase tracking-[0.18em] text-brand-soft backdrop-blur-md",
      className,
    )}
    {...props}
  />
));
Badge.displayName = "Badge";

export { Badge };

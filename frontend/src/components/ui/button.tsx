import * as React from "react";
import { Slot } from "@radix-ui/react-slot";
import { cva, type VariantProps } from "class-variance-authority";

import { cn } from "@/lib/utils";

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-xl text-sm font-medium transition-all duration-300 disabled:pointer-events-none disabled:opacity-50 [&_svg]:pointer-events-none [&_svg]:shrink-0 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-soft",
  {
    variants: {
      variant: {
        default:
          "bg-brand text-white shadow-[0_10px_30px_-10px_rgba(145,71,255,0.9)] hover:bg-[#a05fff] hover:shadow-[0_14px_38px_-8px_rgba(145,71,255,1)] hover:-translate-y-0.5",
        gradient:
          "bg-gradient-to-r from-[#9147FF] via-[#a855f7] to-[#C084FC] text-white shadow-[0_10px_30px_-10px_rgba(145,71,255,0.95)] hover:shadow-[0_16px_42px_-8px_rgba(217,70,239,0.85)] hover:-translate-y-0.5",
        outline:
          "border border-hairline bg-white/[0.03] text-paper backdrop-blur-md hover:border-white/25 hover:bg-white/[0.07]",
        ghost: "text-muted hover:bg-white/[0.06] hover:text-paper",
        subtle: "bg-white/[0.06] text-paper hover:bg-white/[0.1]",
      },
      size: {
        default: "h-10 px-5",
        sm: "h-9 rounded-lg px-3.5 text-[13px]",
        lg: "h-12 rounded-xl px-7 text-[15px]",
        icon: "size-9 rounded-lg",
      },
    },
    defaultVariants: {
      variant: "default",
      size: "default",
    },
  },
);

export interface ButtonProps
  extends React.ButtonHTMLAttributes<HTMLButtonElement>,
    VariantProps<typeof buttonVariants> {
  asChild?: boolean;
}

const Button = React.forwardRef<HTMLButtonElement, ButtonProps>(
  ({ className, variant, size, asChild = false, ...props }, ref) => {
    const Comp = asChild ? Slot : "button";
    return (
      <Comp
        ref={ref}
        className={cn(buttonVariants({ variant, size }), className)}
        {...props}
      />
    );
  },
);
Button.displayName = "Button";

export { Button, buttonVariants };

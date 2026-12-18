"use client";

import * as React from "react";

import { cn } from "@/lib/utils";

export interface VerificationCodeInputProps {
  /** Digits entered so far, e.g. `"482"` while typing a 6-digit code. */
  value: string;
  onChange: (value: string) => void;
  /** Number of boxes to render. Codes sent by the backend are 6 digits. */
  length?: number;
  id?: string;
  disabled?: boolean;
  /** Red error styling, e.g. after a wrong code was rejected. */
  invalid?: boolean;
  /** `light` for drawing on a white card instead of the dark theme. */
  tone?: "dark" | "light";
  autoFocus?: boolean;
  /** Called as soon as every box holds a digit. */
  onComplete?: (value: string) => void;
  className?: string;
}

/**
 * One box per digit for entering a numeric verification code.
 *
 * Typing advances to the next box, Backspace on an empty box steps back and
 * clears the previous digit, and pasting (or a one-time-code autofill) fills
 * every remaining box at once. The value stays a plain digit string, so it
 * drops straight into the existing API calls.
 */
function VerificationCodeInput({
  value,
  onChange,
  length = 6,
  id,
  disabled = false,
  invalid = false,
  tone = "dark",
  autoFocus = false,
  onComplete,
  className,
}: VerificationCodeInputProps) {
  const inputRefs = React.useRef<Array<HTMLInputElement | null>>([]);
  const autoFocusedRef = React.useRef(false);

  const digits = value.replace(/\D/g, "").slice(0, length);

  const focusBox = React.useCallback((index: number) => {
    const clamped = Math.max(0, Math.min(index, length - 1));
    inputRefs.current[clamped]?.focus();
  }, [length]);

  // Focus the first empty box once when the step appears.
  React.useEffect(() => {
    if (!autoFocus || disabled || autoFocusedRef.current) return;
    autoFocusedRef.current = true;
    const index = Math.min(digits.length, length - 1);
    const timer = window.setTimeout(() => focusBox(index), 50);
    return () => window.clearTimeout(timer);
    // `digits.length` is only read for the initial placement.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [autoFocus, disabled, focusBox, length]);

  /** Write `incoming` starting at `index`, overflowing into later boxes. */
  const writeFrom = React.useCallback(
    (index: number, incoming: string) => {
      const boxes = Array.from({ length }, (_, i) => digits[i] ?? "");
      let lastFilled = index;
      incoming.split("").forEach((digit, offset) => {
        const position = index + offset;
        if (position >= length) return;
        boxes[position] = digit;
        lastFilled = position;
      });
      const next = boxes.join("");
      onChange(next);
      if (next.length === length) onComplete?.(next);
      focusBox(Math.min(lastFilled + 1, length - 1));
    },
    [digits, focusBox, length, onChange, onComplete],
  );

  const clearAt = React.useCallback(
    (index: number) => {
      const boxes = Array.from({ length }, (_, i) => digits[i] ?? "");
      boxes[index] = "";
      onChange(boxes.join(""));
    },
    [digits, length, onChange],
  );

  const handleChange = (index: number) => (event: React.ChangeEvent<HTMLInputElement>) => {
    const incoming = event.target.value.replace(/\D/g, "");
    if (!incoming) {
      clearAt(index);
      return;
    }
    writeFrom(index, incoming);
  };

  const handleKeyDown = (index: number) => (event: React.KeyboardEvent<HTMLInputElement>) => {
    if (event.key === "Backspace" && !digits[index] && index > 0) {
      // Empty box: step back and remove the previous digit in one press.
      event.preventDefault();
      clearAt(index - 1);
      focusBox(index - 1);
    } else if (event.key === "ArrowLeft") {
      event.preventDefault();
      focusBox(index - 1);
    } else if (event.key === "ArrowRight") {
      event.preventDefault();
      focusBox(index + 1);
    } else if (event.key === "Home") {
      event.preventDefault();
      focusBox(0);
    } else if (event.key === "End") {
      event.preventDefault();
      focusBox(length - 1);
    }
  };

  const handlePaste = (index: number) => (event: React.ClipboardEvent<HTMLInputElement>) => {
    const incoming = event.clipboardData.getData("text").replace(/\D/g, "");
    if (!incoming) return;
    event.preventDefault();
    writeFrom(index, incoming);
  };

  const half = Math.floor(length / 2);

  return (
    <div
      role="group"
      aria-label="Verification code"
      className={cn("flex w-full min-w-0 items-center gap-2", className)}
    >
      {Array.from({ length }, (_, index) => {
        const char = digits[index] ?? "";
        const filled = char !== "";
        return (
          <React.Fragment key={index}>
            {index === half && length > 2 && (
              // Split the code 3 + 3 the way bank cards print it.
              <span
                aria-hidden="true"
                className={cn(
                  "mx-0.5 size-1 shrink-0 rounded-full",
                  tone === "light" ? "bg-ink/30" : "bg-muted/50",
                )}
              />
            )}
            <input
              ref={(node) => {
                inputRefs.current[index] = node;
              }}
              id={index === 0 && id ? id : id ? `${id}-${index + 1}` : undefined}
              type="text"
              inputMode="numeric"
              autoComplete={index === 0 ? "one-time-code" : "off"}
              aria-label={`Digit ${index + 1} of ${length}`}
              aria-invalid={invalid || undefined}
              className={cn(
                "h-14 min-w-0 flex-1 rounded-xl border text-center text-xl font-semibold tabular-nums caret-brand-soft transition-all duration-200",
                tone === "light"
                  ? "bg-white text-ink placeholder:text-ink/25 hover:border-ink/20 focus:outline-none focus:ring-2"
                  : "bg-white/[0.04] text-paper placeholder:text-muted/40 backdrop-blur-md hover:border-white/25 focus:bg-white/[0.06] focus:outline-none focus:ring-2",
                filled
                  ? tone === "light"
                    ? "border-brand/50 bg-brand/[0.08] shadow-[0_0_18px_-6px_rgba(145,71,255,0.5)]"
                    : "border-brand/45 bg-brand/[0.10] shadow-[0_0_18px_-6px_rgba(145,71,255,0.7)]"
                  : tone === "light"
                    ? "border-ink/10"
                    : "border-hairline",
                invalid
                  ? tone === "light"
                    ? "border-rose-400 bg-rose-50 focus:border-rose-400 focus:ring-rose-200"
                    : "border-rose-400/60 bg-rose-500/[0.08] focus:border-rose-400/70 focus:ring-rose-400/30"
                  : "focus:border-brand/70 focus:ring-brand/30",
                "disabled:cursor-not-allowed disabled:opacity-50",
              )}
              placeholder="·"
              // size=1: keep the input's intrinsic (min-content) width tiny.
              // The default size=20 inflates ancestor grid tracks and blows
              // the row out wider than the dialog.
              size={1}
              value={char}
              disabled={disabled}
              onChange={handleChange(index)}
              onKeyDown={handleKeyDown(index)}
              onPaste={handlePaste(index)}
              onFocus={(event) => event.target.select()}
            />
          </React.Fragment>
        );
      })}
    </div>
  );
}

export { VerificationCodeInput };

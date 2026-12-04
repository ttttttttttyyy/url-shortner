"use client";

import * as React from "react";
import { motion, useReducedMotion } from "framer-motion";

import UrlShortener from "@/components/UrlShortener";
import HeroIllustration from "@/components/HeroIllustration";

const HEADLINE = ["Long URLs.", "Short links.", "Big impact."];

/**
 * Two-column hero: copy + working shortener on the left, floating 3D
 * illustration on the right. On small screens the copy and the form come
 * first, the artwork follows.
 */
export default function Hero() {
  const reduceMotion = useReducedMotion();

  const container = {
    hidden: {},
    show: {
      transition: { staggerChildren: reduceMotion ? 0 : 0.09, delayChildren: 0.05 },
    },
  };

  const item = {
    hidden: reduceMotion ? { opacity: 0 } : { opacity: 0, y: 22 },
    show: {
      opacity: 1,
      y: 0,
      transition: { duration: 0.7, ease: [0.22, 1, 0.36, 1] as const },
    },
  };

  return (
    <section id="home" className="relative overflow-hidden">
      {/* ------------------------------------------------ background ------- */}
      <div className="pointer-events-none absolute inset-0 -z-10" aria-hidden="true">
        {/* Primary wash from the top-left, matching the reference */}
        <div
          className="absolute -left-40 -top-52 h-[720px] w-[720px] rounded-full blur-[110px]"
          style={{
            background:
              "radial-gradient(closest-side, rgba(145,71,255,0.55), rgba(145,71,255,0.14) 60%, transparent 80%)",
          }}
        />
        {/* Secondary glow drifting behind the illustration */}
        <div
          className="animate-aurora absolute -right-32 top-10 h-[620px] w-[620px] rounded-full blur-[120px]"
          style={{
            background:
              "radial-gradient(closest-side, rgba(217,70,239,0.34), rgba(145,71,255,0.16) 55%, transparent 78%)",
          }}
        />
        {/* Faint dot matrix for a futuristic texture */}
        <div
          className="absolute inset-0 opacity-[0.35]"
          style={{
            backgroundImage:
              "radial-gradient(rgba(255,255,255,0.16) 1px, transparent 1px)",
            backgroundSize: "34px 34px",
            maskImage:
              "radial-gradient(ellipse 70% 60% at 50% 30%, #000 10%, transparent 75%)",
            WebkitMaskImage:
              "radial-gradient(ellipse 70% 60% at 50% 30%, #000 10%, transparent 75%)",
          }}
        />
        {/* Seam into the next section */}
        <div className="absolute inset-x-0 bottom-0 h-40 bg-gradient-to-b from-transparent to-ink" />
      </div>

      {/* ------------------------------------------------ content ---------- */}
      <motion.div
        variants={container}
        initial="hidden"
        animate="show"
        className="mx-auto grid w-full max-w-7xl items-center gap-12 px-5 pb-20 pt-32 sm:px-8 sm:pt-36 lg:grid-cols-[minmax(0,1.05fr)_minmax(0,0.95fr)] lg:gap-8 lg:pb-28 lg:pt-40"
      >
        {/* Left: copy + shortener */}
        <div className="relative z-10 max-w-[640px]">
          <motion.h1
            variants={item}
            className="text-[42px] font-semibold leading-[1.03] tracking-[-0.035em] text-paper sm:text-[58px] lg:text-[64px]"
          >
            {HEADLINE.map((line, index) => (
              <span key={line} className="block">
                {index === HEADLINE.length - 1 ? (
                  <span className="text-gradient">{line}</span>
                ) : (
                  line
                )}
              </span>
            ))}
          </motion.h1>

          <motion.p
            variants={item}
            className="mt-5 max-w-[540px] text-[15px] leading-relaxed text-muted sm:text-base"
          >
            Turn long, unwieldy URLs into short, memorable links — then watch
            every click roll in. Custom aliases, real-time analytics and QR
            codes, all in one elegant workspace.
          </motion.p>

          <motion.div variants={item} className="mt-8">
            <UrlShortener />
          </motion.div>
        </div>

        {/* Right: floating 3D illustration */}
        <motion.div
          variants={item}
          className="relative lg:-mr-4"
          aria-label="Product illustration"
        >
          <HeroIllustration />
        </motion.div>
      </motion.div>
    </section>
  );
}

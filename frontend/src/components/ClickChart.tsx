import type { DailyClicks } from "@/services/api";

interface ClickChartProps {
  series: (Pick<DailyClicks, "day" | "clicks"> & Partial<Pick<DailyClicks, "uniqueClicks">>)[];
  /** Reporting window in days — drives the axis caption and the redraw. */
  days: number;
  /** Inline strip for list rows: bars only, no axes or labels. */
  compact?: boolean;
  /** `light` for drawing on a white card instead of the dark theme. */
  tone?: "dark" | "light";
}

const FRAME = {
  width: 720,
  height: 216,
  left: 40,
  right: 12,
  top: 14,
  bottom: 30,
};

const SPARK = { width: 160, height: 34 };

/**
 * Builds an axis whose five gridline labels are all whole numbers.
 *
 * Click counts are integers, so a fractional ceiling produced labels like
 * `1, 1, 1, 0, 0` — three gridlines rounding to the same value. The step is
 * rounded up to a 1–10 × 10ⁿ figure and the ceiling is exactly four steps,
 * which keeps every tick on an integer while leaving headroom above the peak.
 */
function axisScale(maxClicks: number): { max: number; ticks: number[] } {
  const step = niceStep(Math.max(1, Math.ceil(maxClicks / 4)));
  const max = step * 4;
  return { max, ticks: [0, step, step * 2, step * 3, max] };
}

/** Smallest 1–10 × 10ⁿ figure that is at least `value`. */
function niceStep(value: number): number {
  const magnitude = 10 ** Math.floor(Math.log10(value));
  const normalized = value / magnitude;
  const ladder = [1, 1.5, 2, 3, 4, 5, 6, 8, 10];
  return (ladder.find((rung) => normalized <= rung) ?? 10) * magnitude;
}

/**
 * Formats a bucket day.
 *
 * The backend buckets by **UTC** day, so the label is rendered in UTC too —
 * local time would slide the date for anyone west of Greenwich.
 */
function dayLabel(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return "";
  return date.toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
    timeZone: "UTC",
  });
}

/**
 * Daily click bars drawn as inline SVG.
 *
 * There is no charting dependency on purpose: the bars pick up the design
 * tokens directly, and the growth animation is a plain CSS keyframe that
 * `globals.css` already collapses under `prefers-reduced-motion`.
 *
 * A window with no clicks still draws its real baseline — it is never
 * replaced with a placeholder curve.
 */
export default function ClickChart({
  series,
  days,
  compact = false,
  tone = "dark",
}: ClickChartProps) {
  const light = tone === "light";
  const gridStroke = light ? "rgba(23,17,45,0.10)" : "rgba(255,255,255,0.09)";
  const labelFill = light ? "rgba(91,84,118,0.85)" : "rgba(184,180,199,0.75)";
  const labelFillAxis = light ? "rgba(91,84,118,0.8)" : "rgba(184,180,199,0.7)";
  const emptyBar = light ? "rgba(23,17,45,0.10)" : "rgba(255,255,255,0.10)";
  const clicks = series.map((point) => point.clicks);
  /* `peak` is the real maximum (used for the caption); `axis` is the scaled
     ceiling the bars are drawn against. */
  const peak = Math.max(0, ...clicks);
  const axis = axisScale(peak);
  const total = clicks.reduce((sum, value) => sum + value, 0);

  const summary =
    series.length === 0
      ? `No analytics for the last ${days} days`
      : `${total} click${total === 1 ? "" : "s"} across ${series.length} days, peak ${peak}`;

  if (compact)
    return <Sparkline series={series} max={axis.max} label={summary} tone={tone} />;

  const plotX = FRAME.left;
  const plotY = FRAME.top;
  const plotW = FRAME.width - FRAME.left - FRAME.right;
  const plotH = FRAME.height - FRAME.top - FRAME.bottom;
  const baseline = plotY + plotH;

  const count = series.length;
  const slot = count > 0 ? plotW / count : plotW;
  /* Dense windows (90/365 days) overlap into a silhouette rather than
     collapsing into sub-pixel slivers. */
  const gap = count > 120 ? 0 : count > 45 ? 1 : 2;
  const barWidth = Math.max(0.8, slot - gap);

  /* Up to five x labels: first, last, and evenly spaced between. */
  const labelIndexes = Array.from(
    new Set(
      [0, 1, 2, 3, 4].map((step) =>
        count > 0 ? Math.round((step * (count - 1)) / 4) : 0,
      ),
    ),
  );

  return (
    <figure className="m-0">
      <div className="relative">
        <svg
          viewBox={`0 0 ${FRAME.width} ${FRAME.height}`}
          className="h-auto w-full"
          role="img"
          aria-label={summary}
        >
          {/* ------------------------------------------------------- grid */}
          {axis.ticks.map((tick) => {
            const y = baseline - (tick / axis.max) * plotH;
            return (
              <g key={tick}>
                <line
                  x1={plotX}
                  x2={plotX + plotW}
                  y1={y}
                  y2={y}
                  stroke={gridStroke}
                  strokeDasharray={tick === 0 ? undefined : "3 5"}
                />
                <text
                  x={plotX - 10}
                  y={y}
                  textAnchor="end"
                  dominantBaseline="middle"
                  fill={labelFill}
                  fontSize="11"
                >
                  {tick}
                </text>
              </g>
            );
          })}

          {/* -------------------------------------------------------- bars */}
          <g key={`${days}-${count}`} className="chart-bars">
            {series.map((point, index) => {
              const height = (point.clicks / axis.max) * plotH;
              return (
                <rect
                  key={point.day}
                  x={plotX + index * slot + gap / 2}
                  y={baseline - height}
                  width={barWidth}
                  height={height}
                  rx={Math.min(2, barWidth / 2)}
                  fill={point.clicks > 0 ? "url(#clickBar)" : emptyBar}
                  style={{ animationDelay: `${Math.min(index * 6, 420)}ms` }}
                >
                  <title>{`${dayLabel(point.day)} — ${point.clicks} clicks${point.uniqueClicks === undefined ? "" : `, ${point.uniqueClicks} unique`}`}</title>
                </rect>
              );
            })}
          </g>

          {/* -------------------------------------------------------- axis */}
          {count > 0 &&
            labelIndexes
              .filter((index) => index < count)
              .map((index) => (
                <text
                  key={`label-${index}`}
                  x={plotX + index * slot + slot / 2}
                  y={baseline + 18}
                  textAnchor="middle"
                  fill={labelFillAxis}
                  fontSize="11"
                >
                  {dayLabel(series[index].day)}
                </text>
              ))}

          {/* --------------------------------------------------- gradient */}
          <defs>
            <linearGradient id="clickBar" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="#E879F9" />
              <stop offset="55%" stopColor="#A855F7" />
              <stop offset="100%" stopColor="#7C3AED" />
            </linearGradient>
          </defs>
        </svg>

        {/* Empty windows say so over the real, flat baseline. */}
        {total === 0 && count > 0 && (
          <p
            className={`absolute inset-0 grid place-items-center text-center text-[13px] ${light ? "text-ink/50" : "text-muted"}`}
          >
            No clicks in the last {days} days
          </p>
        )}
      </div>

      <figcaption className="sr-only">{summary}</figcaption>
    </figure>
  );
}

/** Bars-only strip for list rows. */
function Sparkline({
  series,
  max,
  label,
  tone = "dark",
}: {
  series: ClickChartProps["series"];
  max: number;
  label: string;
  tone?: "dark" | "light";
}) {
  const light = tone === "light";
  if (series.length === 0) {
    return (
      <span
        aria-hidden="true"
        className="block h-[34px] w-40 rounded-md border border-dashed border-hairline"
      />
    );
  }

  const slot = SPARK.width / series.length;
  const barWidth = Math.max(1, slot - (series.length > 45 ? 0 : 1.5));
  const baseline = SPARK.height - 1;

  return (
    <svg
      viewBox={`0 0 ${SPARK.width} ${SPARK.height}`}
      className="h-[34px] w-40 shrink-0"
      preserveAspectRatio="none"
      role="img"
      aria-label={label}
    >
      {/* An all-zero window still shows its baseline, so the strip reads as
          "no clicks yet" rather than as a missing element. */}
      <line
        x1="0"
        x2={SPARK.width}
        y1={baseline}
        y2={baseline}
        stroke={light ? "rgba(23,17,45,0.16)" : "rgba(255,255,255,0.16)"}
        strokeWidth="1"
      />
      {series.map((point, index) => {
        const height =
          point.clicks > 0
            ? Math.max(2, (point.clicks / max) * (SPARK.height - 2))
            : 0;
        return (
          <rect
            key={point.day}
            x={index * slot}
            y={baseline - height}
            width={barWidth}
            height={height}
            fill={
              point.clicks > 0 ? "#A855F7" : light ? "rgba(23,17,45,0.10)" : "rgba(255,255,255,0.10)"
            }
          >
            <title>{`${dayLabel(point.day)} — ${point.clicks} clicks`}</title>
          </rect>
        );
      })}
    </svg>
  );
}

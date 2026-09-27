import type { RatingPoint } from './api';
import { date } from './format';

/**
 * A rating over time as a plain line: the lowest and highest rating on the left, first and last date below.
 * No chart library – an SVG that scales with its box.
 */
export function RatingChart({ points, color = 'var(--accent)' }: { points: RatingPoint[]; color?: string }) {
  if (points.length < 2) {
    return null;
  }
  const width = 600;
  const height = 150;
  const pad = 8;
  const ratings = points.map((point) => point.rating);
  const min = Math.min(...ratings);
  const max = Math.max(...ratings);
  const span = Math.max(1, max - min);
  // Evenly spaced by match, not by time: a busy evening would otherwise squeeze into a line.
  const x = (index: number) => pad + (index / (points.length - 1)) * (width - pad * 2);
  const y = (rating: number) => pad + (1 - (rating - min) / span) * (height - pad * 2);
  const path = points.map((point, index) => `${index === 0 ? 'M' : 'L'}${x(index).toFixed(1)},${y(point.rating).toFixed(1)}`).join(' ');
  const last = points[points.length - 1];
  return (
    <div className="chart">
      <div className="chart-axis">
        <span>{max}</span>
        <span>{min}</span>
      </div>
      <div className="chart-plot">
        <svg viewBox={`0 0 ${width} ${height}`} preserveAspectRatio="none" role="img" aria-label={`${points[0].rating} → ${last.rating}`}>
          <line x1={pad} x2={width - pad} y1={y(max)} y2={y(max)} className="chart-grid" />
          <line x1={pad} x2={width - pad} y1={y(min)} y2={y(min)} className="chart-grid" />
          <path d={path} fill="none" stroke={color} strokeWidth="2" vectorEffect="non-scaling-stroke" strokeLinejoin="round" />
        </svg>
        <div className="chart-dates">
          <span>{date(points[0].at)}</span>
          <span>{date(last.at)}</span>
        </div>
      </div>
    </div>
  );
}

/** A tiny rating line for tables. */
export function Sparkline({ points }: { points: RatingPoint[] }) {
  if (points.length < 2) {
    return null;
  }
  const width = 72;
  const height = 20;
  const ratings = points.map((point) => point.rating);
  const min = Math.min(...ratings);
  const span = Math.max(1, Math.max(...ratings) - min);
  const path = points
    .map((point, index) => {
      const px = (index / (points.length - 1)) * (width - 2) + 1;
      const py = 1 + (1 - (point.rating - min) / span) * (height - 2);
      return `${index === 0 ? 'M' : 'L'}${px.toFixed(1)},${py.toFixed(1)}`;
    })
    .join(' ');
  const up = points[points.length - 1].rating >= points[0].rating;
  return (
    <svg className="sparkline" width={width} height={height} viewBox={`0 0 ${width} ${height}`} aria-hidden="true">
      <path d={path} fill="none" stroke={up ? 'var(--green)' : 'var(--red)'} strokeWidth="1.5" strokeLinejoin="round" />
    </svg>
  );
}

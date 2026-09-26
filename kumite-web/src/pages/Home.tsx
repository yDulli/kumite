import type { CSSProperties } from 'react';
import type { ServerInfo } from '../api';
import { Pill, Search, Section } from '../components';
import { t } from '../i18n';
import { Link } from '../router';

export function Home({ server }: { server: ServerInfo }) {
  const season = server.seasons.find((entry) => entry.id === server.currentSeason);
  return (
    <>
      <section className="hero">
        <p className="eyebrow">{server.name}</p>
        <h1 className="hero-title">
          <span className="gradient-text">{t().tagline}</span>
        </h1>
        <div className="hero-meta">
          {season ? <Pill tone="gold">{season.name}</Pill> : <Pill>{t().noSeason}</Pill>}
        </div>
        <Search big />
      </section>
      <Section title={t().kits}>
        <div className="kit-grid">
          {server.kits.map((kit) => {
            const style = { '--kit': kit.color ?? '#E5484D' } as CSSProperties;
            const content = (
              <>
                <span className="kit-card-name">{kit.name}</span>
                <span className="kit-card-meta">
                  {kit.ranked ? `${t().rankedKit}${kit.placed > 0 ? ` · ${t().placed(kit.placed)}` : ''}` : t().unrankedKit}
                </span>
                {kit.ranked && <span className="kit-card-link">{t().viewLeaderboard} →</span>}
              </>
            );
            return kit.ranked ? (
              <Link key={kit.id} href={`/leaderboard/${kit.id}`} className="kit-card card" style={style}>
                {content}
              </Link>
            ) : (
              <div key={kit.id} className="kit-card card kit-card-plain" style={style}>
                {content}
              </div>
            );
          })}
        </div>
      </Section>
    </>
  );
}

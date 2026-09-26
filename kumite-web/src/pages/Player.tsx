import type { CSSProperties } from 'react';
import { type HistoryItem, type KitStanding, type PlayerProfile, type ServerInfo, useApi } from '../api';
import { Avatar, BeltBadge, KitName, Load, Pill, Section, Stat } from '../components';
import { ago, duration, signed } from '../format';
import { t } from '../i18n';
import { Link } from '../router';

export function Player({ server, name }: { server: ServerInfo; name: string }) {
  const loaded = useApi<PlayerProfile>(`/api/players/${encodeURIComponent(name)}`);
  return (
    <Load loaded={loaded} missing={t().playerNotFound}>
      {(profile) => <Profile server={server} profile={profile} />}
    </Load>
  );
}

function Profile({ server, profile }: { server: ServerInfo; profile: PlayerProfile }) {
  const best = profile.kits
    .filter((kit) => kit.rating?.placed && kit.rating.belt)
    .sort((a, b) => (b.rating?.rating ?? 0) - (a.rating?.rating ?? 0))[0];
  const total = profile.total;
  return (
    <>
      <section className="profile-head card">
        <Avatar uuid={profile.uuid} name={profile.name} size={112} ring={best?.rating?.belt?.color} />
        <div className="profile-title">
          <h1>{profile.name}</h1>
          <div className="profile-badges">
            {best?.rating?.belt && <BeltBadge belt={best.rating.belt} dan={best.rating.dan} />}
            {profile.season && <Pill>{profile.season.name}</Pill>}
          </div>
        </div>
      </section>
      <div className="stat-grid">
        <Stat label={t().matches} value={total.matches} />
        <Stat label={t().wins} value={total.wins} tone="var(--green)" />
        <Stat label={t().losses} value={total.losses} tone="var(--red)" />
        <Stat label={t().winRate} value={`${total.winRate}%`} />
        <Stat label={t().bestStreak} value={total.bestStreak} />
        <Stat label={`${t().kills} / ${t().deaths}`} value={`${total.kills} / ${total.deaths}`} />
      </div>
      {profile.kits.length > 0 && (
        <Section title={t().kits}>
          <div className="standing-grid">
            {profile.kits.map((standing) => (
              <Standing key={standing.kit} server={server} standing={standing} />
            ))}
          </div>
        </Section>
      )}
      <Section title={t().recentMatches}>
        {profile.history.length === 0 ? (
          <p className="muted">{t().noMatches}</p>
        ) : (
          <div className="history">
            {profile.history.map((item) => (
              <History key={item.matchId} server={server} item={item} />
            ))}
          </div>
        )}
      </Section>
    </>
  );
}

function Standing({ server, standing }: { server: ServerInfo; standing: KitStanding }) {
  const kit = server.kits.find((entry) => entry.id === standing.kit);
  const rating = standing.rating;
  const record = standing.record;
  return (
    <div className="standing card" style={{ '--kit': kit?.color ?? '#E5484D' } as CSSProperties}>
      <div className="standing-top">
        <KitName kit={kit} id={standing.kit} />
        {rating?.position ? (
          <Link href={`/leaderboard/${standing.kit}`} className="rank">
            {t().rank(rating.position)}
          </Link>
        ) : null}
      </div>
      {rating?.placed ? (
        <div className="standing-rating">
          <span className="rating-number">{rating.rating}</span>
          {rating.belt && <BeltBadge belt={rating.belt} dan={rating.dan} />}
        </div>
      ) : rating ? (
        <div className="standing-rating">
          <span className="muted">{t().placementLeft(rating.placementsLeft)}</span>
          <div className="progress">
            <div
              className="progress-bar"
              style={{ width: `${Math.round((100 * (server.placements - rating.placementsLeft)) / Math.max(1, server.placements))}%` }}
            />
          </div>
        </div>
      ) : (
        <div className="standing-rating muted">{kit?.ranked ? t().notRanked : t().unrankedKit}</div>
      )}
      <div className="standing-record">
        <span>
          <b className="green">{record.wins}</b> {t().wins}
        </span>
        <span>
          <b className="red">{record.losses}</b> {t().losses}
        </span>
        <span>
          <b>{record.winRate}%</b>
        </span>
        {rating?.placed && (
          <span className="muted">
            {t().peak} {rating.peak}
          </span>
        )}
      </div>
    </div>
  );
}

function History({ server, item }: { server: ServerInfo; item: HistoryItem }) {
  const kit = server.kits.find((entry) => entry.id === item.kit);
  const change = item.ratingBefore !== null && item.ratingAfter !== null ? item.ratingAfter - item.ratingBefore : null;
  const label = { win: t().win, loss: t().loss, draw: t().draw, aborted: t().aborted }[item.result];
  return (
    <Link href={`/match/${item.matchId}`} className={`history-row result-${item.result}`}>
      <span className="history-result">{label}</span>
      <span className="history-main">
        <KitName kit={kit} id={item.kit} />
        <span className="history-vs">
          {t().vs} {item.opponents.join(', ')}
        </span>
      </span>
      <span className="history-side">
        {item.ranked && change !== null ? (
          <span className={change >= 0 ? 'green' : 'red'}>{signed(change)}</span>
        ) : (
          <span className="muted">{t().modes[item.mode] ?? item.mode}</span>
        )}
        <span className="muted small">
          {duration(item.durationMs)} · {ago(item.endedAt)}
        </span>
      </span>
    </Link>
  );
}

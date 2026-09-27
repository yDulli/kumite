import {
  Calendar,
  Clock,
  Crosshair,
  Flame,
  Layers,
  ListOrdered,
  Percent,
  Swords,
  TrendingDown,
  TrendingUp,
  Trophy,
  X,
} from 'lucide-react';
import { type HistoryItem, type KitStanding, type PlayerProfile, type ServerInfo, useApi } from '../api';
import { Avatar, BeltTag, Icon, KitName, Load, Panel, Stat, Tag } from '../components';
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
      <section className="player-head">
        <Avatar uuid={profile.uuid} name={profile.name} size={64} />
        <div>
          <h1>{profile.name}</h1>
          <div className="tags">
            {best?.rating?.belt && <BeltTag belt={best.rating.belt} dan={best.rating.dan} />}
            {profile.season && <Tag icon={Calendar}>{profile.season.name}</Tag>}
          </div>
        </div>
      </section>
      <div className="stats">
        <Stat icon={Swords} label={t().matches} value={total.matches} />
        <Stat icon={Trophy} label={t().wins} value={total.wins} tone="green" />
        <Stat icon={X} label={t().losses} value={total.losses} tone="red" />
        <Stat icon={Percent} label={t().winRate} value={`${total.winRate}%`} />
        <Stat icon={Flame} label={t().bestStreak} value={total.bestStreak} />
        <Stat icon={Crosshair} label={`${t().kills} / ${t().deaths}`} value={`${total.kills} / ${total.deaths}`} />
      </div>
      {profile.kits.length > 0 && (
        <Panel icon={Layers} title={t().kits} aside={profile.kits.length}>
          <table className="table">
            <thead>
              <tr>
                <th>{t().kit}</th>
                <th>{t().rating}</th>
                <th className="optional">{t().rankShort}</th>
                <th className="right">{t().record}</th>
                <th className="right optional">{t().winRate}</th>
              </tr>
            </thead>
            <tbody>
              {profile.kits.map((standing) => (
                <Standing key={standing.kit} server={server} standing={standing} />
              ))}
            </tbody>
          </table>
        </Panel>
      )}
      <Panel icon={Clock} title={t().recentMatches} aside={profile.history.length || undefined}>
        {profile.history.length === 0 ? (
          <p className="panel-body muted">{t().noMatches}</p>
        ) : (
          <div className="history">
            {profile.history.map((item) => (
              <History key={item.matchId} server={server} item={item} />
            ))}
          </div>
        )}
      </Panel>
    </>
  );
}

function Standing({ server, standing }: { server: ServerInfo; standing: KitStanding }) {
  const kit = server.kits.find((entry) => entry.id === standing.kit);
  const rating = standing.rating;
  const record = standing.record;
  let ratingCell;
  if (rating?.placed) {
    ratingCell = (
      <div className="tags">
        <span className="rating">{rating.rating}</span>
        {rating.belt && <BeltTag belt={rating.belt} dan={rating.dan} />}
      </div>
    );
  } else if (rating) {
    ratingCell = (
      <div className="tags">
        <div className="progress" title={t().placementLeft(rating.placementsLeft)}>
          <div
            className="progress-bar"
            style={{ width: `${Math.round((100 * (server.placements - rating.placementsLeft)) / Math.max(1, server.placements))}%` }}
          />
        </div>
        <span className="meta">{t().placementLeft(rating.placementsLeft)}</span>
      </div>
    );
  } else {
    ratingCell = <span className="faint">{kit?.ranked ? t().notRanked : t().unrankedKit}</span>;
  }
  return (
    <tr>
      <td>
        <KitName kit={kit} id={standing.kit} />
      </td>
      <td>{ratingCell}</td>
      <td className="optional">
        {rating?.position ? (
          <Link href={`/leaderboard/${standing.kit}`} className="meta">
            <Icon icon={ListOrdered} size={12} />#{rating.position}
          </Link>
        ) : (
          <span className="faint">–</span>
        )}
      </td>
      <td className="right num">
        <span className="green">{record.wins}</span>
        <span className="faint">–</span>
        <span className="red">{record.losses}</span>
      </td>
      <td className="right num optional">{record.winRate}%</td>
    </tr>
  );
}

function History({ server, item }: { server: ServerInfo; item: HistoryItem }) {
  const kit = server.kits.find((entry) => entry.id === item.kit);
  const change = item.ratingBefore !== null && item.ratingAfter !== null ? item.ratingAfter - item.ratingBefore : null;
  const label = t().results[item.result] ?? item.result;
  return (
    <Link href={`/match/${item.matchId}`} className="history-row">
      <span className={`result result-${item.result}`}>{label}</span>
      <span className="history-kit">
        <KitName kit={kit} id={item.kit} />
        <span className="history-vs">
          {t().vs} {item.opponents.join(', ')}
        </span>
        <span className="meta faint mobile-only">
          {duration(item.durationMs)} · {ago(item.endedAt)}
        </span>
      </span>
      <span className="meta optional-cell">{t().modes[item.mode] ?? item.mode}</span>
      <span className="history-change">
        {item.ranked && change !== null ? (
          <span className={change >= 0 ? 'change green' : 'change red'}>
            <Icon icon={change >= 0 ? TrendingUp : TrendingDown} size={12} />
            {signed(change)}
          </span>
        ) : (
          <span className="faint">–</span>
        )}
      </span>
      <span className="cell-stack optional-cell">
        <span className="meta">
          <Icon icon={Clock} size={12} />
          {duration(item.durationMs)}
        </span>
        <span className="meta faint">{ago(item.endedAt)}</span>
      </span>
    </Link>
  );
}

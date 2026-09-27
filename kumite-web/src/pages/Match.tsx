import type { LucideIcon } from 'lucide-react';
import {
  Apple,
  ArrowLeftRight,
  Calendar,
  CircleDot,
  Clock,
  Crosshair,
  Crown,
  Flag,
  FlaskConical,
  Heart,
  MapPin,
  Shield,
  Swords,
  Target,
  TrendingDown,
  TrendingUp,
  Zap,
} from 'lucide-react';
import { type Match as MatchData, type MatchPlayer, type ServerInfo, useApi } from '../api';
import { Avatar, Icon, KitName, Load, Tag } from '../components';
import { date, duration, number, signed } from '../format';
import { t } from '../i18n';
import { Link } from '../router';

export function Match({ server, id }: { server: ServerInfo; id: string }) {
  const loaded = useApi<MatchData>(`/api/matches/${encodeURIComponent(id)}`);
  return (
    <Load loaded={loaded} missing={t().matchNotFound}>
      {(match) => <MatchPage server={server} match={match} />}
    </Load>
  );
}

function MatchPage({ server, match }: { server: ServerInfo; match: MatchData }) {
  const kit = server.kits.find((entry) => entry.id === match.kit);
  const winners = match.teams.flat().filter((player) => player.winner);
  const result =
    winners.length > 0
      ? `${winners.map((player) => player.name).join(', ')} · ${winners.length > 1 ? t().winners : t().winner}`
      : match.endReason === 'aborted'
        ? t().aborted
        : t().draw;
  const versus = match.teams.length === 2;
  // Two single players (not a bot fight): offer their head to head.
  const duel =
    versus && match.teams[0].length === 1 && match.teams[1].length === 1 && match.mode !== 'bot'
      ? [match.teams[0][0].name, match.teams[1][0].name]
      : null;
  return (
    <>
      <section className="match-head">
        <div className="tags">
          <Tag>
            <KitName kit={kit} id={match.kit} />
          </Tag>
          <Tag>{t().modes[match.mode] ?? match.mode}</Tag>
          {match.ranked && <Tag tone="gold">{t().ranked}</Tag>}
          {match.season && <Tag icon={Calendar}>{match.season.name}</Tag>}
        </div>
        <h1>{result}</h1>
        <div className="facts">
          <span className="meta">
            <Icon icon={Clock} size={13} />
            {duration(match.durationMs)}
          </span>
          <span className="meta">
            <Icon icon={MapPin} size={13} />
            {match.arena}
          </span>
          <span className="meta">
            <Icon icon={Flag} size={13} />
            {t().endReason(match.endReason)}
          </span>
          <span className="meta">
            <Icon icon={Calendar} size={13} />
            {date(match.endedAt)}
          </span>
          {duel && (
            <Link href={`/vs/${duel[0]}/${duel[1]}`} className="meta link">
              <Icon icon={ArrowLeftRight} size={13} />
              {t().headToHead}
            </Link>
          )}
        </div>
      </section>
      <div className={versus ? 'teams teams-versus' : 'teams'}>
        {match.teams.map((team, index) => [
          versus && index === 1 ? (
            <div key="versus" className="versus">
              {t().vs}
            </div>
          ) : null,
          <div key={index} className="team">
            {team.map((player) => (
              <PlayerCard key={player.uuid} player={player} />
            ))}
          </div>,
        ])}
      </div>
    </>
  );
}

function PlayerCard({ player }: { player: MatchPlayer }) {
  const combat = player.combat;
  const change = player.ratingBefore !== null && player.ratingAfter !== null ? player.ratingAfter - player.ratingBefore : null;
  const rows: [LucideIcon, string, string][] = [
    [Target, t().hits, String(combat.hits)],
    [Zap, t().combo, String(combat.longestCombo)],
    [Crosshair, t().crits, String(combat.criticalHits)],
    [Swords, t().dealt, `${number(combat.damageDealt, 1)} ❤`],
    [Shield, t().taken, `${number(combat.damageTaken, 1)} ❤`],
  ];
  if (combat.health !== null) rows.push([Heart, t().healthLeft, `${number(combat.health, 1)} ❤`]);
  if (combat.potionsThrown > 0) {
    rows.push([FlaskConical, t().potions, t().potionsDetail(combat.potionsThrown, combat.potionsMissed, combat.potionAccuracy)]);
  }
  if (combat.pearlsThrown > 0) rows.push([CircleDot, t().pearls, String(combat.pearlsThrown)]);
  if (combat.goldenApplesEaten > 0) rows.push([Apple, t().gapples, String(combat.goldenApplesEaten)]);
  if (combat.arrowsShot > 0) {
    rows.push([Target, t().arrows, t().arrowsDetail(combat.arrowsHit, combat.arrowsShot, combat.bowAccuracy)]);
  }
  return (
    <div className={player.winner ? 'panel player-card winner' : 'panel player-card'}>
      <div className="panel-head">
        <Link href={`/player/${player.name}`} className="player-link">
          <Avatar uuid={player.uuid} name={player.name} size={28} />
          <span>{player.name}</span>
        </Link>
        {player.winner && (
          <span className="panel-aside">
            <Tag tone="gold" icon={Crown}>
              {t().winner}
            </Tag>
          </span>
        )}
      </div>
      {change !== null && (
        <div className="rating-line">
          <span className="muted">{t().rating}</span>
          <span>{player.ratingBefore}</span>
          <span className="faint">→</span>
          <span className="rating">{player.ratingAfter}</span>
          <span className={change >= 0 ? 'change green' : 'change red'}>
            <Icon icon={change >= 0 ? TrendingUp : TrendingDown} size={12} />
            {signed(change)}
          </span>
        </div>
      )}
      <dl className="combat">
        {rows.map(([icon, label, value]) => (
          <div key={label} className="combat-row">
            <dt>
              <Icon icon={icon} size={13} />
              {label}
            </dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

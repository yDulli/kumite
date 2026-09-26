import type { CSSProperties } from 'react';
import { type Match as MatchData, type MatchPlayer, type ServerInfo, useApi } from '../api';
import { Avatar, KitName, Load, Pill } from '../components';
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
  return (
    <>
      <section className="match-head card" style={{ '--kit': kit?.color ?? '#E5484D' } as CSSProperties}>
        <div className="match-kit">
          <KitName kit={kit} id={match.kit} />
          <div className="match-pills">
            <Pill>{t().modes[match.mode] ?? match.mode}</Pill>
            {match.ranked && <Pill tone="gold">{t().ranked}</Pill>}
            {match.season && <Pill>{match.season.name}</Pill>}
          </div>
        </div>
        <h1 className={winners.length > 0 ? 'match-result gradient-text' : 'match-result'}>{result}</h1>
        <div className="match-facts">
          <span>
            {t().duration} <b>{duration(match.durationMs)}</b>
          </span>
          <span>
            {t().arena} <b>{match.arena}</b>
          </span>
          <span>{t().endReason(match.endReason)}</span>
          <span className="muted">{date(match.endedAt)}</span>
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
  const rows: [string, string][] = [
    [t().hits, String(combat.hits)],
    [t().combo, String(combat.longestCombo)],
    [t().crits, String(combat.criticalHits)],
    [t().dealt, `${number(combat.damageDealt, 1)} ❤`],
    [t().taken, `${number(combat.damageTaken, 1)} ❤`],
  ];
  if (combat.health !== null) rows.push([t().healthLeft, `${number(combat.health, 1)} ❤`]);
  if (combat.potionsThrown > 0) {
    rows.push([t().potions, t().potionsDetail(combat.potionsThrown, combat.potionsMissed, combat.potionAccuracy)]);
  }
  if (combat.pearlsThrown > 0) rows.push([t().pearls, String(combat.pearlsThrown)]);
  if (combat.goldenApplesEaten > 0) rows.push([t().gapples, String(combat.goldenApplesEaten)]);
  if (combat.arrowsShot > 0) rows.push([t().arrows, t().arrowsDetail(combat.arrowsHit, combat.arrowsShot, combat.bowAccuracy)]);
  return (
    <div className={player.winner ? 'player-card card winner' : 'player-card card'}>
      <div className="player-card-head">
        <Link href={`/player/${player.name}`} className="player-link">
          <Avatar uuid={player.uuid} name={player.name} size={56} ring={player.winner ? 'var(--gold)' : undefined} />
          <span className="player-card-name">{player.name}</span>
        </Link>
        {player.winner && <Pill tone="gold">{t().winner}</Pill>}
      </div>
      {change !== null && (
        <div className="rating-change">
          <span className="muted">{t().rating}</span>
          <b>{player.ratingBefore}</b>
          <span className="muted">→</span>
          <b>{player.ratingAfter}</b>
          <span className={change >= 0 ? 'green' : 'red'}>{signed(change)}</span>
        </div>
      )}
      <dl className="combat">
        {rows.map(([label, value]) => (
          <div key={label} className="combat-row">
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

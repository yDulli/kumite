import { Award, Calendar, Crown, Mountain, Swords, Trophy, Users } from 'lucide-react';
import { useEffect, useState } from 'react';
import { type EventDetail, type EventMatch, type PlayerRef, type ServerInfo, usePolling } from '../api';
import { KitName, Load, Panel, PlayerLink, Tag } from '../components';
import { date } from '../format';
import { t } from '../i18n';
import { Link } from '../router';

export function Event({ server, id }: { server: ServerInfo; id: string }) {
  // A running event changes every few seconds; a finished one never again.
  const [finished, setFinished] = useState(false);
  const loaded = usePolling<EventDetail>(`/api/events/${encodeURIComponent(id)}`, finished ? 0 : 3000);
  const status = loaded.state === 'ready' ? loaded.data.event.status : null;
  useEffect(() => {
    if (status === 'finished') setFinished(true);
  }, [status]);
  return (
    <Load loaded={loaded} missing={t().eventNotFound}>
      {(detail) => <EventPage server={server} detail={detail} />}
    </Load>
  );
}

function EventPage({ server, detail }: { server: ServerInfo; detail: EventDetail }) {
  const event = detail.event;
  const icon = event.type === 'koth' ? Mountain : event.type === 'sumo' ? Swords : Trophy;
  return (
    <>
      <section className="player-head">
        <span className="event-badge">
          <Award size={28} strokeWidth={1.5} aria-hidden />
        </span>
        <div>
          <h1>{t().eventTypes[event.type] ?? event.type}</h1>
          <div className="tags">
            <KitName kit={server.kits.find((kit) => kit.id === event.kit)} id={event.kit} />
            <Tag tone={event.status === 'running' ? 'green' : event.status === 'signup' ? 'gold' : undefined}>
              {t().eventStatus[event.status]}
            </Tag>
            <Tag icon={Users}>{t().playersCount(event.players)}</Tag>
            <Tag icon={Crown}>{event.host}</Tag>
            {(event.endedAt ?? event.startedAt) && <Tag icon={Calendar}>{date((event.endedAt ?? event.startedAt)!)}</Tag>}
          </div>
        </div>
      </section>
      {event.winner && (
        <div className="event-champion">
          <span className="event-champion-label">
            <Trophy size={14} strokeWidth={1.75} aria-hidden />
            {t().champion}
          </span>
          <PlayerLink uuid={event.winner.uuid} name={event.winner.name} size={32} />
        </div>
      )}
      {event.status === 'signup' && <p className="muted">{t().joinHint}</p>}
      {detail.rounds.length > 0 && (
        <Panel icon={icon} title={t().bracket}>
          <Bracket rounds={detail.rounds} />
        </Panel>
      )}
      {event.type === 'sumo' && event.status !== 'signup' && (
        <Panel icon={icon} title={t().fights} aside={detail.fights.length || undefined}>
          {detail.fights.length === 0 ? (
            <p className="panel-body muted">{t().noFights}</p>
          ) : (
            <div className="event-fights">
              {detail.fights.map((fight, index) => (
                <Fight key={index} number={index + 1} fight={fight} />
              ))}
            </div>
          )}
        </Panel>
      )}
      {event.type === 'koth' && detail.points.length > 0 && (
        <Panel icon={icon} title={t().hill} aside={detail.target ? t().pointsToWin(detail.target) : undefined}>
          <div className="event-points">
            {detail.points.map((score) => (
              <div key={score.player.uuid} className="event-score">
                <PlayerLink uuid={score.player.uuid} name={score.player.name} />
                <span className="event-bar">
                  <span style={{ width: `${Math.min(100, (100 * score.points) / (detail.target || 1))}%` }} />
                </span>
                <span className="num">{score.points}</span>
              </div>
            ))}
          </div>
        </Panel>
      )}
      <Panel icon={Users} title={t().players} aside={detail.players.length}>
        <div className="event-players">
          {detail.players.map((player) => (
            <PlayerLink key={player.uuid} uuid={player.uuid} name={player.name} size={20} />
          ))}
        </div>
      </Panel>
    </>
  );
}

/** Rounds side by side, first round left; scrolls sideways inside its panel on small screens. */
function Bracket({ rounds }: { rounds: EventMatch[][] }) {
  return (
    <div className="bracket">
      {rounds.map((round, index) => (
        <div key={index} className="bracket-round">
          <div className="bracket-title">{t().roundName(rounds.length - 1 - index)}</div>
          <div className="bracket-matches">
            {round.map((match, position) => (
              <Pairing key={position} match={match} />
            ))}
          </div>
        </div>
      ))}
    </div>
  );
}

function Pairing({ match }: { match: EventMatch }) {
  const content = (
    <>
      <Side player={match.first} match={match} />
      {match.bye ? <span className="bracket-side faint">{t().bye}</span> : <Side player={match.second} match={match} />}
      {match.running && <span className="bracket-live">{t().eventStatus.running}</span>}
      {/* Decided without a fight: the other one left. */}
      {match.winner && !match.matchId && !match.bye && <span className="bracket-note">{t().walkover}</span>}
    </>
  );
  const className = `bracket-match${match.running ? ' bracket-match-live' : ''}`;
  return match.matchId && !match.running ? (
    <Link href={`/match/${match.matchId}`} className={className}>
      {content}
    </Link>
  ) : (
    <div className={className}>{content}</div>
  );
}

function Side({ player, match }: { player: PlayerRef | null; match: EventMatch }) {
  if (!player) {
    return <span className="bracket-side faint">{t().open}</span>;
  }
  const state = !match.winner ? '' : match.winner.uuid === player.uuid ? ' bracket-winner' : ' bracket-loser';
  return <span className={`bracket-side${state}`}>{player.name}</span>;
}

function Fight({ number, fight }: { number: number; fight: EventMatch }) {
  const name = (player: PlayerRef | null) => {
    if (!player) return null;
    const state = !fight.winner ? '' : fight.winner.uuid === player.uuid ? 'bracket-winner' : 'bracket-loser';
    return <span className={state}>{player.name}</span>;
  };
  const content = (
    <>
      <span className="faint num">#{number}</span>
      {name(fight.first)}
      <span className="faint">{t().vs}</span>
      {name(fight.second)}
      {fight.running && <Tag tone="green">{t().eventStatus.running}</Tag>}
    </>
  );
  return fight.matchId && !fight.running ? (
    <Link href={`/match/${fight.matchId}`} className="event-fight">
      {content}
    </Link>
  ) : (
    <div className="event-fight">{content}</div>
  );
}

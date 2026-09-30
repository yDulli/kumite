import { Activity, Award, Eye, Hourglass, Swords, Users } from 'lucide-react';
import { type Events, type Live as LiveData, type LiveMatch, type ServerInfo, useNow, usePolling } from '../api';
import { Avatar, Icon, KitName, Load, PageHead, Panel, Tag } from '../components';
import { duration } from '../format';
import { t } from '../i18n';
import { Link } from '../router';
import { CurrentEvent } from './Events';

export function Live({ server }: { server: ServerInfo }) {
  const loaded = usePolling<LiveData>('/api/live', 5000);
  const events = usePolling<Events>('/api/events', 5000);
  const event = events.state === 'ready' ? events.data.current : null;
  const now = useNow();
  return (
    <Load loaded={loaded} missing={t().notFoundText}>
      {(live) => (
        <>
          <PageHead
            icon={Activity}
            title={t().live}
            aside={
              <div className="tags">
                <Tag icon={Users}>
                  {live.online}/{live.maxPlayers} {t().online}
                </Tag>
                <Tag icon={Swords}>{t().matchesLive(live.matches.length)}</Tag>
              </div>
            }
          />
          {event && (
            <Panel icon={Award} title={t().events}>
              <CurrentEvent server={server} event={event} />
            </Panel>
          )}
          <Panel icon={Swords} title={t().runningMatches} aside={live.matches.length}>
            {live.matches.length === 0 ? (
              <p className="panel-body muted">{t().noLiveMatches}</p>
            ) : (
              <div className="live-list">
                {live.matches.map((match, index) => (
                  <LiveRow key={index} server={server} match={match} now={now} />
                ))}
              </div>
            )}
          </Panel>
          <Panel icon={Hourglass} title={t().queues}>
            <table className="table">
              <thead>
                <tr>
                  <th>{t().kit}</th>
                  <th className="right">{t().unrankedKit}</th>
                  <th className="right">{t().rankedKit}</th>
                  <th className="right">2v2</th>
                </tr>
              </thead>
              <tbody>
                {live.queues.map((queue) => (
                  <tr key={queue.kit}>
                    <td>
                      <KitName kit={server.kits.find((kit) => kit.id === queue.kit)} id={queue.kit} />
                    </td>
                    <Waiting count={queue.unranked} />
                    <Waiting count={queue.ranked} />
                    <Waiting count={queue.duo} />
                  </tr>
                ))}
              </tbody>
            </table>
          </Panel>
        </>
      )}
    </Load>
  );
}

function Waiting({ count }: { count: number }) {
  return <td className={count > 0 ? 'right num' : 'right num faint'}>{count}</td>;
}

function LiveRow({ server, match, now }: { server: ServerInfo; match: LiveMatch; now: number }) {
  const kit = server.kits.find((entry) => entry.id === match.kit);
  return (
    <div className="live-row">
      <div className="live-kit">
        <KitName kit={kit} id={match.kit} />
        <div className="tags">
          <Tag>{t().modes[match.mode] ?? match.mode}</Tag>
          {match.ranked && <Tag tone="gold">{t().ranked}</Tag>}
        </div>
      </div>
      <div className="live-teams">
        {match.teams.map((team, index) => (
          <span key={index} className="live-team">
            {index > 0 && <span className="faint live-vs">{t().vs}</span>}
            {team.map((player) =>
              player.bot ? (
                <span key={player.uuid} className="player-link muted">
                  {player.name}
                </span>
              ) : (
                <Link key={player.uuid} href={`/player/${player.name}`} className="player-link">
                  <Avatar uuid={player.uuid} name={player.name} size={20} />
                  <span>{player.name}</span>
                </Link>
              ),
            )}
          </span>
        ))}
      </div>
      <div className="live-meta">
        <span className="rating">{match.score}</span>
        <span className="meta">
          <Icon icon={Hourglass} size={12} />
          {duration(now - match.startedAt)}
        </span>
        <span className="meta">
          <Icon icon={Eye} size={12} />
          {match.spectators}
        </span>
      </div>
    </div>
  );
}

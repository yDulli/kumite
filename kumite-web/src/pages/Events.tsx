import { Award, Crown, Hourglass, Users } from 'lucide-react';
import { type EventSummary, type Events as EventsData, type ServerInfo, usePolling } from '../api';
import { Icon, KitName, Load, PageHead, Panel, PlayerLink, Tag } from '../components';
import { ago } from '../format';
import { t } from '../i18n';
import { Link } from '../router';

export function Events({ server }: { server: ServerInfo }) {
  const loaded = usePolling<EventsData>('/api/events', 5000);
  return (
    <Load loaded={loaded} missing={t().notFoundText}>
      {(events) => (
        <>
          <PageHead icon={Award} title={t().events} />
          {events.current && (
            <Panel icon={Hourglass} title={t().currentEvent}>
              <CurrentEvent server={server} event={events.current} />
            </Panel>
          )}
          <Panel icon={Award} title={t().recentEvents} aside={events.recent.length || undefined}>
            {events.recent.length === 0 ? (
              <p className="panel-body muted">{t().noEvents}</p>
            ) : (
              <table className="table">
                <thead>
                  <tr>
                    <th>{t().eventColumn}</th>
                    <th>{t().kit}</th>
                    <th>{t().champion}</th>
                    <th className="right optional">{t().players}</th>
                    <th className="right optional">{t().when}</th>
                  </tr>
                </thead>
                <tbody>
                  {events.recent.map((event) => (
                    <tr key={event.id}>
                      <td>
                        <Link href={`/event/${event.id}`} className="event-link">
                          {t().eventTypes[event.type] ?? event.type}
                        </Link>
                      </td>
                      <td>
                        <KitName kit={server.kits.find((kit) => kit.id === event.kit)} id={event.kit} />
                      </td>
                      <td>{event.winner ? <PlayerLink uuid={event.winner.uuid} name={event.winner.name} /> : <span className="faint">–</span>}</td>
                      <td className="right num optional">{event.players}</td>
                      <td className="right optional">
                        <span className="meta">{event.endedAt ? ago(event.endedAt) : '–'}</span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </Panel>
        </>
      )}
    </Load>
  );
}

/** The running event in one row: what, which kit, how far, and where to follow it. */
export function CurrentEvent({ server, event }: { server: ServerInfo; event: EventSummary }) {
  return (
    <Link href={`/event/${event.id}`} className="event-now">
      <span className="event-now-title">{t().eventTypes[event.type] ?? event.type}</span>
      <KitName kit={server.kits.find((kit) => kit.id === event.kit)} id={event.kit} />
      <span className="tags">
        <Tag tone={event.status === 'running' ? 'green' : 'gold'}>{t().eventStatus[event.status]}</Tag>
        <Tag icon={Users}>
          {event.status === 'running' ? `${t().left(event.left)} / ${event.players}` : t().playersCount(event.players)}
        </Tag>
        <Tag icon={Crown}>{event.host}</Tag>
      </span>
      {event.status === 'signup' && (
        <span className="meta">
          <Icon icon={Hourglass} size={12} />
          {t().joinHint}
        </span>
      )}
    </Link>
  );
}

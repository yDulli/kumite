import { ArrowLeftRight, Clock, Swords } from 'lucide-react';
import { type ServerInfo, type Versus as VersusData, useApi } from '../api';
import { Avatar, Icon, KitName, Load, Panel, Tag } from '../components';
import { ago, duration } from '../format';
import { t } from '../i18n';
import { Link } from '../router';

export function Versus({ server, first, second }: { server: ServerInfo; first: string; second: string }) {
  const loaded = useApi<VersusData>(`/api/versus/${encodeURIComponent(first)}/${encodeURIComponent(second)}`);
  return (
    <Load loaded={loaded} missing={t().playerNotFound}>
      {(versus) => <VersusPage server={server} versus={versus} />}
    </Load>
  );
}

function VersusPage({ server, versus }: { server: ServerInfo; versus: VersusData }) {
  const leader = versus.firstWins === versus.secondWins ? null : versus.firstWins > versus.secondWins ? 'first' : 'second';
  return (
    <>
      <section className="versus-head">
        <Link href={`/player/${versus.first.name}`} className={leader === 'first' ? 'versus-side leads' : 'versus-side'}>
          <Avatar uuid={versus.first.uuid} name={versus.first.name} size={56} />
          <span>{versus.first.name}</span>
        </Link>
        <div className="versus-score">
          <span className="versus-record">
            <span className={leader === 'first' ? 'gold' : undefined}>{versus.firstWins}</span>
            <span className="faint">–</span>
            <span className={leader === 'second' ? 'gold' : undefined}>{versus.secondWins}</span>
          </span>
          <span className="meta">
            {t().draws}: {versus.draws}
          </span>
        </div>
        <Link
          href={`/player/${versus.second.name}`}
          className={leader === 'second' ? 'versus-side versus-right leads' : 'versus-side versus-right'}
        >
          <span>{versus.second.name}</span>
          <Avatar uuid={versus.second.uuid} name={versus.second.name} size={56} />
        </Link>
      </section>
      <Panel icon={ArrowLeftRight} title={t().headToHead} aside={versus.matches.length || undefined}>
        {versus.matches.length === 0 ? (
          <p className="panel-body muted">{t().noDuels}</p>
        ) : (
          <div className="history">
            {versus.matches.map((match) => {
              const kit = server.kits.find((entry) => entry.id === match.kit);
              return (
                <Link key={match.matchId} href={`/match/${match.matchId}`} className="history-row">
                  <span className={`result result-${match.result}`}>{t().results[match.result] ?? match.result}</span>
                  <span className="history-kit">
                    <KitName kit={kit} id={match.kit} />
                    <span className="meta faint mobile-only">
                      {duration(match.durationMs)} · {ago(match.endedAt)}
                    </span>
                  </span>
                  <span className="meta optional-cell">{t().modes[match.mode] ?? match.mode}</span>
                  <span className="history-change">
                    {match.ranked ? <Tag tone="gold">{t().ranked}</Tag> : <Icon icon={Swords} size={12} />}
                  </span>
                  <span className="cell-stack optional-cell">
                    <span className="meta">
                      <Icon icon={Clock} size={12} />
                      {duration(match.durationMs)}
                    </span>
                    <span className="meta faint">{ago(match.endedAt)}</span>
                  </span>
                </Link>
              );
            })}
          </div>
        )}
      </Panel>
    </>
  );
}

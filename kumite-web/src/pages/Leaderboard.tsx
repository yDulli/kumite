import { ListOrdered, Trophy, Users } from 'lucide-react';
import type { CSSProperties } from 'react';
import { type Leaderboard as Board, mainRankedKit, type ServerInfo, useApi } from '../api';
import { BeltTag, Load, Message, PageHead, Panel, PlayerLink } from '../components';
import { t } from '../i18n';
import { Link, navigate } from '../router';

export function Leaderboard({ server, kit, season }: { server: ServerInfo; kit: string | null; season: number | null }) {
  const ranked = server.kits.filter((entry) => entry.ranked);
  const selected = ranked.find((entry) => entry.id === kit) ?? mainRankedKit(server);
  const seasonId = season ?? server.currentSeason;
  const loaded = useApi<Board>(
    selected && seasonId !== null ? `/api/leaderboards/${selected.id}${season !== null ? `?season=${season}` : ''}` : null,
  );
  if (!selected || seasonId === null) {
    return <Message title={t().leaderboards} text={t().noSeason} />;
  }
  const query = season !== null ? `?season=${season}` : '';
  const seasons =
    server.seasons.length > 1 ? (
      <select
        className="season-select"
        value={seasonId}
        aria-label={t().season}
        onChange={(event) => navigate(`/leaderboard/${selected.id}?season=${event.target.value}`)}
      >
        {[...server.seasons].reverse().map((entry) => (
          <option key={entry.id} value={entry.id}>
            {entry.name}
          </option>
        ))}
      </select>
    ) : undefined;
  return (
    <>
      <PageHead icon={Trophy} title={t().leaderboards} aside={seasons} />
      <nav className="segmented" aria-label={t().kits}>
        {ranked.map((entry) => (
          <Link
            key={entry.id}
            href={`/leaderboard/${entry.id}${query}`}
            className={entry.id === selected.id ? 'segment segment-active' : 'segment'}
            style={{ '--swatch': entry.color ?? '#8b8d94' } as CSSProperties}
          >
            <span className="swatch" />
            {entry.name}
          </Link>
        ))}
      </nav>
      <Load loaded={loaded} missing={t().notFoundText}>
        {(board) => (
          <Panel
            icon={ListOrdered}
            title={`${selected.name} · ${board.season.name}`}
            aside={
              <span className="meta">
                <Users size={12} strokeWidth={1.75} aria-hidden="true" />
                {board.placed}
              </span>
            }
          >
            {board.entries.length === 0 ? (
              <p className="panel-body muted">{t().emptyLeaderboard}</p>
            ) : (
              <table className="table">
                <thead>
                  <tr>
                    <th>#</th>
                    <th>{t().player}</th>
                    <th className="optional">{t().beltColumn}</th>
                    <th className="right optional">{t().record}</th>
                    <th className="right">{t().rating}</th>
                  </tr>
                </thead>
                <tbody>
                  {board.entries.map((row) => (
                    <tr key={row.uuid}>
                      <td>
                        <span className={`position position-${row.position}`}>{row.position}</span>
                      </td>
                      <td>
                        <PlayerLink uuid={row.uuid} name={row.name} />
                      </td>
                      <td className="optional">{row.belt && <BeltTag belt={row.belt} dan={row.dan} />}</td>
                      <td className="right num optional">
                        <span className="green">{row.wins}</span>
                        <span className="faint">–</span>
                        <span className="red">{row.losses}</span>
                      </td>
                      <td className="right">
                        <span className="rating-cell">
                          {row.belt && (
                            <span
                              className="swatch"
                              title={t().belt(row.belt.name)}
                              style={{ '--swatch': row.belt.color } as CSSProperties}
                            />
                          )}
                          <span className="rating">{row.rating}</span>
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </Panel>
        )}
      </Load>
    </>
  );
}

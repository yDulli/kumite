import type { CSSProperties } from 'react';
import { type Leaderboard as Board, mainRankedKit, type ServerInfo, useApi } from '../api';
import { Avatar, BeltBadge, Load, Message } from '../components';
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
  return (
    <>
      <div className="board-head">
        <h1 className="page-title">{t().leaderboards}</h1>
        {server.seasons.length > 1 && (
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
        )}
      </div>
      <nav className="tabs" aria-label={t().kits}>
        {ranked.map((entry) => (
          <Link
            key={entry.id}
            href={`/leaderboard/${entry.id}${query}`}
            className={entry.id === selected.id ? 'tab tab-active' : 'tab'}
            style={{ '--kit': entry.color ?? '#E5484D' } as CSSProperties}
          >
            {entry.name}
          </Link>
        ))}
      </nav>
      <Load loaded={loaded} missing={t().notFoundText}>
        {(board) => (
          <div className="board card" style={{ '--kit': selected.color ?? '#E5484D' } as CSSProperties}>
            <div className="board-meta muted">
              {board.season.name} · {t().placed(board.placed)}
            </div>
            {board.entries.length === 0 ? (
              <p className="muted board-empty">{t().emptyLeaderboard}</p>
            ) : (
              <ol className="board-list">
                {board.entries.map((row) => (
                  <li key={row.uuid} className={`board-row place-${row.position <= 3 ? row.position : 'rest'}`}>
                    <span className="board-position">{row.position}</span>
                    <Link href={`/player/${row.name}`} className="player-link board-player">
                      <Avatar uuid={row.uuid} name={row.name} size={40} />
                      <span className="board-name">{row.name}</span>
                    </Link>
                    <span className="board-belt">{row.belt && <BeltBadge belt={row.belt} dan={row.dan} />}</span>
                    <span className="board-record muted">
                      {row.wins}–{row.losses}
                    </span>
                    <span className="board-rating">{row.rating}</span>
                  </li>
                ))}
              </ol>
            )}
          </div>
        )}
      </Load>
    </>
  );
}

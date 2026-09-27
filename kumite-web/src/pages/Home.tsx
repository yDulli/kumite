import { Activity, Calendar, ChevronRight, Layers, Users } from 'lucide-react';
import { type Live, type ServerInfo, usePolling } from '../api';
import { Icon, KitName, Panel, Search, Tag } from '../components';
import { t } from '../i18n';
import { Link } from '../router';

export function Home({ server }: { server: ServerInfo }) {
  const season = server.seasons.find((entry) => entry.id === server.currentSeason);
  const live = usePolling<Live>('/api/live', 15000);
  return (
    <>
      <section className="intro">
        <h1>{server.name}</h1>
        <p className="muted">{t().tagline}</p>
        <div className="tags">
          <Tag icon={Calendar}>{season ? season.name : t().noSeason}</Tag>
          {live.state === 'ready' && (
            <Link href="/live" className="tag tag-link">
              <Icon icon={Activity} size={12} />
              {t().matchesLive(live.data.matches.length)} · {live.data.online} {t().online}
            </Link>
          )}
        </div>
        <Search big />
      </section>
      <Panel icon={Layers} title={t().kits} aside={server.kits.length}>
        <div className="kit-list">
          {server.kits.map((kit) => {
            const content = (
              <>
                <KitName kit={kit} id={kit.id} />
                <span className="kit-row-meta">
                  {kit.ranked ? (
                    <>
                      {kit.placed > 0 && (
                        <span className="meta">
                          <Icon icon={Users} size={12} />
                          {kit.placed}
                        </span>
                      )}
                      <Tag>{t().rankedKit}</Tag>
                      <Icon icon={ChevronRight} />
                    </>
                  ) : (
                    <span className="faint">{t().unrankedKit}</span>
                  )}
                </span>
              </>
            );
            return kit.ranked ? (
              <Link key={kit.id} href={`/leaderboard/${kit.id}`} className="kit-row">
                {content}
              </Link>
            ) : (
              <div key={kit.id} className="kit-row">
                {content}
              </div>
            );
          })}
        </div>
      </Panel>
    </>
  );
}

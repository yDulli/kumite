import { Shield } from 'lucide-react';
import { type Clans as ClansData, useApi } from '../api';
import { Load, PageHead, Panel } from '../components';
import { t } from '../i18n';
import { Link } from '../router';

/** The clan ranking: rating from clan wars, strength from the members' ratings. */
export function Clans() {
  const loaded = useApi<ClansData>('/api/clans');
  return (
    <>
      <PageHead icon={Shield} title={t().clans} />
      <Load loaded={loaded} missing={t().noClans}>
        {(data) => (
          <Panel icon={Shield} title={t().clans} aside={data.clans.length}>
            {data.clans.length === 0 ? (
              <p className="panel-body muted">{t().noClans}</p>
            ) : (
              <table className="table">
                <thead>
                  <tr>
                    <th>#</th>
                    <th>{t().clan}</th>
                    <th className="right optional">{t().members}</th>
                    <th className="right optional" title={t().strengthHint}>
                      {t().strength}
                    </th>
                    <th className="right optional">{t().warRecord}</th>
                    <th className="right">{t().rating}</th>
                  </tr>
                </thead>
                <tbody>
                  {data.clans.map((clan) => (
                    <tr key={clan.tag}>
                      <td>
                        <span className={`position position-${clan.rank}`}>{clan.rank}</span>
                      </td>
                      <td>
                        <Link href={`/clan/${clan.tag}`} className="clan-link">
                          <span className="clan-tag" style={clan.color ? { color: clan.color } : undefined}>
                            {clan.tag}
                          </span>
                          <span>{clan.name}</span>
                        </Link>
                      </td>
                      <td className="right num optional">{clan.members}</td>
                      <td className="right num optional">{clan.strength ?? '–'}</td>
                      <td className="right num optional">
                        <span className="green">{clan.wins}</span>
                        <span className="faint">–</span>
                        <span className="red">{clan.losses}</span>
                        <span className="faint">–</span>
                        <span>{clan.draws}</span>
                      </td>
                      <td className="right">
                        <span className="rating">{clan.rating}</span>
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

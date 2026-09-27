import { Calendar, Crown, Hash, Shield, Swords, TrendingDown, TrendingUp, Trophy, Users } from 'lucide-react';
import { type ClanDetail, type ClanWar, type ServerInfo, useApi } from '../api';
import { Icon, KitName, Load, Panel, PlayerLink, Stat, Tag } from '../components';
import { ago, day, signed } from '../format';
import { t } from '../i18n';
import { Link } from '../router';

export function Clan({ server, tag }: { server: ServerInfo; tag: string }) {
  const loaded = useApi<ClanDetail>(`/api/clans/${encodeURIComponent(tag)}`);
  return (
    <Load loaded={loaded} missing={t().clanNotFound}>
      {(detail) => <ClanPage server={server} detail={detail} />}
    </Load>
  );
}

function ClanPage({ server, detail }: { server: ServerInfo; detail: ClanDetail }) {
  const clan = detail.clan;
  return (
    <>
      <section className="player-head">
        <span className="clan-badge" style={clan.color ? { color: clan.color } : undefined}>
          {clan.tag}
        </span>
        <div>
          <h1>{clan.name}</h1>
          <div className="tags">
            <Tag icon={Hash}>{t().rank(clan.rank)}</Tag>
            <Tag icon={Crown}>{clan.leader.name}</Tag>
            <Tag icon={Calendar}>
              {t().since} {day(clan.createdAt)}
            </Tag>
          </div>
        </div>
      </section>
      <div className="stats">
        <Stat icon={Trophy} label={t().rating} value={clan.rating} />
        <Stat icon={Users} label={t().members} value={clan.members} />
        <Stat icon={Shield} label={t().strength} value={clan.strength ?? '–'} />
        <Stat icon={Swords} label={t().wars} value={clan.wars} />
        <Stat icon={TrendingUp} label={t().wins} value={clan.wins} tone="green" />
        <Stat icon={TrendingDown} label={t().losses} value={clan.losses} tone="red" />
      </div>
      <Panel icon={Users} title={t().members} aside={detail.members.length}>
        <table className="table">
          <thead>
            <tr>
              <th>{t().player}</th>
              <th>{t().role}</th>
              <th className="right optional">{t().since}</th>
            </tr>
          </thead>
          <tbody>
            {detail.members.map((member) => (
              <tr key={member.uuid}>
                <td>
                  <PlayerLink uuid={member.uuid} name={member.name} />
                </td>
                <td>{member.role === 'member' ? t().roles.member : <Tag tone={member.role === 'leader' ? 'gold' : undefined}>{t().roles[member.role]}</Tag>}</td>
                <td className="right optional">
                  <span className="meta">{day(member.joinedAt)}</span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </Panel>
      <Panel icon={Swords} title={t().wars} aside={detail.wars.length || undefined}>
        {detail.wars.length === 0 ? (
          <p className="panel-body muted">{t().noWars}</p>
        ) : (
          <div className="wars">
            {detail.wars.map((war) => (
              <WarRow key={war.id} server={server} war={war} />
            ))}
          </div>
        )}
      </Panel>
    </>
  );
}

function WarRow({ server, war }: { server: ServerInfo; war: ClanWar }) {
  const kit = server.kits.find((entry) => entry.id === war.kit);
  return (
    <div className="war">
      <div className="war-head">
        <span className={`result result-${war.result}`}>{t().results[war.result] ?? war.result}</span>
        <Link href={`/clan/${war.opponent.tag}`} className="clan-link">
          <span className="clan-tag">{war.opponent.tag}</span>
          <span className="optional-cell">{war.opponent.name}</span>
        </Link>
        <span className="war-score num">
          {war.points}
          <span className="faint">–</span>
          {war.opponentPoints}
        </span>
        <KitName kit={kit} id={war.kit} />
        <span className={war.ratingChange >= 0 ? 'change green' : 'change red'}>
          <Icon icon={war.ratingChange >= 0 ? TrendingUp : TrendingDown} size={12} />
          {signed(war.ratingChange)}
        </span>
        <span className="meta faint">{ago(war.endedAt)}</span>
      </div>
      <div className="war-duels">
        {war.duels.map((duel, index) => {
          const content = (
            <>
              <span className={`result result-${duel.result}`}>{t().results[duel.result] ?? duel.result}</span>
              <span>{duel.player.name}</span>
              <span className="faint">vs</span>
              <span>{duel.opponent.name}</span>
            </>
          );
          return duel.matchId ? (
            <Link key={duel.matchId} href={`/match/${duel.matchId}`} className="war-duel">
              {content}
            </Link>
          ) : (
            <span key={index} className="war-duel">
              {content}
            </span>
          );
        })}
      </div>
    </div>
  );
}

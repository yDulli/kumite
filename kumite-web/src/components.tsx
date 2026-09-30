import type { LucideIcon } from 'lucide-react';
import { Activity, Award, Search as SearchIcon, SearchX, Shield, Trophy } from 'lucide-react';
import { type CSSProperties, type FormEvent, type ReactNode, useState } from 'react';
import { avatar, type BeltInfo, type KitInfo, type Loaded, mainRankedKit, type ServerInfo } from './api';
import { t } from './i18n';
import { Link, navigate } from './router';

/** A small line icon next to a label. */
export function Icon({ icon: Glyph, size = 14 }: { icon: LucideIcon; size?: number }) {
  return <Glyph className="icon" size={size} strokeWidth={1.75} aria-hidden="true" />;
}

export function Logo() {
  return (
    <svg className="logo-mark" viewBox="0 0 64 64" aria-hidden="true">
      <rect width="64" height="64" rx="8" fill="#e5484d" />
      <path d="M20 14h7v15l13-15h9L35 30l15 20h-9L30 35l-3 3v12h-7z" fill="#0e0f11" />
    </svg>
  );
}

export function Search({ big }: { big?: boolean }) {
  const [name, setName] = useState('');
  const submit = (event: FormEvent) => {
    event.preventDefault();
    const clean = name.trim();
    if (/^[A-Za-z0-9_]{1,16}$/.test(clean)) {
      navigate(`/player/${clean}`);
      setName('');
    }
  };
  return (
    <form className={big ? 'search search-big' : 'search'} onSubmit={submit} role="search">
      <Icon icon={SearchIcon} />
      <input
        value={name}
        onChange={(event) => setName(event.target.value)}
        placeholder={t().searchPlaceholder}
        aria-label={t().search}
        maxLength={16}
        autoComplete="off"
        spellCheck={false}
      />
    </form>
  );
}

export function Header({ server }: { server: ServerInfo | null }) {
  const leaderboard = server ? mainRankedKit(server) : undefined;
  return (
    <header className="header">
      <div className="container header-row">
        <Link href="/" className="brand">
          <Logo />
          <span className="brand-word">KUMITE</span>
          {server && server.name.toLowerCase() !== 'kumite' && <span className="brand-server">{server.name}</span>}
        </Link>
        <nav className="nav">
          <Link href="/live" className="nav-link" aria-label={t().live}>
            <Icon icon={Activity} size={15} />
            <span className="nav-label">{t().live}</span>
          </Link>
          <Link href="/events" className="nav-link" aria-label={t().events}>
            <Icon icon={Award} size={15} />
            <span className="nav-label">{t().events}</span>
          </Link>
          <Link href="/clans" className="nav-link" aria-label={t().clans}>
            <Icon icon={Shield} size={15} />
            <span className="nav-label">{t().clans}</span>
          </Link>
          {leaderboard && (
            <Link href={`/leaderboard/${leaderboard.id}`} className="nav-link" aria-label={t().leaderboards}>
              <Icon icon={Trophy} size={15} />
              <span className="nav-label">{t().leaderboards}</span>
            </Link>
          )}
          <Search />
        </nav>
      </div>
    </header>
  );
}

export function Avatar({ uuid, name, size = 32, ring }: { uuid: string; name: string; size?: number; ring?: string }) {
  const style: CSSProperties = { width: size, height: size, ...(ring ? { outline: `2px solid ${ring}`, outlineOffset: 2 } : {}) };
  return <img className="avatar" src={avatar(uuid)} alt={name} width={size} height={size} style={style} loading="lazy" />;
}

export function PlayerLink({ uuid, name, size = 24 }: { uuid: string; name: string; size?: number }) {
  return (
    <Link href={`/player/${name}`} className="player-link">
      <Avatar uuid={uuid} name={name} size={size} />
      <span>{name}</span>
    </Link>
  );
}

export function Tag({ children, tone, icon }: { children: ReactNode; tone?: 'gold' | 'green' | 'red'; icon?: LucideIcon }) {
  return (
    <span className={tone ? `tag tag-${tone}` : 'tag'}>
      {icon && <Icon icon={icon} size={12} />}
      {children}
    </span>
  );
}

export function BeltTag({ belt, dan }: { belt: BeltInfo; dan?: number | null }) {
  return (
    <span className="tag belt">
      <span className="swatch" style={{ '--swatch': belt.color } as CSSProperties} />
      {t().belt(belt.name)}
      {dan ? <span className="dan">· {t().dan(dan)}</span> : null}
    </span>
  );
}

export function KitName({ kit, id }: { kit: KitInfo | undefined; id: string }) {
  return (
    <span className="kit-name">
      <span className="swatch" style={{ '--swatch': kit?.color ?? '#8b8d94' } as CSSProperties} />
      {kit?.name ?? id}
    </span>
  );
}

export function Stat({ icon, label, value, tone }: { icon: LucideIcon; label: string; value: ReactNode; tone?: string }) {
  return (
    <div className="stat">
      <div className="stat-label">
        <Icon icon={icon} size={13} />
        {label}
      </div>
      <div className={tone ? `stat-value ${tone}` : 'stat-value'}>{value}</div>
    </div>
  );
}

export function Panel({ icon, title, aside, children, className }: {
  icon: LucideIcon;
  title: string;
  aside?: ReactNode;
  children: ReactNode;
  className?: string;
}) {
  return (
    <section className={className ? `panel ${className}` : 'panel'}>
      <div className="panel-head">
        <Icon icon={icon} />
        <h2 className="panel-title">{title}</h2>
        {aside !== undefined && <span className="panel-aside">{aside}</span>}
      </div>
      {children}
    </section>
  );
}

export function PageHead({ icon, title, aside }: { icon: LucideIcon; title: string; aside?: ReactNode }) {
  return (
    <div className="page-head">
      <Icon icon={icon} size={20} />
      <h1>{title}</h1>
      {aside && <div className="page-head-aside">{aside}</div>}
    </div>
  );
}

export function Skeleton({ lines = 3 }: { lines?: number }) {
  return (
    <div className="skeleton" aria-busy="true" aria-label={t().loading}>
      {Array.from({ length: lines }, (_, i) => (
        <div key={i} className="skeleton-line" style={{ width: `${90 - i * 14}%` }} />
      ))}
    </div>
  );
}

export function Message({ title, text, action = true }: { title: string; text: string; action?: boolean }) {
  return (
    <div className="panel message">
      <Icon icon={SearchX} size={20} />
      <h1>{title}</h1>
      <p>{text}</p>
      {action && (
        <Link href="/" className="button">
          {t().backHome}
        </Link>
      )}
    </div>
  );
}

/** Loading, missing and failed states around a page's content. */
export function Load<T>({ loaded, missing, children }: { loaded: Loaded<T>; missing: string; children: (data: T) => ReactNode }) {
  switch (loaded.state) {
    case 'loading':
      return (
        <div className="panel">
          <Skeleton lines={4} />
        </div>
      );
    case 'missing':
      return <Message title={t().notFoundTitle} text={missing} />;
    case 'error':
      return <Message title={t().errorTitle} text={t().errorText} />;
    case 'ready':
      return <>{children(loaded.data)}</>;
  }
}

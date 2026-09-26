import { type CSSProperties, type FormEvent, type ReactNode, useState } from 'react';
import { avatar, type BeltInfo, type KitInfo, type Loaded, mainRankedKit, type ServerInfo } from './api';
import { t } from './i18n';
import { Link, navigate } from './router';

export function Logo() {
  return (
    <svg className="logo-mark" viewBox="0 0 64 64" aria-hidden="true">
      <defs>
        <linearGradient id="kumite-mark" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#ff6b6b" />
          <stop offset="1" stopColor="#f5c542" />
        </linearGradient>
      </defs>
      <rect width="64" height="64" rx="14" fill="#18191d" />
      <path d="M20 14h7v15l13-15h9L35 30l15 20h-9L30 35l-3 3v12h-7z" fill="url(#kumite-mark)" />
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
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path d="M10.5 3a7.5 7.5 0 0 1 5.9 12.1l4.8 4.8-1.4 1.4-4.8-4.8A7.5 7.5 0 1 1 10.5 3zm0 2a5.5 5.5 0 1 0 0 11 5.5 5.5 0 0 0 0-11z" />
      </svg>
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
  const firstRanked = server ? mainRankedKit(server) : undefined;
  return (
    <header className="header">
      <div className="container header-row">
        <Link href="/" className="brand">
          <Logo />
          <span className="brand-word">Kumite</span>
          {server && server.name.toLowerCase() !== 'kumite' && <span className="brand-server">{server.name}</span>}
        </Link>
        <nav className="nav">
          {firstRanked && (
            <Link href={`/leaderboard/${firstRanked.id}`} className="nav-link">
              {t().leaderboards}
            </Link>
          )}
          <Search />
        </nav>
      </div>
    </header>
  );
}

export function Avatar({ uuid, name, size = 48, ring }: { uuid: string; name: string; size?: number; ring?: string }) {
  const style: CSSProperties = { width: size, height: size, ...(ring ? { boxShadow: `0 0 0 2px ${ring}` } : {}) };
  return <img className="avatar" src={avatar(uuid)} alt={name} width={size} height={size} style={style} loading="lazy" />;
}

export function PlayerLink({ uuid, name, size = 36 }: { uuid: string; name: string; size?: number }) {
  return (
    <Link href={`/player/${name}`} className="player-link">
      <Avatar uuid={uuid} name={name} size={size} />
      <span>{name}</span>
    </Link>
  );
}

export function BeltBadge({ belt, dan }: { belt: BeltInfo; dan?: number | null }) {
  return (
    <span className="belt" style={{ '--belt': belt.color } as CSSProperties}>
      <span className="belt-dot" />
      {t().belt(belt.name)}
      {dan ? <span className="dan">{t().dan(dan)}</span> : null}
    </span>
  );
}

export function KitName({ kit, id }: { kit: KitInfo | undefined; id: string }) {
  return (
    <span className="kit-name" style={{ '--kit': kit?.color ?? '#E5484D' } as CSSProperties}>
      {kit?.name ?? id}
    </span>
  );
}

export function Stat({ label, value, hint, tone }: { label: string; value: ReactNode; hint?: ReactNode; tone?: string }) {
  return (
    <div className="stat">
      <div className="stat-value" style={tone ? { color: tone } : undefined}>
        {value}
      </div>
      <div className="stat-label">{label}</div>
      {hint ? <div className="stat-hint">{hint}</div> : null}
    </div>
  );
}

export function Section({ title, children, aside }: { title: string; children: ReactNode; aside?: ReactNode }) {
  return (
    <section className="section">
      <div className="section-head">
        <h2 className="section-title">{title}</h2>
        {aside}
      </div>
      {children}
    </section>
  );
}

export function Pill({ children, tone }: { children: ReactNode; tone?: 'gold' | 'red' | 'muted' | 'green' }) {
  return <span className={`pill pill-${tone ?? 'muted'}`}>{children}</span>;
}

export function Skeleton({ lines = 3 }: { lines?: number }) {
  return (
    <div className="skeleton" aria-busy="true" aria-label={t().loading}>
      {Array.from({ length: lines }, (_, i) => (
        <div key={i} className="skeleton-line" style={{ width: `${90 - i * 12}%` }} />
      ))}
    </div>
  );
}

export function Message({ title, text, action = true }: { title: string; text: string; action?: boolean }) {
  return (
    <div className="message card">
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
        <div className="card">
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

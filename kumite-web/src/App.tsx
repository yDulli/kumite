import { useEffect } from 'react';
import { type ServerInfo, useApi } from './api';
import { Header, Load, Message } from './components';
import { setLanguage, t } from './i18n';
import { Clan } from './pages/Clan';
import { Clans } from './pages/Clans';
import { Event } from './pages/Event';
import { Events } from './pages/Events';
import { Home } from './pages/Home';
import { Leaderboard } from './pages/Leaderboard';
import { Live } from './pages/Live';
import { Match } from './pages/Match';
import { Player } from './pages/Player';
import { Versus } from './pages/Versus';
import { type Route, useRoute } from './router';

export function App() {
  const route = useRoute();
  const server = useApi<ServerInfo>('/api/server');
  const info = server.state === 'ready' ? server.data : null;
  if (info) {
    setLanguage(info.language);
  }
  useEffect(() => {
    if (info) {
      document.documentElement.lang = info.language;
      document.title = title(route, info);
    }
  }, [route, info]);
  return (
    <>
      <Header server={info} />
      <main className="container main">
        <Load loaded={server} missing={t().errorText}>
          {(data) => <Page route={route} server={data} />}
        </Load>
      </main>
      <footer className="footer container">
        <span className="footer-brand">KUMITE</span>
        <span className="muted">{t().tagline}</span>
      </footer>
    </>
  );
}

function Page({ route, server }: { route: Route; server: ServerInfo }) {
  switch (route.page) {
    case 'home':
      return <Home server={server} />;
    case 'player':
      return <Player key={route.name} server={server} name={route.name} />;
    case 'match':
      return <Match key={route.id} server={server} id={route.id} />;
    case 'leaderboard':
      return <Leaderboard server={server} kit={route.kit} season={route.season} />;
    case 'live':
      return <Live server={server} />;
    case 'versus':
      return <Versus key={`${route.first}/${route.second}`} server={server} first={route.first} second={route.second} />;
    case 'clans':
      return <Clans />;
    case 'clan':
      return <Clan key={route.tag} server={server} tag={route.tag} />;
    case 'events':
      return <Events server={server} />;
    case 'event':
      return <Event key={route.id} server={server} id={route.id} />;
    case 'missing':
      return <Message title={t().notFoundTitle} text={t().notFoundText} />;
  }
}

function title(route: Route, server: ServerInfo): string {
  switch (route.page) {
    case 'player':
      return `${route.name} · ${server.name}`;
    case 'match':
      return `Match · ${server.name}`;
    case 'leaderboard': {
      const kit = server.kits.find((entry) => entry.id === route.kit);
      return `${kit ? `${kit.name} · ` : ''}${t().leaderboards} · ${server.name}`;
    }
    case 'live':
      return `${t().live} · ${server.name}`;
    case 'versus':
      return `${route.first} vs ${route.second} · ${server.name}`;
    case 'clans':
      return `${t().clans} · ${server.name}`;
    case 'clan':
      return `[${route.tag}] · ${server.name}`;
    case 'events':
    case 'event':
      return `${t().events} · ${server.name}`;
    case 'missing':
      return `${t().notFoundTitle} · ${server.name}`;
    default:
      return server.name;
  }
}

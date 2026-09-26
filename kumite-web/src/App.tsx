import { useEffect } from 'react';
import { type ServerInfo, useApi } from './api';
import { Header, Load, Message } from './components';
import { setLanguage, t } from './i18n';
import { Home } from './pages/Home';
import { Leaderboard } from './pages/Leaderboard';
import { Match } from './pages/Match';
import { Player } from './pages/Player';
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
        <span className="gradient-text footer-brand">Kumite</span>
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
    case 'missing':
      return `${t().notFoundTitle} · ${server.name}`;
    default:
      return server.name;
  }
}

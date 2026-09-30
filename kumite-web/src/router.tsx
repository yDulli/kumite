// A tiny router for the few pages: the history API plus path matching. Enough here, and nothing to keep up with.
import { type AnchorHTMLAttributes, type MouseEvent, useEffect, useState } from 'react';

export type Route =
  | { page: 'home' }
  | { page: 'player'; name: string }
  | { page: 'match'; id: string }
  | { page: 'leaderboard'; kit: string | null; season: number | null }
  | { page: 'live' }
  | { page: 'versus'; first: string; second: string }
  | { page: 'clans' }
  | { page: 'clan'; tag: string }
  | { page: 'events' }
  | { page: 'event'; id: string }
  | { page: 'missing' };

const NAVIGATE = 'kumite:navigate';

/** The route of a path (and query string). */
export function parse(path: string, search = ''): Route {
  const clean = path.replace(/\/+$/, '') || '/';
  if (clean === '/') return { page: 'home' };
  let match = clean.match(/^\/player\/([^/]+)$/);
  if (match) return { page: 'player', name: decodeURIComponent(match[1]) };
  if (clean === '/live') return { page: 'live' };
  if (clean === '/clans') return { page: 'clans' };
  if (clean === '/events') return { page: 'events' };
  match = clean.match(/^\/event\/([^/]+)$/);
  if (match) return { page: 'event', id: match[1] };
  match = clean.match(/^\/clan\/([^/]+)$/);
  if (match) return { page: 'clan', tag: decodeURIComponent(match[1]) };
  match = clean.match(/^\/vs\/([^/]+)\/([^/]+)$/);
  if (match) return { page: 'versus', first: decodeURIComponent(match[1]), second: decodeURIComponent(match[2]) };
  match = clean.match(/^\/match\/([^/]+)$/);
  if (match) return { page: 'match', id: match[1] };
  match = clean.match(/^\/leaderboard(?:\/([^/]+))?$/);
  if (match) {
    const season = new URLSearchParams(search).get('season');
    return { page: 'leaderboard', kit: match[1] ?? null, season: season && /^\d+$/.test(season) ? Number(season) : null };
  }
  return { page: 'missing' };
}

export function navigate(to: string) {
  if (to === location.pathname + location.search) return;
  history.pushState(null, '', to);
  window.dispatchEvent(new Event(NAVIGATE));
  window.scrollTo({ top: 0 });
}

/** The current route; follows links, back and forward. */
export function useRoute(): Route {
  const [route, setRoute] = useState(() => parse(location.pathname, location.search));
  useEffect(() => {
    const update = () => setRoute(parse(location.pathname, location.search));
    window.addEventListener('popstate', update);
    window.addEventListener(NAVIGATE, update);
    return () => {
      window.removeEventListener('popstate', update);
      window.removeEventListener(NAVIGATE, update);
    };
  }, []);
  return route;
}

/** A link inside the app: no page reload, but still a real link (new tab, copy link). */
export function Link({ href, onClick, ...rest }: AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) {
  const click = (event: MouseEvent<HTMLAnchorElement>) => {
    onClick?.(event);
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
      return;
    }
    event.preventDefault();
    navigate(href);
  };
  return <a href={href} onClick={click} {...rest} />;
}

import type { WeeklyPullItem } from './models';

export const DEFAULT_MAINSTREAM_PULLS: WeeklyPullItem[] = [
  { id: 'asm', title: 'The Amazing Spider-Man #66', publisher: 'Marvel', releaseDate: '2027-01-06', format: 'WESTERN_COMIC' },
  { id: 'batman', title: 'Batman #156', publisher: 'DC', releaseDate: '2027-01-06', format: 'WESTERN_COMIC' },
  { id: 'abs-bat', title: 'Absolute Batman #4', publisher: 'DC', releaseDate: '2027-01-06', format: 'WESTERN_COMIC' },
  { id: 'ult-sm', title: 'Ultimate Spider-Man #13', publisher: 'Marvel', releaseDate: '2027-01-06', format: 'WESTERN_COMIC' },
  { id: 'xmen', title: 'Uncanny X-Men #9', publisher: 'Marvel', releaseDate: '2027-01-06', format: 'WESTERN_COMIC' },
];

export interface PullListPayload {
  updatedAt: string;
  items: WeeklyPullItem[];
}

export async function fetchWeeklyPullList(): Promise<PullListPayload> {
  try {
    const base = import.meta.env.BASE_URL || '/Komnibus/';
    const resp = await fetch(`${base}pulllist.json`, { cache: 'no-cache' });
    if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
    const data = (await resp.json()) as Partial<PullListPayload>;
    if (Array.isArray(data.items) && data.items.length > 0) {
      return {
        updatedAt: data.updatedAt ?? new Date().toISOString(),
        items: data.items,
      };
    }
  } catch {
    // Offline fallback
  }
  return {
    updatedAt: new Date().toISOString(),
    items: DEFAULT_MAINSTREAM_PULLS,
  };
}

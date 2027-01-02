import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const outPath = path.resolve(__dirname, '../public/pulllist.json');

function decodeHtml(str) {
  return str
    .replace(/&amp;/g, '&')
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&#x27;/g, "'")
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>');
}

function stripVariantSuffix(title) {
  return title
    .replace(/\s*\([^)]*(variant|cover|incentive|ratio|foil|virgin|sketch|blank|polybag|connecting|homage|edition)[^)]*\)\s*/gi, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function inferPublisher(href, title) {
  const lowerTitle = title.toLowerCase();
  if (
    /\b(batman|superman|wonder woman|green lantern|justice league|flash|aquaman|nightwing|supergirl|metamorpho|titans|joker|harley quinn|absolute batman|absolute wonder woman|absolute superman|absolute flash|absolute green lantern|absolute martian|action comics|detective comics|robin|batgirl|catwoman|green arrow)\b/.test(
      lowerTitle
    )
  ) {
    return 'DC';
  }
  if (
    /\b(spider-man|x-men|wolverine|avengers|venom|daredevil|iron man|captain america|thor|hulk|moon knight|fantastic four|deadpool|marvel|wonder man|black panther|namor|magneto|dr\.? strange|doctor strange|silver surfer|scarlet witch|punisher|ghost rider|she-hulk|x-force|miles morales|star wars|alien:|predator)\b/.test(
      lowerTitle
    )
  ) {
    return 'Marvel';
  }
  if (
    /\b(spawn|transformers|invincible|saga|walking dead|die:|radiant black|texas blood|exquisite corpses|g\.i\. joe|ice cream man|witchblade|monstress)\b/.test(
      lowerTitle
    )
  ) {
    return 'Image';
  }
  if (/\b(vol\.|omnibus|manga|manhwa)\b/.test(lowerTitle)) {
    return 'Manga';
  }
  return 'Indie';
}

function isExcludedKidsBook(title) {
  return /\b(step into reading|little golden book|peppa pig|disney princess|disney zootopia|disney stitch|disney frozen|paw patrol|bluey|sesame street|thomas & friends|barbie|coloring book|activity book)\b/i.test(
    title
  );
}

function parseFreshComicsHtml(html, releaseDate) {
  const re = /<a[^>]+href="(\/issue\/[^"]+)"[^>]*>[\s\S]*?<img[^>]+src="([^"]+)"[^>]*alt="([^"]+)"/gi;
  const seen = new Set();
  const items = [];
  let m;
  while ((m = re.exec(html)) !== null) {
    const href = m[1];
    const coverUrl = decodeHtml(m[2]);
    const rawTitle = decodeHtml(m[3]);
    const title = stripVariantSuffix(rawTitle);
    if (!title || title.length < 2 || isExcludedKidsBook(title)) continue;
    const dedupKey = title.toLowerCase().replace(/[^a-z0-9#]/g, '');
    if (seen.has(dedupKey)) continue;
    seen.add(dedupKey);
    const publisher = inferPublisher(href, title);
    const isManga = publisher === 'Manga' || /\(manga\)|\bmanga\b|manhwa|volume\s+\d+|vol\.\s*\d+/i.test(title);
    items.push({
      id: href.replace(/[^a-zA-Z0-9_-]/g, '_'),
      title,
      publisher,
      releaseDate,
      coverUrl: coverUrl.startsWith('http') ? coverUrl : `https://freshcomics.us${coverUrl}`,
      format: isManga ? 'MANGA' : 'WESTERN_COMIC',
    });
  }
  return items;
}

function upcomingWednesday(offsetWeeks = 0) {
  const now = new Date();
  const day = now.getUTCDay(); // 0 Sun .. 3 Wed .. 6 Sat
  const diff = (3 - day + 7) % 7 + offsetWeeks * 7;
  const target = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate() + diff));
  return target.toISOString().slice(0, 10);
}

async function fetchWeek(dateStr) {
  const url = `https://freshcomics.us/issues/${dateStr}`;
  const resp = await fetch(url, {
    headers: { 'User-Agent': 'Komnibus-Web-CI/1.3.6 (+https://github.com/WaluigiSpagett/Komnibus)' },
    signal: AbortSignal.timeout(15000),
  });
  if (!resp.ok) throw new Error(`FreshComics HTTP ${resp.status} for ${dateStr}`);
  const html = await resp.text();
  return parseFreshComicsHtml(html, dateStr);
}

const MAIN_PUBLISHERS_PRIORITY = { Marvel: 0, DC: 1, Image: 2, Indie: 3, Manga: 4 };

async function main() {
  const weeks = [upcomingWednesday(0), upcomingWednesday(1)];
  let all = [];
  for (const w of weeks) {
    try {
      const items = await fetchWeek(w);
      console.log(`Fetched ${items.length} issues for ${w}`);
      // Sort mainstream publishers to the front before slicing
      items.sort((a, b) => {
        const pa = MAIN_PUBLISHERS_PRIORITY[a.publisher] ?? 9;
        const pb = MAIN_PUBLISHERS_PRIORITY[b.publisher] ?? 9;
        if (pa !== pb) return pa - pb;
        return a.title.localeCompare(b.title);
      });
      all = all.concat(items.slice(0, 80));
    } catch (err) {
      console.warn(`Warning: failed fetching ${w}:`, err.message);
    }
  }
  if (all.length === 0) {
    console.log('Keeping existing pulllist.json fallback.');
    return;
  }
  all.sort((a, b) => {
    if (a.releaseDate !== b.releaseDate) return a.releaseDate.localeCompare(b.releaseDate);
    const pa = MAIN_PUBLISHERS_PRIORITY[a.publisher] ?? 9;
    const pb = MAIN_PUBLISHERS_PRIORITY[b.publisher] ?? 9;
    if (pa !== pb) return pa - pb;
    return a.title.localeCompare(b.title);
  });
  fs.mkdirSync(path.dirname(outPath), { recursive: true });
  fs.writeFileSync(
    outPath,
    JSON.stringify({ updatedAt: new Date().toISOString(), items: all }, null, 2)
  );
  console.log(`Wrote ${all.length} pull list items to ${outPath}`);
}

main();

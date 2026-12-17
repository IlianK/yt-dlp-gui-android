// Generates the helper fixtures (app/src/test/resources/helper_fixtures.json): progress lines, titles, URLs and
// formatting, from the desktop app's TypeScript. Expects the desktop repo checked out next to this one (../yt-dlp-gui).
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { parseProgressLine } from '../../../yt-dlp-gui/electron/ytdlpBin';
import { titleFromPath } from '../../../yt-dlp-gui/electron/queue';
import { isPlaylistUrl, isMixRadioUrl, stripPlaylistParams } from '../../../yt-dlp-gui/shared/url';
import { formatBytes, formatDuration, formatCount, formatUploadDate, parseHumanRate, parseEtaSeconds } from '../../../yt-dlp-gui/shared/format';

const T = fileURLToPath(new URL('../../../yt-dlp-gui/tests/', import.meta.url));
const lits = (file: string, fn: string) =>
  [...readFileSync(T + file, 'utf8').matchAll(new RegExp(fn + "\\((['\"`])((?:\\\\.|(?!\\1).)*)\\1\\)", 'g'))].map((m) => eval(m[1] + m[2] + m[1]) as string);

const progressLines = [...new Set([
  ...lits('progress.test.ts', 'parseProgressLine'),
  '[download]   5.00MiB at 1.20MiB/s (00:00:04)',
  '[download]  12.0% of ~ 300.00MiB at  2.50MiB/s ETA 01:59 (frag 12/100)',
  '[download] Abc [xyz] has already been recorded in the archive',
  '[download] /x/y.mp4 has already been downloaded',
  '[debug] Adding to archive: youtube dQw4w9WgXcQ',
  '[VideoRemuxer] Remuxing video from webm to mp4; Destination: /a/b c.mp4',
  '[VideoConvertor] Not converting media file "/a/b.mp4"; already is in target format mp4',
  '[ExtractAudio] Not converting audio /a/b; c.opus; the file is already in a common audio format',
  'ERROR: [youtube] abc: Private video. Sign in if you\'ve been granted access to this video',
  'ERROR: [youtube] abc: Sign in to confirm your age. Use --cookies',
  'ERROR: Postprocessing: Error opening output files: Invalid argument',
  '[EmbedThumbnail] ffmpeg: Adding thumbnail to "x.opus"',
  '[SponsorBlock] Fetching SponsorBlock segments',
  '[info] something else',
  '',
])];
const progress = progressLines.map((line) => ({ line, out: parseProgressLine(line) }));

const paths = [...new Set([
  ...lits('queueMeta.test.ts', 'titleFromPath'),
  '/a/b/Song.opus', '/a/b/Title.f399.mp4', '/a/b/My Video [dQw4w9WgXcQ].mkv', '/a/b/x.final.cut.webm', '/a/b/Title.f.mp4', 'NoExt',
])];
const titles = paths.map((p) => ({ path: p, out: titleFromPath(p) }));

const urls = [...new Set([
  ...lits('url.test.ts', 'isPlaylistUrl'), ...lits('url.test.ts', 'stripPlaylistParams'), ...lits('url.test.ts', 'isMixRadioUrl'),
  'https://youtu.be/abc?list=PL1&t=3', 'https://soundcloud.com/a/sets/b', 'https://x.bandcamp.com/album/y', 'https://www.youtube.com/@chan', 'https://www.youtube.com/@chan/videos',
  'https://www.youtube.com/watch?v=abc&list=RDCLAK5uy', 'https://www.youtube.com/watch?v=abc&list=RDabc&start_radio=1&index=2#t',
])];
const url = urls.map((u) => ({ url: u, playlist: isPlaylistUrl(u), mix: isMixRadioUrl(u), stripped: stripPlaylistParams(u) }));

const nums = [0, -1, 1, 512, 1023, 1024, 1536, 99.5 * 1024, 100 * 1024, 1048576 * 3.3, 1073741824 * 12, 5e12, 59, 61, 3599, 3600, 3661, 86399, 999, 1000, 9999, 10000, 999999, 1e6, 1.25e6, 9.99e6, 1e7, 3.4e7];
const fmt = nums.map((n) => ({ n, bytes: formatBytes(n), dur: formatDuration(n), count: formatCount(n) }));
const dates = ['20260814', '20240101', '2024011', '', '20241301'].map((s) => ({ s, out: formatUploadDate(s) }));
const rates = ['4.10MiB', '812.00KiB/s', '1.5GiB', '100B', 'xyz', '2TiB'].map((s) => ({ s, out: parseHumanRate(s) }));
const etas = ['00:07', '01:02:03', 'Unknown', '5', 'a:b'].map((s) => ({ s, out: parseEtaSeconds(s) }));

writeFileSync(process.argv[2], JSON.stringify({ progress, titles, url, fmt, dates, rates, etas }));
console.log('progress', progress.length, 'titles', titles.length, 'urls', url.length);

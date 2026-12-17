// Generates the command-builder fixtures (app/src/test/resources/command_fixtures.json) from the desktop
// app's TypeScript, for ParityTest. Expects the desktop repo checked out next to this one (../yt-dlp-gui).
import { buildDownloadCommand, destFolder } from '../../../yt-dlp-gui/shared/commandBuilder';
import { builtinPresets, builtinRules } from '../../../yt-dlp-gui/shared/defaults';
import { ACCESS_FIELDS, defaultFieldState } from '../../../yt-dlp-gui/shared/fields';
import { writeFileSync } from 'node:fs';

const out: any[] = [];
const presets = builtinPresets();
const rules = builtinRules();
const baseAccess = defaultFieldState(ACCESS_FIELDS);
const accessVariants = [
  baseAccess,
  { ...baseAccess, rate: '500K', throttle: '500K', proxy: 'socks5://127.0.0.1:9050', client: 'tv', ipv: 'Force IPv4' },
  { ...baseAccess, rate: 'Unlimited', sleep: 'None', throttle: 'Off', frag: '16', retries: 'Infinite', agent: 'Safari on iOS', geo: 'DE' },
];
const flagVariants = [
  { archive: true, restrict: false, nooverwrite: true, continueDl: true, partfolder: true },
  { archive: false, restrict: true, nooverwrite: false, continueDl: true, partfolder: false },
];
const clone = (x: any) => JSON.parse(JSON.stringify(x));
type Tweak = [string, (adv: any, extras: any) => void];
const tweaks: Tweak[] = [
  ['none', () => {}],
  ['loud14', (a) => { a.Audio.loudness = 'Normalise to -14 LUFS'; }],
  ['loudMp3_192', (a) => { a.Audio.extract = true; a.Audio.audioCodec = 'mp3 (converted)'; a.Audio.audioQuality = '192 kbps'; a.Audio.loudness = 'Normalise to -18 LUFS'; }],
  ['loudMp3_q2', (a) => { a.Audio.extract = true; a.Audio.audioCodec = 'mp3 (converted)'; a.Audio.audioQuality = '2 — good'; a.Audio.loudness = 'Normalise to -14 LUFS'; }],
  ['loudKeep', (a) => { a.Audio.extract = true; a.Audio.audioCodec = 'Keep source'; a.Audio.loudness = 'Normalise to -14 LUFS'; }],
  ['wavCover', (a, e) => { a.Audio.extract = true; a.Audio.audioCodec = 'wav (converted)'; e.cover = true; }],
  ['splitCover', (a, e) => { a.Audio.extract = true; a.Audio.splitChapters = true; e.cover = true; }],
  ['lyricsSub', (a, e) => { e.lyrics = true; e.sub = true; a.Subs.autoSubs = true; a.Subs.subLangs = 'All available'; }],
  ['subOnly', (a, e) => { e.sub = true; a.Subs.convertSubs = 'ass'; }],
  ['clip', (a) => { a.Segments.clipStart = '1:00'; a.Segments.clipEnd = ''; a.Segments.sponsorblock = 'All common categories'; }],
  ['clipEnd', (a) => { a.Segments.clipEnd = '2:30'; }],
  ['net', (a) => { a.Network.rate = '8M'; a.Network.frag = '1'; a.Network.proxy = 'direct'; a.Network.agent = 'Default (yt-dlp)'; a.Network.geo = 'Off'; a.Network.sleep = '10s'; a.Network.retries = '3'; }],
  ['netProxy', (a) => { a.Network.proxy = 'http://proxy.example:8080'; a.Network.rate = '1M'; }],
  ['video', (a) => { a.Audio.extract = false; a.Video.resolution = 'Smallest file'; a.Video.codec = 'h264 (most compatible)'; a.Video.fps = 'Cap at 30'; a.Video.container = 'mp4 (re-encode)'; a.Video.keepVideo = true; a.Files.trim = 'No limit'; }],
  ['allExtras', (_a, e) => { for (const k of Object.keys(e)) e[k] = true; }],
  ['unknownLabel', (a) => { a.Video.resolution = 'Bogus'; a.Audio.audioCodec = 'Nope'; }],
];
const playlists: any[] = [
  undefined,
  { mode: 'all', range: '', order: 'Playlist order', folder: 'Use library rule' },
  { mode: 'new', range: '', order: 'Reverse (oldest first)', folder: 'One folder named after the playlist' },
  { mode: 'range', range: ' 1-5, ,9 , 12- ', order: 'Random', folder: 'Flat — no extra folder' },
  { mode: 'range', range: '', order: 'Playlist order', folder: 'Flat — no extra folder' },
  { mode: 'watch', range: '', order: 'Playlist order', folder: 'Use library rule' },
];
const extraRules = [
  { key: 'plain', tokens: ['Stuff'] },
  { key: 'empty', tokens: [] },
  { key: 'flatid', tokens: ['Clips', '%(uploader)s', '%(title)s [%(id)s]'] },
  // Folder names that would leave the library folder: both apps must clean them the same way.
  { key: 'escape', tokens: ['../../DCIM', '/storage/emulated/0/x', ' a / ./b ', '~/Music', 'C:\\Users\\me', '..', '%(title)s'] },
];
let n = 0;
for (const p of presets) {
  for (const [tname, tw] of tweaks) {
    for (const pl of playlists) {
      const access = accessVariants[n % accessVariants.length];
      const fileFlags = flagVariants[Math.floor(n / 3) % flagVariants.length];
      const rule = n % 7 === 0 ? extraRules[(n / 7) % extraRules.length] : (rules.find((r) => r.key === p.ruleKey) ?? rules[0]);
      const advanced = clone(p.advanced);
      const extras = clone(p.extras);
      tw(advanced, extras);
      const spec: any = {
        url: pl ? 'https://www.youtube.com/playlist?list=PLx' : "https://www.youtube.com/watch?v=abc&t=1s",
        isPlaylist: !!pl, presetKey: p.key, ruleKey: rule.key, tokens: rule.tokens, extras, advanced, fileFlags,
        libraryRoot: n % 5 === 0 ? '/storage/emulated/0/My Media/' : '/storage/emulated/0/yt-dlp-gui',
        ...(pl ? { playlist: pl } : {}),
      };
      const built = buildDownloadCommand(spec, access);
      out.push({ name: `${p.key}/${tname}/${pl?.mode ?? 'single'}/${n}`, spec, access, argv: built.argv, dest: destFolder(spec), notes: built.notes });
      n++;
    }
  }
}
writeFileSync(process.argv[2], JSON.stringify(out));
console.log('fixtures', out.length);

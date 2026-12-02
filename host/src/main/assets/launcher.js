// Entry script for every Node run inside Meiyo Host. argv: node launcher.js <script> [args...]
const path = require('path');
const fs = require('fs');
const dir = process.env.MEIYO_DIR;
const script = process.argv[2];
process.chdir(dir);
const full = path.isAbsolute(script) ? script : path.join(dir, script);
process.argv.splice(1, 2, full);
if (script === 'src/index.js') {
  // Same preload `npm start` uses: mirrors output to logs/meiyo-live.log and reads logs/panel-to-meiyo.log.
  try { require(path.join(dir, 'scripts/panel-bridge.js')); } catch (e) { console.error('panel-bridge failed:', e && e.message); }
} else {
  try {
    fs.mkdirSync(path.join(dir, 'logs'), { recursive: true });
    const out = fs.createWriteStream(path.join(dir, 'logs', 'task.log'), { flags: 'w' });
    for (const s of [process.stdout, process.stderr]) { const w = s.write.bind(s); s.write = (c, ...a) => { try { out.write(c); } catch {} return w(c, ...a); }; }
  } catch {}
}
require(full);

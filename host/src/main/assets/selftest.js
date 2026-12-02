// Runtime smoke test (no bot needed): prints versions and checks TLS + fetch to Discord.
const tag = 'SELFTEST';
console.log(tag, 'node', process.version, 'platform', process.platform, process.arch);
for (const m of ['zlib', 'crypto', 'worker_threads', 'node:test']) { try { require(m); console.log(tag, 'require ok', m); } catch (e) { console.log(tag, 'require FAIL', m, e.message); } }
fetch('https://discord.com/api/v10/gateway').then(async r => { const t = await r.text(); console.log(tag, 'fetch', r.status, t.slice(0, 60)); console.log(tag, 'OK'); process.exit(0); })
  .catch(e => { console.log(tag, 'fetch FAIL', e && e.message); process.exit(1); });
setTimeout(() => { console.log(tag, 'TIMEOUT'); process.exit(2); }, 45000);

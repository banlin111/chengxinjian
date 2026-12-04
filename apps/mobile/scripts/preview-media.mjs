// WeChat DevTools needs a byte-range response to seek in MP4 files.
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { setTimeout as delay } from 'node:timers/promises';
import { loadEnv } from 'vite';

const root = fileURLToPath(new URL('../', import.meta.url));
const env = loadEnv('wechat-preview', root);
const origin = env.VITE_PREVIEW_MEDIA_ORIGIN;
if (!origin) process.exit(0);
const upstream = env.VITE_PREVIEW_OBJECT_ORIGIN;
for (const address of [origin, upstream].filter(Boolean)) {
  if (!/^http:\/\/127\.0\.0\.1:\d{1,5}$/.test(address)) throw Error('预览媒体服务只支持本机回环地址');
}
const sample = new URL('../src/static/course-sample/breathing.mp4', import.meta.url);
const health = 'cxj-video-preview:' + (upstream || 'sample');
async function ready() {
  try {
    const r = await fetch(origin + '/health', { signal: AbortSignal.timeout(600) });
    return r.ok && (await r.text()) === health;
  } catch { return false; }
}
if (process.argv.includes('--ensure')) {
  if (await ready()) process.exit(0);
  const child = spawn(process.execPath, [fileURLToPath(import.meta.url)], {
    cwd: root, detached: true, stdio: 'ignore', windowsHide: true,
  });
  child.unref();
  for (let i = 0; i < 25; i++) {
    await delay(200);
    if (await ready()) process.exit(0);
  }
  throw Error('未能启动预览媒体服务，请检查端口或运行 npm run preview:media 查看原因');
}

function sendVideo(req, res, bytes) {
  const length = bytes.length;
  const raw = req.headers.range;
  let start = 0, end = length - 1;
  if (raw) {
    const range = /^bytes=(\d*)-(\d*)$/.exec(raw);
    if (range && (range[1] || range[2])) {
      start = range[1] ? Number(range[1]) : Math.max(0, length - Number(range[2]));
      if (range[1] && range[2]) end = Math.min(end, Number(range[2]));
    } else { start = length; }
    if (start > end) {
      res.writeHead(416, { 'Content-Range': 'bytes */' + length }).end();
      return;
    }
    res.setHeader('Content-Range', `bytes ${start}-${end}/${length}`);
  }
  res.writeHead(raw ? 206 : 200, {
    'Content-Type': 'video/mp4', 'Accept-Ranges': 'bytes',
    'Content-Length': end - start + 1, 'Cache-Control': 'private, no-store',
  });
  res.end(req.method === 'HEAD' ? undefined : bytes.subarray(start, end + 1));
}

createServer(async (req, res) => {
  try {
    if (req.headers.host !== new URL(origin).host) return res.writeHead(403).end();
    if (req.method !== 'GET' && req.method !== 'HEAD') return res.writeHead(405).end();
    if (req.url === '/health') return res.end(health);
    if (req.url === '/breathing.mp4') return sendVideo(req, res, await readFile(sample));
    if (!upstream || !/^\/object\/[0-9a-f-]{36}$/.test(req.url)) return res.writeHead(404).end();
    // The fixture issues short-lived read permits and caps each object at 1 MiB.
    // Validate the original permit every time, including on backward seeks.
    const r = await fetch(upstream + req.url, { redirect: 'error', signal: AbortSignal.timeout(5000) });
    if (!r.ok) return res.writeHead(r.status).end();
    const length = Number(r.headers.get('content-length'));
    if (!length || length > 1048576 || r.headers.get('content-type') !== 'video/mp4') {
      await r.body?.cancel();
      return res.writeHead(415).end();
    }
    sendVideo(req, res, Buffer.from(await r.arrayBuffer()));
  } catch { if (!res.headersSent) res.writeHead(502); res.end(); }
}).listen(Number(new URL(origin).port), '127.0.0.1');

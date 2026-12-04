import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { isIP } from 'node:net';
import { resolve } from 'node:path';
import { defineConfig, loadEnv } from 'vite';
import uni from '@dcloudio/vite-plugin-uni';

function validateRelease(env: Record<string, string>) {
  const raw = env.VITE_API_BASE_URL;
  if (!raw) throw new Error('正式包缺少 VITE_API_BASE_URL。请在 apps/mobile/.env.wechat-release.local 填入正式 HTTPS API 地址。');
  let url: URL;
  try { url = new URL(raw); }
  catch { throw new Error('正式 API 地址格式无效，请填写完整的 HTTPS 地址。'); }
  const host = url.hostname.toLowerCase().replace(/\.$/, '');
  if (!/^https:\/\//i.test(raw) || raw.trim() !== raw || isIP(host) || host.startsWith('[') || !host.includes('.')
      || /\.(localhost|local|lan|internal|test|invalid|example)$/.test(host)
      || /(^|\.)example\.(com|org|net)$/.test(host)
      || url.username || url.password || url.search || url.hash) {
    throw new Error('正式包需要公网 HTTPS API 域名。请检查本机地址、IP、示例域名或其他无效配置。');
  }
  if (env.VITE_USE_MOCK !== 'false' || env.VITE_DEMO_MODULES !== 'false') {
    throw new Error('正式包要求 VITE_USE_MOCK=false 和 VITE_DEMO_MODULES=false。');
  }
}

export default defineConfig(({ mode }) => {
  const wechat = process.env.UNI_PLATFORM === 'mp-weixin';
  const preview = mode === 'wechat-preview';
  const staging = mode === 'wechat-staging';
  if (wechat && staging) {
    const env = loadEnv(mode, __dirname);
    if (env.VITE_API_BASE_URL !== 'http://127.0.0.1:18081/api/v1' || env.VITE_USE_MOCK !== 'false')
      throw new Error('联调包需要本机 SSH 隧道及真实 API。');
  }
  if (wechat && !staging && !preview && process.env.NODE_ENV === 'production') {
    validateRelease(loadEnv(mode, __dirname));
  }
  return {
    plugins: [uni(), {
      name: 'wechat-devtools-domain-check',
      writeBundle(options) {
        if (!wechat || !options.dir) return;
        const file = resolve(options.dir, 'project.private.config.json');
        // A previously imported IDE project may have a private override.
        if (!preview && !staging && !existsSync(file)) return;
        const config = existsSync(file) ? JSON.parse(readFileSync(file, 'utf8').replace(/^\uFEFF/, '')) : {};
        if (config.setting?.urlCheck === !(preview || staging)) return;
        config.setting = { ...config.setting, urlCheck: !(preview || staging) };
        writeFileSync(file, JSON.stringify(config, null, 2) + '\n');
      },
    }],
    server: { host: '0.0.0.0', port: 5173, strictPort: true },
  };
});

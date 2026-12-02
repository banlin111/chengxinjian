import { config } from '../config';

// Only a staging build served through a loopback SSH tunnel can rewrite these demo assets.
export function demoMediaUrl(url: string): string {
  if (import.meta.env.VITE_STAGING_DEMO_MEDIA !== 'true') return url;
  const match = /^https:\/\/api\.chengxinjian\.com(\/media\/(?:demo\/(?:flower-observation|practice-audio)|images\/[0-9a-fA-F-]{36})(?:\?[^#]*)?)$/.exec(url);
  if (!match) return url;
  const loopback = /^https?:\/\/(?:127\.0\.0\.1|localhost)(?::[0-9]{1,5})?$/;
  let origin = config.apiBase.replace(/\/api\/v1$/, '');
  // #ifdef H5
  if (config.apiBase === '/api/v1') origin = window.location.origin;
  // #endif
  return loopback.test(origin) ? origin + match[1] : url;
}

import type { Envelope, ErrorEnvelope } from '../../../../contracts/api';
import type { AuthTokens } from '../../../../contracts/models';
import { config } from '../config';

export class ApiError extends Error {
  constructor(message: string, public code: string, public requestId?: string, public status = 0) { super(message); }
}

type Session = Pick<AuthTokens, 'accessToken' | 'refreshToken'>;
const storageKey = 'cxj:user-session:' + config.apiBase;
export function session(): Session | null {
  const value = uni.getStorageSync(storageKey);
  return value && typeof value.accessToken === 'string' && typeof value.refreshToken === 'string' ? value : null;
}
export function saveSession(tokens: Session) {
  uni.setStorageSync(storageKey, { accessToken: tokens.accessToken, refreshToken: tokens.refreshToken });
}

type Method = 'GET' | 'POST' | 'PUT';
export function transport<D>(method: Method, path: string, data?: object, token?: string, key?: string): Promise<D> {
  return new Promise((resolve, reject) => {
    uni.request({
      url: config.apiBase + path, method, data, timeout: 10000,
      header: { ...(token && { Authorization: 'Bearer ' + token }), ...(key && { 'Idempotency-Key': key }) },
      success(response) {
        const body = response.data as Envelope<D> | ErrorEnvelope;
        if (response.statusCode >= 200 && response.statusCode < 300 && body?.code === 'OK') resolve(body.data as D);
        else reject(new ApiError(body?.message || '暂时无法加载，请稍后再试', body?.code || 'HTTP_ERROR', body?.requestId, response.statusCode));
      },
      fail() { reject(new ApiError('网络连接失败，请检查网络后重试', 'NETWORK_ERROR')); },
    });
  });
}

let refreshing: Promise<void> | null = null;
async function refresh(previous: Session) {
  if (refreshing) return refreshing;
  refreshing = transport<AuthTokens>('POST', '/auth/refresh', { refreshToken: previous.refreshToken })
    .then(tokens => { if (session()?.accessToken === previous.accessToken) saveSession(tokens); })
    .catch(error => {
      if (error instanceof ApiError && error.status === 401 && session()?.accessToken === previous.accessToken) uni.removeStorageSync(storageKey);
      throw error;
    })
    .finally(() => { refreshing = null; });
  return refreshing;
}

export async function request<D>(method: Method, path: string, data?: object, key?: string): Promise<D> {
  const previous = session();
  try {
    return await transport<D>(method, path, data, previous?.accessToken, key);
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401 || !previous) throw error;
    if (session()?.accessToken === previous.accessToken) await refresh(previous);
    return transport<D>(method, path, data, session()?.accessToken, key);
  }
}

export async function get<D>(path: string): Promise<D> {
  return request<D>('GET', path);
}

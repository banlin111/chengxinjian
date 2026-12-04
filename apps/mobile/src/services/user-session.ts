import type { Agreement, AuthTokens, User } from '../../../../contracts/models';
import { config } from '../config';
import { ApiError, get, request } from './http';

type Session = Pick<AuthTokens, 'accessToken' | 'refreshToken'>;
const storageKey = 'cxj.user.session:' + config.apiBase;
let generation = 0;
let refreshing: Promise<Session> | undefined;

function read(): Session | undefined {
  const legacyKey = 'cxj:user-session:' + config.apiBase;
  const previous = uni.getStorageSync(legacyKey);
  let value = uni.getStorageSync(storageKey);
  if (previous) {
    if (!value && typeof previous.accessToken === 'string' && previous.accessToken && typeof previous.refreshToken === 'string' && previous.refreshToken) {
      value = save(previous);
    }
    uni.removeStorageSync(legacyKey);
  }
  if (value && typeof value.accessToken === 'string' && value.accessToken &&
      typeof value.refreshToken === 'string' && value.refreshToken) return value;
}

export function hasSession() { return !!read(); }

function save(tokens: Session) {
  if (!tokens?.accessToken || !tokens.refreshToken) throw Error('登录凭证不完整，请重新登录');
  // Keep the storage format used by the course player. Never persist the profile.
  const pair = { accessToken: tokens.accessToken, refreshToken: tokens.refreshToken };
  uni.setStorageSync(storageKey, pair);
  return pair;
}

function clear() {
  ++generation;
  refreshing = undefined;
  uni.removeStorageSync(storageKey);
}

export function agreements() {
  return Promise.all(['user', 'privacy'].map(type => get<Agreement>('/agreements/' + type)));
}

export async function signin(items: Agreement[]) {
  const previous = generation;
  const code = await new Promise<string>((resolve, reject) => {
    // #ifdef MP-WEIXIN
    uni.login({
      provider: 'weixin',
      success: res => res.code ? resolve(res.code) : reject(Error('没有取得微信登录凭证')),
      fail: () => reject(Error('微信登录未完成，请重试')),
    });
    // #endif
    // #ifndef MP-WEIXIN
    reject(Error('请在微信小程序或微信开发者工具中登录'));
    // #endif
  });
  const tokens = await request<Session>('/auth/wechat/login', 'POST', {
    code, agreements: items.map(({ type, version }) => ({ type, version })),
  });
  if (previous !== generation) throw Error('账号状态已变化，请重新登录');
  save(tokens);
  ++generation;
  refreshing = undefined;
}

function checkIdentity(expected: number) {
  if (generation !== expected) throw Error('登录状态已变化');
}

export async function authenticated<T>(send: (session: Session) => Promise<T>): Promise<T> {
  const session = read();
  if (!session) throw Error('请先登录');
  const expected = generation;
  try {
    const result = await send(session);
    checkIdentity(expected);
    return result;
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401) throw error;
  }
  checkIdentity(expected);
  let latest = read();
  if (!latest) throw Error('请重新登录');
  if (latest.accessToken === session.accessToken) {
    if (!refreshing) {
      refreshing = request<Session>('/auth/refresh', 'POST', { refreshToken: session.refreshToken })
        .then(tokens => { checkIdentity(expected); return save(tokens); })
        .catch(error => {
          if (generation === expected && error instanceof ApiError && error.status === 401) clear();
          throw error;
        })
        .finally(() => { if (generation === expected) refreshing = undefined; });
    }
    latest = await refreshing;
  }
  checkIdentity(expected);
  const result = await send(latest);
  checkIdentity(expected);
  return result;
}

export function currentUser() {
  return authenticated(session => request<User>('/me', 'GET', undefined, { Authorization: 'Bearer ' + session.accessToken }));
}

// Public catalog endpoints personalize permissions and progress when a session exists.
export async function catalogGet<T>(path: string): Promise<T> {
  if (!hasSession()) return get<T>(path);
  try {
    return await authenticated(session => request<T>(path, 'GET', undefined, { Authorization: 'Bearer ' + session.accessToken }));
  } catch (error) {
    if (error instanceof ApiError && error.status === 401 && !hasSession()) return get<T>(path);
    throw error;
  }
}

export function userPost<T>(path: string, data: object | undefined, key: string) {
  return authenticated(session => request<T>(path, 'POST', data, {
    Authorization: 'Bearer ' + session.accessToken, 'Idempotency-Key': key,
  }));
}

export async function signout() {
  const expected = generation;
  try {
    await authenticated(session => request('/auth/logout', 'POST', { refreshToken: session.refreshToken },
      { Authorization: 'Bearer ' + session.accessToken }));
  } catch (error) {
    if (hasSession()) throw error; // Allow retry if the server could not revoke the session.
  }
  if (generation === expected) clear();
}

export function practiceWrite<T>(method: 'POST' | 'PUT', path: string, data?: object, key?: string) {
  return authenticated(session => request<T>(path, method, data, {
    Authorization: 'Bearer ' + session.accessToken, ...(key ? { 'Idempotency-Key': key } : {}),
  }));
}

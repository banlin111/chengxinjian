import type { Bootstrap, Platform } from '../../../../contracts/models';
import { ApiError, request } from './http';
import { userPost } from './user-session';
export { agreements as loadAgreements, signin as loginWithConsent } from './user-session';

export function platform(): Platform {
  const name = uni.getSystemInfoSync().platform.toLowerCase();
  if (name === 'ios') return 'wechat_ios';
  if (name === 'android') return 'wechat_android';
  if (name.includes('harmony') || name === 'ohos') return 'wechat_harmony';
  if (name === 'windows' || name === 'devtools') return 'wechat_windows';
  throw new Error('当前微信平台暂不支持课程播放');
}

export function loadBootstrap() {
  const info = uni.getSystemInfoSync();
  return request<Bootstrap>('/bootstrap', 'GET', {
    platform: platform(),
    clientVersion: uni.getAccountInfoSync().miniProgram.version || info.appVersion || '0.1.0',
    sdkVersion: info.SDKVersion,
  });
}

export function operationId() {
  // UUIDs identify retried requests. All authorization is performed independently by the API.
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
    const n = Math.floor(Math.random() * 16);
    return (c === 'x' ? n : (n & 3) | 8).toString(16);
  });
}

export async function playbackPost<T>(path: string, data?: object) {
  const key = operationId();
  try { return await userPost<T>(path, data, key); }
  catch (error) {
    if (!(error instanceof ApiError) || error.code !== 'NETWORK_ERROR') throw error;
    return userPost<T>(path, data, key);
  }
}

export function requireWechat() {
  // #ifndef MP-WEIXIN
  throw new Error('请在微信小程序中登录并学习课程');
  // #endif
}

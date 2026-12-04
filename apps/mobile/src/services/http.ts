import type { Envelope, ErrorEnvelope } from '../../../../contracts/api';
import { config } from '../config';
export class ApiError extends Error {
  constructor(message: string, public code: string, public requestId?: string, public status?: number) { super(message); }
}
export function request<D>(path: string, method: 'GET' | 'POST', data?: Record<string, unknown>, header?: Record<string, string>): Promise<D> {
  return new Promise((resolve, reject) => {
    uni.request({
      url: `${config.apiBase}${path}`, method, data, header, timeout: 10000,
      success(response) {
        const body = response.data as Envelope<D> | ErrorEnvelope;
        if (response.statusCode >= 200 && response.statusCode < 300 && body?.code === 'OK') resolve(body.data as D);
        else reject(new ApiError(body?.message || '暂时无法加载，请稍后再试', body?.code || 'HTTP_ERROR', body?.requestId, response.statusCode));
      },
      fail() { reject(new ApiError('网络连接失败，请检查网络后重试', 'NETWORK_ERROR')); },
    });
  });
}

export function get<D>(path: string): Promise<D> {
  return request<D>(path, 'GET');
}

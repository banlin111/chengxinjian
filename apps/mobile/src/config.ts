let wechat = false;
// #ifdef MP-WEIXIN
wechat = true;
// #endif

export const config = Object.freeze({
  useMock: import.meta.env.VITE_USE_MOCK === undefined
    ? !wechat
    : import.meta.env.VITE_USE_MOCK !== 'false',
  demoModules: import.meta.env.VITE_DEMO_MODULES !== 'false',
  apiBase: (import.meta.env.VITE_API_BASE_URL || (wechat ? '' : 'http://localhost:8080/api/v1')).replace(/\/$/, ''),
});

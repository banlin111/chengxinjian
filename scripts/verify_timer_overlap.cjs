// Run after the staging product page has obtained explicit test consent.
const assert = require('node:assert/strict');
const automator = require('miniprogram-automator');

async function exercise() {
  const base = 'http://127.0.0.1:18081/api/v1';
  const first = wx.getStorageSync('cxj.user.session:' + base);
  const key = () => 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
    const n = Math.floor(Math.random() * 16);
    return (c === 'x' ? n : (n & 3) | 8).toString(16);
  });
  const call = (tokens, method, path, data, id) => new Promise((resolve, reject) => wx.request({
    url: base + path, method, data, header: {
      ...(tokens && { Authorization:'Bearer ' + tokens.accessToken }), ...(id && { 'Idempotency-Key':id }),
    }, success: r => resolve({status:r.statusCode, code:r.data.code, data:r.data.data}),
    fail: () => reject(Error('Staging request failed')),
  }));
  const ok = async result => {
    const r = await result;
    if (r.status !== 200 || r.code !== 'OK') throw Error('Staging response ' + r.status + ' ' + r.code);
    return r.data;
  };
  const get = (token, path) => ok(call(token, 'GET', path));
  const who = await get(first, '/me');
  const versions = await Promise.all(['privacy','user'].map(type => get(null, '/agreements/' + type)));
  if (!versions.every(v => v.title.includes('仅供测试'))) throw Error('Expected test-only agreements');
  const consent = await get(first, '/me/agreement-consents');
  if (!versions.every(v => consent.some(c => c.type === v.type && c.version === v.version))) throw Error('No existing consent');
  const code = await new Promise((resolve, reject) => wx.login({success:r => resolve(r.code), fail:reject}));
  const second = await ok(call(null, 'POST', '/auth/wechat/login', {
    code, agreements:versions.map(v => ({ type:v.type, version:v.version })),
  }));
  try {
    if (who.id !== second.user.id) throw Error('Development identities differ');
    const shanghai = () => new Date(Date.now() + 8*3600000).toISOString().slice(0,10);
    const firstDay = shanghai();
    const stats = () => get(first, '/me/practice/stats?from=' + firstDay + '&to=' + shanghai());
    const before = await stats();
    const path = '/practice/sessions';
    const plan = {kind:'timer', plannedSeconds:20, tracks:[]};
    const createKey = key();
    const a = await ok(call(first, 'POST', path, plan, createKey));
    const duplicate = await ok(call(first, 'POST', path, plan, createKey));
    const b = await ok(call(second, 'POST', path, plan, key()));
    await new Promise(done => setTimeout(done, 3200));
    const at = new Date().toISOString();
    const body = () => ({ sequence:1, eventId:key(), action:'finish', activeDeltaSeconds:2, occurredAt:at });
    const bodyA = body(), requestKey = key();
    const event = (token,id,data,k) => call(token,'POST',path+'/'+id+'/events',data,k);
    const [ackA, ackB] = await Promise.all([ok(event(first,a.id,bodyA,requestKey)),ok(event(second,b.id,body(),key()))]);
    const retry = await ok(event(first,a.id,bodyA,requestKey));
    const newKey = await ok(event(first,a.id,bodyA,key()));
    const conflict = await event(first,a.id,{...bodyA,activeDeltaSeconds:1},requestKey);
    const after = await stats();
    return { distinctLogins: first.accessToken !== second.accessToken, distinctSessions:a.id !== b.id,
      createReplay:a.id === duplicate.id, credits:[ackA.creditedSeconds,ackB.creditedSeconds],
      versions:[ackA.version,retry.version,newKey.version], replayCredit:[ackA.creditedSeconds,retry.creditedSeconds,newKey.creditedSeconds],
      conflict:{status:conflict.status,code:conflict.code}, secondsDelta:after.totalSeconds-before.totalSeconds,
      completedDelta:after.completedSessions-before.completedSessions };
  } finally { await ok(call(second,'POST','/auth/logout',{refreshToken:second.refreshToken})); }
}
async function main() {
  const mini = await automator.connect({wsEndpoint:'ws://127.0.0.1:9431'});
  try {
    // The IDE bridge times out long evaluations even if the cloud commits the events.
    // Only the final, redacted assertions cross the bridge.
    const launch = 'function(){ const page = getCurrentPages().slice(-1)[0]; page.timerOverlapProof = null; (' +
      exercise.toString() + ')().then(result => { page.timerOverlapProof = {result}; }, error => { page.timerOverlapProof = {error: error.message}; }); return true; }';
    await mini.evaluate(launch);
    let proof;
    const deadline = Date.now() + 45000;
    while (!proof && Date.now() < deadline) {
      await new Promise(done => setTimeout(done, 300));
      proof = await mini.evaluate(() => getCurrentPages().slice(-1)[0].timerOverlapProof || null);
    }
    assert.ok(proof, 'No sanitized overlap receipt');
    if (proof.error) throw Error(proof.error);
    const result = proof.result;
    assert.ok(result.distinctLogins && result.distinctSessions && result.createReplay);
    assert.deepEqual([...result.credits].sort(),[0,2]);
    assert.deepEqual(result.versions,[2,2,2]);
    assert.equal(new Set(result.replayCredit).size,1);
    assert.deepEqual(result.conflict,{status:409,code:'IDEMPOTENCY_CONFLICT'});
    assert.equal(result.secondsDelta,2);
    assert.equal(result.completedDelta,2);
    console.log(JSON.stringify(result));
  } finally { mini.disconnect(); }
}
main().catch(error => { console.error(error.message); process.exitCode=1; });

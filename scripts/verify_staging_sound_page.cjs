const assert = require('node:assert/strict');
const automator = require('miniprogram-automator');
const delay = ms => new Promise(done => setTimeout(done, ms));
async function until(test, label, limit = 35000) {
  const end = Date.now()+limit;
  while (Date.now()<end) { const value=await test(); if(value)return value; await delay(230); }
  throw Error('Timed out: '+label);
}
async function run(mini) {
  let page, component;
  async function current(path) {
    page = await until(async()=>{const p=await mini.currentPage();return p.path===path ? p:null;},path);
    component = await until(async () => {
      if (path !== 'pages/player/index') return page.$('.live-audio');
      // uni-app registers the native component under a generated id on this route.
      for (const candidate of await page.$$('[u-i]')) {
        if (await candidate.$('.practice-controls')) return candidate;
      }
      return null;
    }, 'product audio page');
  }
  async function enter(path) { await mini.reLaunch('/'+path); await current(path); }
  const elements = s=>component.$$(s);
  const text = async s=>(await component.$(s))?.text() || '';
  async function tap(selector,index=0) {
    const el=await until(async()=>{const e=(await elements(selector))[index];return e && String(await e.attribute('disabled').catch(()=>false))!=='true' ? e:null;},selector);
    await el.tap();
  }
  async function awaitText(selector,fragment) {
    return until(async()=>{
      const error=await text('.err');
      if (error) throw Error('Product UI: '+error);
      const message=await text(selector);return message.includes(fragment)?message:null;
    },fragment);
  }
  async function loginIfNeeded() {
    await until(async()=>await component.$('.consent') || await component.$('.start'),'auth state');
    if (!await component.$('.consent')) return false;
    const docs=await elements('.detail');
    assert.ok((await Promise.all(docs.map(el=>el.text()))).filter(t=>t.includes('仅供测试')).length===2);
    await tap('.consent'); await until(()=>component.$('.start'),'authenticated controls');return true;
  }
  async function openPlayer() {
    await tap('.start');
    await current('pages/player/index');
    await awaitText('.voice','播放中');
  }
  async function backTo(path) {
    await mini.navigateBack();
    await current(path);
  }
  async function guideFromHome() {
    const home = await mini.reLaunch('/pages/home/index');
    const card = await until(()=>home.$('.meditation-card'),'home meditation card');
    const button = await card.$('button');
    assert.ok(button, 'home meditation button');
    await button.tap();
    await current('pages/meditation-detail/index');
    await awaitText('.detail','Clarté Mentale');
    await loginIfNeeded();
  }
  async function background() {
  await tap('.background');await openPlayer();
  await mini.navigateTo('/pages/search/index');
  await delay(3500);await backTo('pages/player/index');
  await awaitText('.receipt','进行中');
  const clock=await awaitText('.voice','播放中');
  assert.ok(Number(clock.match(/· (\d+) 秒/)[1])>=2);
  await tap('.finish');await awaitText('.receipt','已完成');
  console.log(JSON.stringify({singleBackgroundManager:clock,scope:'IDE page hidden, no physical lock screen'}));
  }
  if (process.argv.includes('--background-only')) {
    await guideFromHome();
    await until(()=>component.$('.background'),'single track mode');await background();return;
  }
  await enter('pages/mixer/index');
  await loginIfNeeded();
  const rows = await elements('.choose');assert.equal(rows.length,2);
  await tap('.choose',0);await tap('.choose',1);
  const sliders=await until(async()=>{const items=await elements('slider');return items.length===2?items:null;},'two selected tracks');
  await sliders[0].trigger('change',{value:35});await sliders[1].trigger('change',{value:70});
  const label='双轨演示 '+Date.now().toString().slice(-7);
  const input=await component.$('input');await input.input(label);
  await tap('.save');
  await until(async()=>(await Promise.all((await elements('.preset')).map(e=>e.text()))).includes(label),'saved preset');
  // Revoke only this dedicated test project's login. Credentials stay inside the IDE.
  const loggedOut=await mini.evaluate(()=>new Promise(resolve=>{
    const base='http://127.0.0.1:18081/api/v1', key='cxj:user-session:'+base, s=wx.getStorageSync(key);
    wx.request({url:base+'/auth/logout',method:'POST',header:{Authorization:'Bearer '+s.accessToken},data:{refreshToken:s.refreshToken},
      success:r=>{if(r.statusCode===200)wx.removeStorageSync(key);resolve(r.statusCode);}, fail:()=>resolve(0)});
  }));
  assert.equal(loggedOut,200);
  await enter('pages/mixer/index');assert.ok(await loginIfNeeded());
  const saved=await until(async()=>{for(const e of await elements('.preset'))if(await e.text()===label)return e;return null;},'server preset after new login');
  await saved.tap();
  const volumes=await until(async()=>{
    const s=await elements('slider');if(s.length!==2)return null;
    const v=await Promise.all(s.map(e=>e.property('value')));return v.map(Number);
  },'restored slider values');
  assert.deepEqual(volumes,[35,70]);console.log(JSON.stringify({restoredVolumes:volumes}));
  await openPlayer();
  await awaitText('.receipt','进行中');
  const before=await awaitText('.stats','有效');
  let overlapStart, overlapEnd;
  const positions = await until(async()=>{
    const err=await text('.err');if(err)throw Error('Mix: '+err);
    const value=await Promise.all((await elements('.voice')).map(e=>e.text()));
    const secs=value.map(s=>Number(s.match(/播放中 · (\d+) 秒/)?.[1] || 0));
    if(secs.length===2 && secs.every(n=>n>0)) { if(!overlapStart)overlapStart=Date.now();overlapEnd=Date.now(); }
    return secs.length===2 && secs.every(n=>n>=18)?secs:null;
  },'two native audio clocks',45000);
  const mix=await awaitText('.receipt','已完成');
  const credit=Number(mix.match(/已计入 (\d+) 秒/)[1]);assert.ok(credit>0 && credit<=20);
  const finalPositions=await Promise.all((await elements('.voice')).map(async e=>Number((await e.text()).match(/· (\d+) 秒/)?.[1])));
  assert.ok(finalPositions.every(n=>n>=20));
  const after=await until(async()=>{const s=await text('.stats');return s && s!==before?s:null;},'day update');
  console.log(JSON.stringify({savedAfterLogin:true,volumes,positions,observedTogetherMs:overlapEnd-overlapStart,finalPositions,mix,before,after}));
  // Change the live mix independently of the saved preset.
  await backTo('pages/mixer/index');
  await openPlayer();
  await tap('.mute',0);await awaitText('.voice','静音');
  const mutedAt=Number((await text('.voice')).match(/· (\d+) 秒/)[1]);
  await delay(1500);
  assert.ok(Math.abs(Number((await text('.voice')).match(/· (\d+) 秒/)[1])-mutedAt)<=1);
  await tap('.mute',0);await awaitText('.voice','播放中');
  await tap('.stop-track',0);await awaitText('.voice','已停止');
  await until(async()=>{const v=await elements('.voice');return v.length===2 && (await v[1].text()).includes('播放中');},'other track still playing');
  await tap('.finish');await awaitText('.receipt','已完成');
  console.log(JSON.stringify({muted:true,unmuted:true,stoppedOne:true,otherPlaying:true}));
  await guideFromHome();
  await awaitText('.detail','Clarté Mentale');
  await openPlayer();
  await until(async()=>Number((await text('.voice')).match(/播放中 · (\d+) 秒/)?.[1])>=2,'guided clock');
  await tap('.pause');const paused=await awaitText('.receipt','已暂停');
  // The 120-second capability is now within its renewal window.
  await delay(48000);await delay(45000);
  await tap('.resume');await awaitText('.voice','播放中');
  await delay(1300);await tap('.finish');const guided=await awaitText('.receipt','已完成');
  console.log(JSON.stringify({guidedPause:paused,guidedFinish:guided,pausedMillis:93000}));
  await backTo('pages/meditation-detail/index');
  await background();
}
(async()=>{const m=await automator.connect({wsEndpoint:'ws://127.0.0.1:9431'});try{await run(m);}finally{m.disconnect();}})().catch(e=>{console.error(e.stack);process.exitCode=1;});

// Dedicated IDE build on port 9432, API base 127.0.0.1:18106/api/v1.
// Inject one lost HTTP acknowledgement per action. No credentials leave the local tunnel.
const assert = require('node:assert/strict');
const http = require('node:http');
const crypto = require('node:crypto');
const { openTimerPlayer, toggleTimer } = require('./staging_timer_player.cjs');
const automator = require('miniprogram-automator');
const delay = ms => new Promise(r=>setTimeout(r,ms));
async function until(test,label) {
  const deadline = Date.now()+35000;
  while (Date.now()<deadline) {const value=await test();if(value)return value;await delay(200);}
  throw Error('Timed out: '+label);
}
const allowed = /^\/api\/v1\/(?:bootstrap|home|categories|me|agreements\/(?:privacy|user)|auth\/(?:wechat\/login|refresh)|me\/practice\/(?:sessions|stats)|practice\/sessions(?:\/[a-f0-9-]{36}(?:\/events)?)?|meditations(?:\/[a-f0-9-]{36})?|playbacks(?:\/[a-f0-9-]{36}\/(?:events|renew))?)$/;
function relay(proofs) {
  return http.createServer(async (req,res)=>{
    const path = new URL(req.url,'http://localhost').pathname;
    if (!['GET','POST','HEAD'].includes(req.method) || !(allowed.test(path) || path==='/media/demo/practice-audio')) {
      res.writeHead(404).end();return;
    }
    const body=[];
    for await (const chunk of req) body.push(chunk);
    const bytes=Buffer.concat(body);
    const event=req.method==='POST' && /^\/api\/v1\/practice\/sessions\/[a-f0-9-]{36}\/events$/.test(path);
    const action=event ? JSON.parse(bytes.toString()).action:null;
    const upstream=http.request({hostname:'127.0.0.1',port:18081,method:req.method,path:req.url,
      headers:{...req.headers,host:'127.0.0.1:18081'}},reply=>{
      if (action && action === proofs.armed && reply.statusCode===200) {
        const fingerprint=crypto.createHash('sha256').update(path).update(req.headers['idempotency-key']).update(bytes).digest('hex');
        if (!proofs[action]) {
          proofs[action]={fingerprint,replays:0,release:false};
          console.log('Upstream committed '+action+'; suppressing response');
          reply.resume();
          reply.on('end',()=>res.destroy());
          return;
        }
        if (proofs[action].fingerprint===fingerprint) {
          if (!proofs[action].release) {reply.resume();reply.on('end',()=>res.destroy());return;}
          proofs[action].replays++;
        }
      }
      res.writeHead(reply.statusCode,reply.headers);reply.pipe(res);
    });
    upstream.on('error',()=>res.destroy());
    upstream.end(bytes);
  });
}
async function main() {
 const proofs={}, proxy=relay(proofs);
 await new Promise((resolve,reject)=>{proxy.once('error',reject);proxy.listen(18106,'127.0.0.1',resolve);});
 let mini;
 try {
   mini=await automator.connect({wsEndpoint:'ws://127.0.0.1:9432'});
   const { timer, scene } = await openTimerPlayer(mini, until);
   let c = timer;
   async function tap(s) {
     const button=await until(async()=>{const el=await c.$(s);return el && String(await el.attribute('disabled').catch(()=>false))!=='true'?el:null;},s);
     await (await button.$('button') || button).tap();
   }
   const content=async s=>(await c.$(s))?.text() || '';
   await until(async()=>await c.$('.consent') || await c.$('.history-toggle'),'consent');
   if(await c.$('.consent')) {
     const docs=await c.$$('.document .heading');assert.equal(docs.length,2);
     for(const d of docs)assert.match(await d.text(),/仅供测试/);
     await tap('.consent');
   }
   if(await c.$('.finish')) {assert.ok(process.argv.includes('--close-previous-probe'),'Dedicated project has unfinished practice');await tap('.abandon');await until(async()=>!(await c.$('.finish')),'previous probe closed');}
   await toggleTimer(scene, '开始计时', until);await until(()=>c.$('.finish'),'timer started');await delay(1500);
   proofs.armed = 'pause';
   await toggleTimer(scene, '暂停练习', until);await until(()=>c.$('.retry'),'lost pause');proofs.pause.release=true;await tap('.retry');
   assert.equal(await until(async()=>(await (await scene.$('.player-subtitle')).text()).endsWith('已暂停')?'paused':null,'recovered pause'),'paused');
   await tap('.abandon');await until(async()=>(await (await scene.$('.player-subtitle')).text()).endsWith('已放弃'),'abandoned');
   c=await mini.reLaunch('/pages/meditation/index');await tap('.meditation-track');
   c=await until(async()=>{const p=await mini.currentPage();return p.path==='pages/meditation-detail/index'?p:null;},'guide detail');
   await until(async () => (await content('.detail-description')).includes('Clarté Mentale'), 'published guide loaded');
   await tap('.detail-start');
   c=await until(async()=>{const p=await mini.currentPage();if(p.path!=='pages/player/index')return null;
     for(const e of await p.$$('[u-i]')) if(await e.$('.practice-controls'))return e;},'practice player');
   await until(async()=>Number((await content('.voice')).match(/播放中 · (\d+) 秒/)?.[1])>=2,'native audio');
   proofs.armed = 'finish';
   await tap('.finish');
   const retry = await until(async () => {
     for (const button of await c.$$('button')) {
       if (await button.text() === '重新同步') return button;
     }
   }, 'retry audio event');
   assert.ok(proofs.finish, 'Upstream committed finish before retry');
   proofs.finish.release = true;
   await retry.tap();
   const receipt=await until(async()=>{const v=await content('.receipt');return v.includes('已完成')?v:null;},'recovered finish');
   assert.equal(proofs.pause?.replays,1);assert.equal(proofs.finish?.replays,1);
   console.log(JSON.stringify({serverCommittedBeforeDisconnect:true,identicalPauseReplay:1,identicalFinishReplay:1,audioReceipt:receipt}));
 }finally{mini?.disconnect();proxy.closeAllConnections();proxy.close();}
}
main().catch(e=>{console.error(e.message);process.exitCode=1;});

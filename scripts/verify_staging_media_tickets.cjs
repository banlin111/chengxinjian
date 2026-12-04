// Run with the established product-page login in the dedicated IDE project on 9431.
const assert = require('node:assert/strict');
const automator = require('miniprogram-automator');
async function checkTickets() {
  const base = 'http://127.0.0.1:18081/api/v1';
  const tokens = wx.getStorageSync('cxj.user.session:'+base);
  const uuid = () => 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g,c=>{
    const n=Math.floor(Math.random()*16);
    return (c==='x'?n:8|n&3).toString(16);
  });
  const call = (method,path,data) => new Promise((resolve,reject)=>wx.request({
    url:base+path,method,data,header:{Authorization:'Bearer '+tokens.accessToken,'Idempotency-Key':uuid()},
    success:r=>r.statusCode===200?resolve(r.data.data):reject(Error('HTTP '+r.statusCode)),fail:()=>reject(Error('connection')),
  }));
  const range = (url, port=18081) => new Promise(resolve=>wx.request({
    url:url.replace('https://api.chengxinjian.com','http://127.0.0.1:'+port),
    responseType:'arraybuffer',header:{Range:'bytes=0-31'},
    success:r=>resolve([r.statusCode,r.data.byteLength]),fail:()=>resolve([0,0]),
  }));
  const noise=(await call('GET','/noises')).items.find(n=>n.title==='细雨 · 演示');
  const ticket=await call('POST','/playbacks',{platform:'wechat_windows',target:{kind:'noise',id:noise.id}});
  const direct=await range(ticket.url), proxy=await range(ticket.url,18783);
  const tampered=await range(ticket.url.replace(/token=./,s=>s==='token=A'?'token=B':'token=A'));
  const wrong=await range(ticket.url.replace('practice-audio','flower-observation'));
  const lessons=await call('GET','/courses/6e8dc081-33de-5052-afee-8b9fa99b7891/lessons');
  const course=await call('POST','/playbacks',{platform:'wechat_windows',target:{kind:'lesson',id:lessons.items[0].id}});
  const flower=await range(course.url,18783);
  await new Promise(resolve=>setTimeout(resolve,25000));
  const renewed=await call('POST','/playbacks/'+ticket.playbackId+'/renew');
  const expires=Date.parse(ticket.expiresAt);
  if (expires-Date.now()>125000) throw Error('Unexpected expiry');
  await new Promise(resolve=>setTimeout(resolve,Math.max(0,expires-Date.now()+1500)));
  return {direct,proxy,tampered:tampered[0],wrongRoute:wrong[0],flower,
    expired:(await range(ticket.url))[0],renewed:await range(renewed.url),sameId:ticket.playbackId===renewed.playbackId};
}
async function main() {
  const mini=await automator.connect({wsEndpoint:'ws://127.0.0.1:9431'});
  try {
    const launch='function(){const p=getCurrentPages().slice(-1)[0]; p.mediaProof=null; ('+checkTickets.toString()+
      ')().then(result=>p.mediaProof={result},e=>p.mediaProof={error:e.message});return true;}';
    await mini.evaluate(launch);
    const deadline=Date.now()+150000;
    let proof;
    while (!proof && Date.now()<deadline) {
      await new Promise(resolve=>setTimeout(resolve,1000));
      proof=await mini.evaluate(()=>getCurrentPages().slice(-1)[0].mediaProof || null);
    }
    assert.ok(proof,'No media proof');if(proof.error)throw Error(proof.error);
    const r=proof.result;
    for(const name of ['direct','proxy','flower','renewed'])assert.deepEqual(r[name],[206,32]);
    assert.equal(r.expired,404);assert.equal(r.tampered,404);assert.equal(r.wrongRoute,404);assert.ok(r.sameId);
    console.log(JSON.stringify(r));
  }finally{mini.disconnect();}
}
main().catch(e=>{console.error(e.message);process.exitCode=1;});

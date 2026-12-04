// Run against a dedicated IDE project built with Mock disabled and the staging SSH tunnel.
// The caller supplies NODE_PATH for the existing mobile miniprogram-automator installation.
const assert = require('node:assert/strict');
const { openTimerPlayer, toggleTimer } = require('./staging_timer_player.cjs');
const automator = require('miniprogram-automator');
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
async function until(check, label) {
  const end = Date.now() + 30000;
  while (Date.now() < end) {
    const value = await check();
    if (value) return value;
    await delay(200);
  }
  throw Error('Timed out: ' + label);
}
async function verify(mini) {
  let scene;
  async function enter() {
    const player = await openTimerPlayer(mini, until);
    scene = player.scene;
    return player.timer;
  }
  let component = await enter();
  const get = selector => component.$(selector);
  const text = async selector => (await get(selector))?.text();
  const clock = async () => (await scene.$('.player-times')).text();
  async function records() {
    if (!await get('.stats')) {
      await tap('.history-toggle');
      await until(() => get('.stats'), 'personal records');
    }
  }
  async function tap(selector) {
    const button = await until(async () => {
      const el = await get(selector);
      return el && String(await el.attribute('disabled')) !== 'true' ? el : null;
    }, selector);
    await button.tap();
  }
  async function status(expected) {
    await until(async () => (await (await scene.$('.player-subtitle')).text()).endsWith(expected), expected);
    await records();
    return until(async () => { const receipt = await text('.receipt'); return receipt?.startsWith(expected) && receipt; }, expected);
  }
  async function observe() {
    const daily = await text('.stats');
    const match = daily?.match(/有效 (\d+) 秒 · 完成 (\d+) 次/);
    assert.ok(match, 'Daily stats missing');
    return { seconds: Number(match[1]), completed: Number(match[2]) };
  }
  async function consent() {
    await until(async () => (await get('.consent')) || (await get('.history-toggle')), 'login or timer');
    if (!await get('.consent')) return false;
    const headings = await component.$$('.document .heading');
    assert.equal(headings.length, 2);
    for (const el of headings) assert.match(await el.text(), /仅供测试/);
    await tap('.consent');
    await until(() => get('.history-toggle'), 'authenticated player');
    return true;
  }
  const loggedIn = await consent();
  const config = await fetch('http://127.0.0.1:18081/api/v1/bootstrap?platform=wechat_windows&clientVersion=0.1.0&sdkVersion=probe');
  assert.equal(config.status, 200);
  const { minTimerSeconds, maxTimerSeconds } = (await config.json()).data.practiceRules;
  assert.ok(!await get('.finish'), 'Use a dedicated project with no unfinished practice');
  await records();
  await tap('.duration-toggle');
  const duration = await until(() => get('.duration'), 'duration input');
  await duration.input(String(maxTimerSeconds + 1));
  await toggleTimer(scene, '开始计时', until);
  const rangeMessage = `请输入 ${minTimerSeconds} 至 ${maxTimerSeconds} 秒之间的时长`;
  await until(async () => await text('.notice') === rangeMessage, 'server rule feedback');
  const plan = Math.max(minTimerSeconds, Math.min(300, maxTimerSeconds));
  await duration.input(String(plan));
  console.log(JSON.stringify({ rangeMessage, validPlan: plan }));
  const before = await observe();
  console.log(JSON.stringify({ page:'pages/practice/index', confirmedTestAgreements: loggedIn, before }));
  await toggleTimer(scene, '开始计时', until);
  await status('进行中');
  const initial = await clock();
  await until(async () => (await clock()) !== initial, 'advancing clock');
  await toggleTimer(scene, '暂停练习', until);
  const paused = await status('已暂停');
  await mini.reLaunch('/pages/home/index');
  component = await enter();
  assert.equal(await status('已暂停'), paused);
  await toggleTimer(scene, '恢复练习', until);
  await status('进行中');
  const resumed = await clock();
  await until(async () => (await clock()) !== resumed, 'resumed clock');
  await tap('.finish');
  const receipt = await status('已完成');
  const credit = Number(receipt.match(/已计入 (\d+)/)[1]);
  const after = await until(async () => {
    const day = await observe();
    return day.completed === before.completed + 1 ? day : null;
  }, 'finished day');
  assert.ok(credit >= 1);
  assert.equal(after.seconds - before.seconds, credit);
  const row = await (await component.$('.history-row')).text();
  assert.match(row, /已完成/);
  console.log(JSON.stringify({ paused, reopened: paused, receipt, record: row, after }));
  await toggleTimer(scene, '开始计时', until);
  await status('进行中');
  await mini.reLaunch('/pages/home/index');
  component = await enter();
  await status('已暂停');
  await tap('.abandon');
  const abandoned = await status('已放弃');
  await until(async () => /已放弃/.test(await (await component.$('.history-row')).text()), 'abandoned record');
  assert.equal((await observe()).completed, after.completed);
  console.log(JSON.stringify({ activeExitReopened: '已暂停', abandoned, final: await observe() }));
}
async function main() {
  const port = process.env.STAGING_AUTOMATOR_PORT || '9431';
  assert.ok(['9431','9432'].includes(port), 'Expected a local staging IDE port');
  const mini = await automator.connect({wsEndpoint:'ws://127.0.0.1:' + port});
  try { await verify(mini); } finally { mini.disconnect(); }
}
main().catch(error => { console.error(error.message); process.exitCode = 1; });

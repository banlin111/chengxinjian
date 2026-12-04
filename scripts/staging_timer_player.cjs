// Navigate through the product CTA and wait for the native player transition.
async function openTimerPlayer(mini, until) {
  const page = await mini.reLaunch('/pages/practice/index');
  const host = await until(() => page.$('[data-action="今日打卡 · 完成 21 分钟冥想"]'), 'start practice');
  const cta = await until(() => host.$('button'), 'practice button');
  await cta.tap();
  const timer = await until(() => page.$('.live-timer'), 'in-page practice player');
  const scene = await until(async () => {
    for (const el of await timer.$$('[u-i]')) {
      if (await el.$('.is-interactive') || await el.$('.native-player-fallback')) return el;
    }
  }, 'expanded player');
  return { timer, scene };
}

async function toggleTimer(scene, label, until) {
  const button = await until(async () => {
    const el = await scene.$('.player-toggle');
    return el && await el.attribute('aria-label') === label &&
      String(await el.attribute('disabled')) !== 'true' ? el : null;
  }, label);
  await button.tap();
}

module.exports = { openTimerPlayer, toggleTimer };

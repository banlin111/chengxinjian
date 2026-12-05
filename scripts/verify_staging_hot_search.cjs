// Run against the staging IDE project with the two published demonstration titles configured.
const assert = require('node:assert/strict');
const automator = require('miniprogram-automator');

async function waitFor(read, label) {
  const end = Date.now() + 20000;
  while (Date.now() < end) {
    const result = await read();
    if (result) return result;
    await new Promise(resolve => setTimeout(resolve, 180));
  }
  throw Error('Timed out: ' + label);
}

async function verify(mini, term, route) {
  const page = await mini.reLaunch('/pages/search/index');
  const chips = await waitFor(async () => {
    const list = await page.$$('.hot-search');
    return list.length === 2 && list;
  }, 'configured discovery chips');
  const labels = await Promise.all(chips.map(async el => (await el.$('button')).attribute('aria-label')));
  assert.deepEqual(labels, ['花间静观', '颂钵呼吸']);
  await (await chips[labels.indexOf(term)].$('button')).tap();
  const card = await waitFor(async () => {
    for (const row of await page.$$('.search-result-card')) {
      if ((await row.text()).includes(term)) return row;
    }
  }, term + ' results');
  await (await card.$('button')).tap();
  await waitFor(async () => (await mini.currentPage()).path === route, route);
  console.log(JSON.stringify({term, route}));
}

(async () => {
  const mini = await automator.connect({wsEndpoint: 'ws://127.0.0.1:9431'});
  try {
    await verify(mini, '花间静观', 'pages/course-detail/index');
    await verify(mini, '颂钵呼吸', 'pages/meditation-detail/index');
  } finally { mini.disconnect(); }
})().catch(error => { console.error(error.message); process.exitCode = 1; });

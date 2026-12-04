import { expect, test } from '@playwright/test';

test('lesson audio plays, pauses and seeks on a real media clock', async ({ page }) => {
  await page.goto('/');
  await expect(page.locator('.home-header')).toBeVisible();
  await page.evaluate(async () => {
    // Reuse the H5 runtime's registered uni components in an isolated player.
    const app = (document.querySelector('#app') as any).__vue_app__;
    const component = (await import('/src/components/LessonAudio.vue')).default;
    const runtime = performance.getEntriesByType('resource').map(entry => entry.name)
      .find(url => new URL(url).pathname.endsWith('/@dcloudio/uni-h5-vue/dist/vue.runtime.esm.js'));
    if (!runtime) throw Error('The H5 Vue runtime did not load');
    const { render, h } = await import(runtime);
    const pcm = new Uint8Array(44 + 8000 * 12).fill(128);
    const view = new DataView(pcm.buffer);
    const tag = (offset: number, value: string) => pcm.set(new TextEncoder().encode(value), offset);
    tag(0, 'RIFF'); view.setUint32(4, pcm.length - 8, true); tag(8, 'WAVEfmt ');
    view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true);
    view.setUint32(24, 8000, true); view.setUint32(28, 8000, true);
    view.setUint16(32, 1, true); view.setUint16(34, 8, true);
    tag(36, 'data'); view.setUint32(40, pcm.length - 44, true);
    const host = document.createElement('div');
    Object.assign(host.style, { position: 'fixed', inset: '0', zIndex: '2' });
    document.body.append(host);
    const BrowserAudio = window.Audio;
    window.Audio = class extends BrowserAudio {
      constructor(url?: string) { super(url); (window as any).lessonTestAudio = this; }
    };
    const player = h(component, {
      title: '呼吸提示音', cover: '/static/reference/lake.jpg', label: '呼吸节拍', duration: 12, initialTime: 0, autoplay: false,
      url: URL.createObjectURL(new Blob([pcm], { type: 'audio/wav' })),
      onPosition: (t: number) => host.dataset.time = String(t),
      onSeek: (t: number) => host.dataset.seek = String(t),
    });
    player.appContext = app._context;
    render(player, host);
    (window as any).renewLesson = () => {
      const next = h(component, { ...player.props, initialTime: 7, autoplay: true,
        url: URL.createObjectURL(new Blob([pcm], { type: 'audio/wav' })) });
      next.appContext = app._context;
      render(next, host);
    };
    window.Audio = BrowserAudio;
    host.id = 'audio-check';
  });
  const play = page.getByRole('button', { name: '播放音频' });
  const host = page.locator('#audio-check');
  const time = async () => Number(await host.getAttribute('data-time'));
  await play.click();
  await expect.poll(time).toBeGreaterThan(0.5);
  await page.getByRole('button', { name: '暂停音频' }).click();
  await expect(play).toBeVisible();
  const slider = host.locator('.uni-slider-tap-area');
  const box = (await slider.boundingBox())!;
  await slider.click({ position: { x: box.width * .65, y: box.height / 2 } });
  await expect.poll(async () => Number(await host.getAttribute('data-seek'))).toBeGreaterThanOrEqual(6);
  await play.click();
  await expect.poll(time).toBeGreaterThan(7);
  await page.getByRole('button', { name: '切换倍速' }).click();
  await page.getByText('1.5 倍速', { exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as any).lessonTestAudio.playbackRate)).toBe(1.5);
  await page.clock.install();
  await page.getByRole('button', { name: '调整定时' }).click();
  await page.getByText('15 分钟后关闭', { exact: true }).click();
  await page.evaluate(() => (window as any).renewLesson());
  await expect.poll(() => page.evaluate(() => (window as any).lessonTestAudio.playbackRate)).toBe(1.5);
  await expect(page.getByRole('button', { name: '调整定时' })).toContainText('定时 15 分');
  await page.clock.fastForward(15 * 60000);
  await expect.poll(() => page.evaluate(() => (window as any).lessonTestAudio.paused)).toBe(true);
  await expect(page.getByRole('button', { name: '调整定时' })).toContainText('定时关闭');
});

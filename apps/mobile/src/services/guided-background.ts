// WeChat has one background player per application. Keep one set of native listeners
// and release the current practice when its page is closed.
type Listeners = Partial<Record<'play' | 'pause' | 'time' | 'ended' | 'error', () => void>>;
let manager: UniApp.BackgroundAudioManager | undefined;
let owner: Listeners | undefined;
export function guidedBackground(title: string) {
  if (!manager) {
    manager=uni.getBackgroundAudioManager();
    manager.onPlay(()=>owner?.play?.());
    manager.onPause(()=>owner?.pause?.());
    manager.onStop(()=>owner?.pause?.());
    manager.onEnded(()=>owner?.ended?.());
    manager.onTimeUpdate(()=>owner?.time?.());
    manager.onError(()=>owner?.error?.());
  }
  if (owner || (manager.src && manager.paused === false)) throw Error('已有后台音频正在播放，请先停止');
  const player=manager, callbacks: Listeners={};
  owner=callbacks;
  player.title=title;
  return {
    get currentTime() { return player.currentTime; },
    set src(value:string) { player.src=value; },
    set startTime(value:number) { player.startTime=value; },
    play:()=>player.play(), pause:()=>player.pause(),
    onPlay(fn:()=>void) { callbacks.play=fn; }, onPause(fn:()=>void) { callbacks.pause=fn; },
    onTimeUpdate(fn:()=>void) { callbacks.time=fn; }, onEnded(fn:()=>void) { callbacks.ended=fn; },
    onError(fn:()=>void) { callbacks.error=fn; },
    destroy() { if(owner===callbacks){owner=undefined; player.stop();} },
  };
}

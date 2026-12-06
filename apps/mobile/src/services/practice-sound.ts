import type { Playback, PlaybackEvent, Practice, PracticeEvent, MixTrack } from '../../../../contracts/models';
import { operationId, platform, playbackPost } from './course-session';
import { ApiError } from './http';
import { practiceWrite as request } from './user-session';
import { guidedBackground } from './guided-background';
import { mixProgress } from './mix-progress';
import { demoMediaUrl } from './media-origin';

export type SoundPlan = { kind: 'guided' | 'noise'; plannedSeconds: number; tracks: MixTrack[]; meditationId?: string; mixPresetId?: string };
type SoundPractice = Practice & { tracks?: MixTrack[]; meditationId?: string };
export type Voice = { id: string; title: string; volume: number; position: number; playing: boolean; muted: boolean; stopped: boolean };
type Channel = { kind: string; view: Voice; audio: UniApp.InnerAudioContext | ReturnType<typeof guidedBackground>; ticket: Playback; sequence: number; acknowledged: number };
type Action = PracticeEvent['action'];

// Keep native audio handles, capability URLs and pending requests outside reactive page data.
export class PracticeSound {
  private channels: Channel[] = [];
  private practice: SoundPractice | null = null;
  private lastEvent = 0;
  private pending: (() => Promise<void>) | null = null;
  private pendingAction: Action | null = null;
  private closed = false;
  constructor(private changed: (tracks: Voice[], receipt: Practice | null) => void,
              private failed: (message: string) => void,
              readonly background = false, private system?: (playing:boolean) => void) {}
  private notify() { if (!this.closed) this.changed(this.channels.map(c => ({ ...c.view })), this.practice); }
  async start(plan: SoundPlan, names: Map<string,string>) {
    const root = await playbackPost<SoundPractice>('/practice/sessions',plan);
    this.practice = root;
    this.lastEvent = Date.now();
    try {
      const sources = (root.tracks || []).map(t => ({kind:'noise', id:t.noiseId, volume:t.volume}));
      if (root.meditationId) sources.unshift({kind:'meditation',id:root.meditationId,volume:1});
      for (const s of sources) {
        const ticket = await playbackPost<Playback>('/playbacks', {platform:platform(),target:{kind:s.kind,id:s.id},practiceSessionId:root.id});
        const audio = this.background && plan.kind==='guided' && sources.length===1
          ? guidedBackground(names.get(s.id) || '引导练习') : uni.createInnerAudioContext();
        const view: Voice = { id:s.id,title:names.get(s.id) || '练习音轨',volume:s.volume,position:0,playing:false,muted:s.volume===0,stopped:false };
        const channel: Channel = {kind:s.kind,view,audio,ticket,sequence:0,acknowledged:ticket.resumeSeconds};
        this.channels.push(channel);
        if ('volume' in audio) audio.volume = s.volume;
        audio.onPlay(() => { view.playing = true; this.notify(); if(this.background)this.system?.(true); });
        audio.onTimeUpdate(() => {
          view.position = Math.min(ticket.durationSeconds, Math.max(0,audio.currentTime || 0));
          this.notify();
        });
        audio.onEnded(() => { view.position = ticket.durationSeconds; view.playing = false; this.notify(); });
        audio.onPause(() => { view.playing = false; this.notify(); if(this.background)this.system?.(false); });
        audio.onError(() => { if (this.closed) return; view.playing = false; this.pauseNative(); this.failed('音轨加载失败，请同步并重新播放'); });
        audio.src = demoMediaUrl(ticket.url);
      }
      if (this.closed) { await this.checkpoint('abandon'); return; }
      this.playNative();
      this.notify();
    } catch (e) {
      this.pauseNative();
      await this.checkpoint('abandon');
      throw e;
    }
  }
  get status() { return this.practice?.status; }
  get mixPosition() {
    const session = this.practice;
    if (!session || session.status !== 'active') return session?.creditedSeconds || 0;
    const advances = this.channels.filter(c => !c.view.muted && !c.view.stopped)
      .map(c => Math.floor(c.view.position) - c.acknowledged);
    return mixProgress(session.creditedSeconds, session.plannedSeconds, this.lastEvent, Date.now(), advances);
  }
  get retryNeeded() { return this.pending !== null; }
  get due() { return Date.now() - this.lastEvent >= 20000; }
  playNative() {
    for (const c of this.channels) if (!c.view.muted && !c.view.stopped && c.view.position < c.ticket.durationSeconds) c.audio.play();
  }
  pauseNative() { for (const c of this.channels) c.audio.pause(); }
  async renew() {
    for (const c of this.channels) {
      if (Date.parse(c.ticket.expiresAt) - Date.now() > 30000 || c.view.stopped) continue;
      let ticket: Playback;
      try {
        ticket = await playbackPost<Playback>('/playbacks/' + c.ticket.playbackId + '/renew');
      } catch (e) {
        if (!(e instanceof ApiError) || e.code !== 'PLAYBACK_EXPIRED') throw e;
        ticket = await playbackPost<Playback>('/playbacks', {platform:platform(),target:{kind:c.kind,id:c.view.id},
          practiceSessionId:this.practice!.id});
        c.sequence=0;
        c.acknowledged=Math.floor(c.view.position);
      }
      const playing = c.view.playing;
      c.audio.pause(); c.audio.startTime = c.view.position;
      c.ticket = ticket; c.audio.src = demoMediaUrl(ticket.url);
      if (playing) c.audio.play();
    }
  }
  async toggle(id: string, stop: boolean) {
    const c = this.channels.find(item => item.view.id === id);
    if (!c || c.view.stopped) return;
    c.audio.pause();
    await this.checkpoint('heartbeat');
    if (stop) c.view.stopped = true;
    else c.view.muted = !c.view.muted;
    if (!c.view.muted && !c.view.stopped && this.status === 'active') c.audio.play();
    this.notify();
  }
  async retry() {
    if (this.pending) await this.pending();
    this.pending = null; this.pendingAction = null;
    this.notify();
  }
  async checkpoint(action: Action) {
    const previous = this.pendingAction;
    if (this.pending) { await this.retry(); if (previous === action) return; }
    const session = this.practice;
    if (!session || ['completed','abandoned'].includes(session.status)) return;
    const at = Date.now(), occurredAt = new Date(at).toISOString();
    const writes = this.channels.filter(c => action !== 'resume' && Math.floor(c.view.position) > c.acknowledged).map(c => {
      const position = Math.floor(c.view.position);
      const kind: PlaybackEvent['kind'] = action === 'heartbeat' ? 'playing' : 'pause';
      const body = { kind, eventId:operationId(), sequence:c.sequence+1, positionSeconds:position, speed:1, occurredAt,
        playedDeltaSeconds:action === 'resume' || c.view.muted || c.view.stopped ? 0 : Math.max(0,position-c.acknowledged) };
      return { c,body,key:operationId(),done:false };
    });
    const hasMedia = writes.some(w => w.body.playedDeltaSeconds > 0);
    const event = { action, sequence:session.version, eventId:operationId(), occurredAt,
      activeDeltaSeconds:session.status === 'active' && hasMedia ? Math.max(0,Math.floor(at/1000)-Math.floor(this.lastEvent/1000)) : 0 };
    const key = operationId();
    this.pendingAction = action;
    this.pending = async () => {
      for (const w of writes) {
        if (w.done) continue;
        try {
          await request('POST','/playbacks/'+w.c.ticket.playbackId+'/events',w.body,w.key);
        } catch (e) {
          if (!(e instanceof ApiError) || e.code !== 'PLAYBACK_EXPIRED') throw e;
          // An expired ticket supplies no new evidence. Preserve only other accepted track intervals.
          w.body.playedDeltaSeconds = 0;
        }
        w.c.sequence = w.body.sequence; w.c.acknowledged = w.body.positionSeconds; w.done = true;
      }
      if (!writes.some(w => w.body.playedDeltaSeconds > 0)) event.activeDeltaSeconds=0;
      this.practice = await request<SoundPractice>('POST','/practice/sessions/'+session.id+'/events',event,key);
      this.lastEvent = at;
    };
    await this.retry();
  }
  dispose() { this.closed = true; for (const c of this.channels) c.audio.destroy(); this.channels = []; }
}

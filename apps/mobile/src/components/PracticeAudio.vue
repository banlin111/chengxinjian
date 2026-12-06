<script setup lang="ts">
import { computed, ref, onBeforeUnmount, watch } from 'vue';
import type { Agreement, Page, Practice, Meditation, Noise, MixTrack, PracticeStats } from '../../../../contracts/models';
import PlayerScene from './PlayerScene.vue';
import AppIcon from './AppIcon.vue';
import { demoMediaUrl } from '../services/media-origin';
import { ApiError } from '../services/http';
import { catalogGet as get, hasSession as session } from '../services/user-session';
import { loadAgreements, loginWithConsent } from '../services/course-session';
import { PracticeSound, type Voice } from '../services/practice-sound';
import { todayStats } from '../services/timer-practice';

type Preset = { id: string; title: string; tracks: MixTrack[]; version: number };
const props = defineProps<{ mode: 'mix' | 'guide'; guideId?: string; visible: boolean; playTarget: { id: string; seconds: number; background: boolean } }>();
const background = ref(false);
const noises = ref<Noise[]>([]), guide = ref<Meditation>();
const selected = ref<Preset>(), tracks = ref<MixTrack[]>([]);
const planned = ref('20'), error = ref(''), busy = ref(false), authenticated = ref(false);
const agreements = ref<Agreement[]>([]), voices = ref<Voice[]>([]), receipt = ref<Practice | null>(null), daily = ref<PracticeStats>();
const mixing = computed(() => props.mode === 'mix');
const finished = computed(() => receipt.value?.status === 'completed');
const showTracks = ref(false);
const playing = computed(() => voices.value.some(v => v.playing));
const mixPosition = ref(0);
const position = computed(() => mixing.value ? mixPosition.value : Math.min(props.playTarget.seconds, Math.max(0, ...voices.value.map(v => v.position))));
const trackNames = computed(() => voices.value.map(v => v.title.replace(/\s*·\s*演示$/, '')).join(' · '));
const mixSubtitle = computed(() => {
  if (finished.value) return '本次有效练习 ' + formatDuration(receipt.value!.creditedSeconds);
  let state = '正在准备';
  if (receipt.value?.status === 'paused') state = '已暂停';
  else if (playing.value) state = '助眠中';
  else if (voices.value.length && voices.value.every(v => v.muted || v.stopped)) state = '静音中';
  return [state, trackNames.value].filter(Boolean).join(' · ');
});
function formatDuration(seconds: number) {
  const minutes = Math.floor(seconds / 60), remainder = seconds % 60;
  return minutes ? minutes + ' 分钟' + (remainder ? ' ' + remainder + ' 秒' : '') : seconds + ' 秒';
}
function returnToMixer() {
  if (getCurrentPages().length > 1) uni.navigateBack();
  else uni.redirectTo({ url: '/pages/mixer/index' });
}
const ongoing = computed(() => receipt.value && ['active','paused'].includes(receipt.value.status));
let sound: PracticeSound | null = null, tail = Promise.resolve(), disposed = false;
function run(work: () => Promise<void>) {
  busy.value = true;
  tail = tail.then(async () => {
    try { error.value = ''; await work(); }
    catch (e) {
      error.value = e instanceof Error ? e.message : '同步失败，请重试';
      if (e instanceof ApiError && (e.status === 401 || e.code === 'AGREEMENT_VERSION_CHANGED')) {
        authenticated.value = false; selected.value = undefined;
        agreements.value = await loadAgreements().catch(() => []);
      }
    } finally { busy.value = false; }
  });
  return tail;
}
async function all<T>(path: string) {
  const items: T[] = [];
  for (let page=1;;page++) {
    const result = await get<Page<T>>(path+'?pageSize=50&page='+page);
    items.push(...result.items);
    if (items.length >= result.total || !result.items.length) return items;
  }
}
async function load() {
  if (props.mode === 'guide') {
    if (!props.guideId) return;
    guide.value = await get<Meditation>('/meditations/'+encodeURIComponent(props.guideId));
  } else noises.value = await all<Noise>('/noises');
  authenticated.value = !!session();
  if (authenticated.value) {
    if (props.mode === 'mix') selected.value = await get<Preset>('/me/mix-presets/'+encodeURIComponent(props.playTarget.id));
    if (!mixing.value) daily.value = await todayStats();
  } else {
    selected.value = undefined; daily.value = undefined;
    // #ifdef MP-WEIXIN
    agreements.value = await loadAgreements();
    // #endif
  }
}
function login() { void run(async () => { await loginWithConsent(agreements.value); agreements.value=[]; await preparePlayer(); }); }
let launched = false;
async function preparePlayer() {
  await load();
  const target = props.playTarget;
  if (!target || !props.visible || disposed || launched || !authenticated.value) return;
  planned.value = String(target.seconds);
  background.value = target.background;
  if (props.mode === 'mix') {
    if (!selected.value) throw Error('这份混音配方已不可用，请返回重新选择');
    tracks.value = selected.value.tracks.map(t => ({...t}));
  }
  launched = true;
  try { await start(); }
  catch (error) { launched = false; throw error; }
}
const playerCourse = computed(() => ({
  id: props.playTarget?.id || '',
  title: finished.value && mixing.value ? '助眠已完成' : guide.value?.title || selected.value?.title || (mixing.value ? '我的环境音' : '引导练习'),
  coverUrl: mixing.value ? '/static/prototype/6f54511a47d6.jpg' : demoMediaUrl(guide.value?.coverUrl || '/static/prototype/4ddf17d53d3d.jpg'),
  totalSeconds: props.playTarget?.seconds || 0,
}));
async function start() {
  const seconds=Number(planned.value);
  if (!Number.isSafeInteger(seconds) || seconds<1) throw Error('请输入正整数秒数');
  const mix=props.mode==='mix';
  if (mix && !selected.value) throw Error('请先保存当前配方');
  if (mix && !tracks.value.some(t=>t.volume>0)) throw Error('请至少开启一条音轨');
  if (!mix && !guide.value) throw Error('请先选择引导音频');
  sound?.dispose();
  sound=new PracticeSound((v,r)=>{
    voices.value = v;
    receipt.value = r;
    if (mixing.value) mixPosition.value = sound?.mixPosition || 0;
  },message=>{error.value=message;},props.mode==='guide' && background.value, playing=>{
    if (!busy.value && !disposed && ((playing && sound?.status==='paused') || (!playing && sound?.status==='active'))) {
      void run(()=>checkpoint(playing?'resume':'pause'));
    }
  });
  const names=new Map<string,string>(noises.value.map(n=>[n.id,n.title]));
  if (guide.value) names.set(guide.value.id,guide.value.title);
  await sound.start({kind:mix?'noise':'guided',plannedSeconds:seconds,tracks:mix?tracks.value:[],
    ...(mix?{mixPresetId:selected.value!.id}:{meditationId:guide.value!.id})},names);
}
async function checkpoint(action:'pause'|'resume'|'finish'|'abandon'|'heartbeat') {
  if (!sound) return;
  if (action!=='heartbeat' && action!=='resume') sound.pauseNative();
  await sound.checkpoint(action);
  if (action==='resume') { await sound.renew(); sound.playNative(); }
  if (action!=='heartbeat' && !mixing.value) daily.value=await todayStats();
}
function sync() {
  void run(async()=>{
    if (sound) {
      sound.pauseNative();
      await sound.retry();
      if (sound.status==='active') await checkpoint('pause');
    }
    await preparePlayer();
  });
}
const ticker=setInterval(()=>{
  if (busy.value || error.value || (!props.visible && !sound?.background) || !sound || sound.status!=='active') return;
  const audible=voices.value.filter(v=>!v.muted && !v.stopped);
  const plannedSeconds = receipt.value!.plannedSeconds;
  const ended = audible.length > 0 && audible.every(v => !v.playing && v.position > 0 &&
    v.position >= (guide.value?.durationSeconds || noises.value.find(n => n.id === v.id)?.durationSeconds || Infinity));
  if (ended || (!mixing.value && audible.length && audible.every(v => v.position >= plannedSeconds))) {
    void run(() => checkpoint('finish'));
  } else if (mixing.value && sound.mixPosition >= plannedSeconds) {
    void run(async () => {
      await checkpoint('heartbeat');
      if (receipt.value!.creditedSeconds >= plannedSeconds) await checkpoint('finish');
      else await sound?.renew();
    });
  } else if (sound.due) void run(async()=>{await checkpoint('heartbeat');await sound?.renew();});
},200);
watch(()=>[props.visible,props.guideId],()=>{
  if (props.visible) void run(props.playTarget && !launched ? preparePlayer : load);
  else if (!sound?.background) { sound?.pauseNative(); void run(async()=>{if(sound?.status==='active')await checkpoint('pause');}); }
},{immediate:true});
onBeforeUnmount(()=>{
  if (disposed) return;
  disposed=true; clearInterval(ticker); sound?.pauseNative();
  void run(async()=>{ try { if(sound?.status==='active'||sound?.status==='paused') await checkpoint('abandon'); }finally{sound?.dispose();} });
});
function togglePlayback() {
  if (!busy.value && ongoing.value) void run(()=>checkpoint(receipt.value?.status==='active' ? 'pause' : 'resume'));
}
</script>
<template>
  <PlayerScene embedded-practice from-home :course="playerCourse"
    :transport="{ playing: mixing ? receipt?.status === 'active' : playing, position, sleepMinutes: 0 }" :practice-playing="playing"
    :source-label="mixing ? mixSubtitle : '引导练习'" :sleep-controls="mixing ? (ongoing ? 'transport' : 'summary') : undefined"
    :toggle-label="mixing ? (receipt?.status === 'paused' ? '继续助眠' : '暂停助眠') : undefined"
    :toggle-disabled="busy || !ongoing" @toggle="togglePlayback">
    <view v-if="mixing" class="sleep-actions">
      <view v-if="error" role="alert" class="sleep-message"><text>{{ error }}</text><button @tap="sync" :disabled="busy">重试</button></view>
      <view v-if="!authenticated && !busy" class="sleep-message">
        <text v-for="a in agreements" :key="a.type">{{ a.title }} · {{ a.content }}</text>
        <button v-if="agreements.length === 2" @tap="login">同意以上协议并微信登录</button>
        <text v-else>请在微信小程序登录后练习</text>
      </view>
      <view v-if="ongoing" class="sleep-tools">
        <button class="sleep-tool track-settings" @tap="showTracks = true" aria-label="混音设置"><AppIcon asset="fas-music-a8c5bd" /><text>混音设置</text></button>
        <button class="sleep-tool finish" :disabled="busy" @tap="run(() => checkpoint('finish'))"><AppIcon asset="fas-check-3fb3a3" /><text>结束助眠</text></button>
      </view>
      <button v-if="finished" class="sleep-return" @tap="returnToMixer">返回选音</button>
      <view v-if="showTracks && ongoing" class="sound-overlay">
        <view class="sound-scrim" @tap="showTracks = false" />
        <view class="sound-panel" role="dialog" aria-label="混音设置">
          <view class="sound-heading"><text>混音设置</text><button @tap="showTracks = false">收起</button></view>
          <view v-for="v in voices" :key="v.id" class="sound-row">
            <text>{{ v.title }}</text>
            <text v-if="v.stopped" class="sound-stopped">已停止</text>
            <text v-else-if="receipt?.status === 'paused'" class="sound-stopped">{{ v.muted ? '已静音' : '音量 ' + Math.round(v.volume * 100) + '%' }}</text>
            <template v-else>
              <button :disabled="busy" @tap="run(() => sound!.toggle(v.id,false))">{{ v.muted ? '取消静音' : '静音' }}</button>
              <button :disabled="busy" @tap="run(() => sound!.toggle(v.id,true))">停止此轨</button>
            </template>
          </view>
        </view>
      </view>
    </view>
    <view v-else class="practice-controls">
      <text v-if="error" role="alert">{{ error }}</text><button v-if="error" :disabled="busy" @click="sync">重新同步</button>
      <view v-if="!authenticated && !busy"><text v-for="a in agreements" :key="a.type">{{a.title}} · {{a.content}}</text>
        <button v-if="agreements.length===2" @click="login">同意以上协议并微信登录</button><text v-else>请在微信小程序登录后练习</text></view>
      <text v-if="busy && !receipt">正在准备音频…</text>
        <view v-if="receipt" class="receipt">{{ {active:'进行中',paused:'已暂停',completed:'已完成',abandoned:'已放弃'}[receipt.status] }} · 已计入 {{receipt.creditedSeconds}} 秒</view>
        <view v-for="v in voices" :key="v.id" class="voice">
          <text>{{v.title}} · {{v.stopped?'已停止':v.muted?'静音':v.playing?'播放中':'已暂停'}} · {{Math.floor(v.position)}} 秒 · {{Math.round(v.volume*100)}}%</text>
          <template v-if="ongoing && receipt?.status==='active' && mode==='mix' && !v.stopped"><button :disabled="busy" class="mute" @click="run(()=>sound!.toggle(v.id,false))">{{v.muted?'取消静音':'静音'}}</button><button :disabled="busy" class="stop-track" @click="run(()=>sound!.toggle(v.id,true))">停止此轨</button></template>
        </view>
        <view v-if="ongoing">
          <button v-if="receipt?.status==='active'" class="pause" :disabled="busy" @click="run(()=>checkpoint('pause'))">暂停练习</button>
          <button v-else class="resume" :disabled="busy" @click="run(()=>checkpoint('resume'))">恢复练习</button>
          <button class="finish" :disabled="busy" @click="run(()=>checkpoint('finish'))">完成练习</button>
        </view><text v-if="daily" class="stats">{{daily.from}} 上海 · 有效 {{daily.totalSeconds}} 秒 · 完成 {{daily.completedSessions}} 次</text>
    </view>
  </PlayerScene>
</template>
<style scoped>
.practice-controls {width:100%;max-width:335px;text-align:center;color:#c8e3db}.practice-controls text{display:block;margin:10px 0}.practice-controls button{margin:10px auto;padding:4px 16px;border-radius:14px;background:#a9dcc9;color:#123c33;font-size:15px}
.sleep-actions { width:100%; max-width:335px; text-align:center; color:#bcd5cf; }
.sleep-tools { display:flex; justify-content:center; gap:34px; margin-top:22px; }
.sleep-tool { display:flex; flex-direction:column; align-items:center; justify-content:center; gap:6px; min-height:52px; min-width:64px; font-size:19px; color:#bcd5cf; }
.sleep-tool text { font-size:12px; }
.sleep-return { margin:30px auto 0; min-width:164px; padding:13px 28px; border-radius:28px; background:linear-gradient(105deg,#3fb3a3,#6fcabb); color:#102d2a; font-weight:600; }
.sleep-message { margin:18px 0; }.sleep-message text { display:block; }.sleep-message button { padding:10px; color:#9ae0d4; }
.sound-overlay,.sound-scrim { position:fixed; inset:0; z-index:65; }.sound-scrim { background:rgba(5,18,22,.55); }
.sound-panel { position:absolute; z-index:66; bottom:0; left:0; right:0; max-height:65vh; overflow:auto; padding:18px 22px max(22px,env(safe-area-inset-bottom)); border-radius:24px 24px 0 0; background:#193632; text-align:left; }
.sound-heading,.sound-row { display:flex; gap:10px; align-items:center; justify-content:space-between; }
.sound-heading { color:#fff; font-size:18px; font-weight:600; }.sound-row { min-height:54px; border-top:1px solid rgba(255,255,255,.1); }
.sound-row > text:first-child { flex:1; }.sound-panel button { min-height:44px; font-size:13px; color:#9bdfd4; }.sound-panel button[disabled],.sound-stopped { color:#a0afa9; }
</style>

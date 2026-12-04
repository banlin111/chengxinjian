<script setup lang="ts">
import { computed, ref, onBeforeUnmount, watch } from 'vue';
import type { Agreement, Page, Practice, Meditation, Noise, MixTrack, PracticeStats } from '../../../../contracts/models';
import { practiceAudioRoute } from '../services/media-route';
import PlayerScene from './PlayerScene.vue';
import { demoMediaUrl } from '../services/media-origin';
import PageShell from './PageShell.vue';
import { get, request, session, ApiError } from '../services/http';
import { loadAgreements, loginWithConsent, operationId } from '../services/course-session';
import { PracticeSound, type Voice } from '../services/practice-sound';
import { todayStats } from '../services/timer-practice';

type Preset = { id: string; title: string; tracks: MixTrack[]; version: number };
const props = defineProps<{ mode: 'list' | 'mix' | 'guide'; guideId?: string; visible: boolean; playTarget?: { id: string; seconds: number; background: boolean } }>();
const background = ref(false);
const list = ref<Meditation[]>([]), noises = ref<Noise[]>([]), guide = ref<Meditation>();
const presets = ref<Preset[]>([]), selected = ref<Preset>(), tracks = ref<MixTrack[]>([]);
const title = ref('我的环境音'), planned = ref('20'), error = ref(''), busy = ref(false), authenticated = ref(false);
const agreements = ref<Agreement[]>([]), voices = ref<Voice[]>([]), receipt = ref<Practice | null>(null), daily = ref<PracticeStats>();
const ongoing = computed(() => receipt.value && ['active','paused'].includes(receipt.value.status));
let sound: PracticeSound | null = null, tail = Promise.resolve(), disposed = false;
let saveKey = '', saveBody = '';
function run(work: () => Promise<void>) {
  busy.value = true;
  tail = tail.then(async () => {
    try { error.value = ''; await work(); }
    catch (e) {
      error.value = e instanceof Error ? e.message : '同步失败，请重试';
      if (e instanceof ApiError && (e.status === 401 || e.code === 'AGREEMENT_VERSION_CHANGED')) {
        authenticated.value = false; presets.value = []; selected.value = undefined;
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
  if (props.mode === 'list') { list.value = await all<Meditation>('/meditations'); return; }
  if (props.mode === 'guide') {
    if (!props.guideId) return;
    guide.value = await get<Meditation>('/meditations/'+encodeURIComponent(props.guideId));
  } else noises.value = await all<Noise>('/noises');
  authenticated.value = !!session();
  if (authenticated.value) {
    if (props.mode === 'mix') presets.value = await all<Preset>('/me/mix-presets');
    daily.value = await todayStats();
  } else {
    presets.value = []; selected.value = undefined; daily.value = undefined;
    // #ifdef MP-WEIXIN
    agreements.value = await loadAgreements();
    // #endif
  }
}
function login() { void run(async () => { await loginWithConsent(agreements.value); agreements.value=[]; await preparePlayer(); }); }
function choose(p: Preset) { selected.value=p; tracks.value=p.tracks.map(t=>({...t})); title.value=p.title; }
function toggle(n: Noise) {
  if (tracks.value.some(t=>t.noiseId===n.id)) tracks.value=tracks.value.filter(t=>t.noiseId!==n.id);
  else if (tracks.value.length < 5) tracks.value=[...tracks.value,{noiseId:n.id,volume:0.5}];
  else error.value='最多选择五条音轨';
}
function volume(id: string, percent: number) { tracks.value=tracks.value.map(t=>t.noiseId===id?{...t,volume:percent/100}:t); }
function percent(id: string) { return Math.round(100*(tracks.value.find(t=>t.noiseId===id)?.volume || 0)); }
function save() {
  void run(async () => {
    const body = {title:title.value.trim(),tracks:tracks.value};
    if (!body.title || !body.tracks.length) throw Error('请输入配方名称并选择音轨');
    const signature=JSON.stringify(body);
    if (saveBody!==signature || !saveKey) { saveBody=signature; saveKey=operationId(); }
    const saved=selected.value ? await request<Preset>('PUT','/me/mix-presets/'+selected.value.id,{...body,version:selected.value.version})
      : await request<Preset>('POST','/me/mix-presets',body,saveKey);
    choose(saved); saveKey=''; presets.value=await all<Preset>('/me/mix-presets');
  });
}
const dirty = computed(()=>!selected.value || JSON.stringify(tracks.value)!==JSON.stringify(selected.value.tracks) || title.value.trim()!==selected.value.title);
let launched = false;
let opening = false;
async function openPlayer() {
  if (opening) return;
  const seconds = Number(planned.value);
  if (!Number.isSafeInteger(seconds) || seconds < 1) throw Error('请输入正整数秒数');
  const mix = props.mode === 'mix';
  if (mix && (dirty.value || !tracks.value.some(t => t.volume > 0))) throw Error('请保存配方并至少开启一条音轨');
  const id = mix ? selected.value?.id : guide.value?.id;
  if (!id) throw Error('找不到所选音频，请重新选择');
  opening = true;
  try {
    await uni.navigateTo({url:practiceAudioRoute(mix ? 'mix' : 'guide', id, seconds, background.value)});
  } finally { opening = false; }
}
async function preparePlayer() {
  await load();
  const target = props.playTarget;
  if (!target || !props.visible || disposed || launched || !authenticated.value) return;
  planned.value = String(target.seconds);
  background.value = target.background;
  if (props.mode === 'mix') {
    const preset = presets.value.find(p => p.id === target.id);
    if (!preset) throw Error('这份混音配方已不可用，请返回重新选择');
    choose(preset);
  }
  launched = true;
  try { await start(); }
  catch (error) { launched = false; throw error; }
}
const playerCourse = computed(() => ({
  id: props.playTarget?.id || '',
  title: guide.value?.title || selected.value?.title || (props.mode === 'mix' ? '环境音混音' : '引导练习'),
  coverUrl: demoMediaUrl(guide.value?.coverUrl || noises.value.find(n => tracks.value.some(t => t.noiseId === n.id))?.coverUrl || '/static/prototype/4ddf17d53d3d.jpg'),
  totalSeconds: props.playTarget?.seconds || 0,
}));
async function start() {
  const seconds=Number(planned.value);
  if (!Number.isSafeInteger(seconds) || seconds<1) throw Error('请输入正整数秒数');
  const mix=props.mode==='mix';
  if (mix && (dirty.value || !selected.value)) throw Error('请先保存当前配方');
  if (mix && !tracks.value.some(t=>t.volume>0)) throw Error('请至少开启一条音轨');
  if (!mix && !guide.value) throw Error('请先选择引导音频');
  sound?.dispose();
  sound=new PracticeSound((v,r)=>{voices.value=v;receipt.value=r;},message=>{error.value=message;},props.mode==='guide' && background.value, playing=>{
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
  if (action!=='heartbeat') daily.value=await todayStats();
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
  if (audible.length && audible.every(v=>v.position >= receipt.value!.plannedSeconds || (!v.playing && v.position>0 && v.position >= (guide.value?.durationSeconds || noises.value.find(n=>n.id===v.id)?.durationSeconds || Infinity)))) {
    void run(()=>checkpoint('finish'));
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
function detail(id:string) { uni.navigateTo({url:'/pages/meditation-detail/index?id='+encodeURIComponent(id)}); }
function mixer() { uni.navigateTo({url:'/pages/mixer/index'}); }
</script>
<template>
  <PlayerScene v-if="playTarget" embedded-practice :course="playerCourse" from-home :source-label="mode==='guide'?'引导练习':'环境音混音'" :practice-playing="voices.some(v=>v.playing)">
    <view class="practice-controls">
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
  <PageShell v-else home><view class="audio-page">
    <text class="title">{{ mode==='mix'?'环境音混音':mode==='guide'?guide?.title:'引导冥想' }}</text>
    <text v-if="error" class="err" role="alert">{{ error }}</text><button v-if="error" class="sync" :disabled="busy" @click="sync">重新同步</button>
    <template v-if="mode==='list'">
      <button v-for="m in list" :key="m.id" class="guide-row" @click="detail(m.id)">{{ m.title }} · {{ m.durationSeconds }} 秒</button>
      <text v-if="!list.length && !busy && !error">暂无已发布的引导音频</text><button class="mixer-link" @click="mixer">环境音混音</button>
    </template>
    <template v-else>
      <text v-if="guide" class="detail" selectable>{{ guide.summary }}</text>
      <view v-if="!ongoing && mode==='mix'">
        <view v-for="n in noises" :key="n.id" class="track">
          <button class="choose" :disabled="busy || !n.access.allowed" @click="toggle(n)">{{tracks.some(t=>t.noiseId===n.id)?'移除':'添加'}} {{ n.title }}</button>
          <view v-if="tracks.some(t=>t.noiseId===n.id)"><text>音量 {{ percent(n.id) }}%</text><slider :value="percent(n.id)" @change="volume(n.id,$event.detail.value)" /></view>
        </view>
        <text v-if="!noises.length && !busy && !error">暂无已发布的环境音</text>
        <template v-if="authenticated">
          <text class="heading">我的配方</text><button v-for="p in presets" :key="p.id" class="preset" :disabled="busy" @click="choose(p)">{{ p.title }}</button>
          <input v-model="title" placeholder="配方名称" maxlength="80" />
          <button class="save" :disabled="busy" @click="save">{{selected?'更新配方':'保存配方'}}</button>
          <button v-if="selected" :disabled="busy" @click="selected=undefined; title='我的环境音'">另建配方</button>
        </template>
      </view>
      <view v-if="!authenticated"><view v-for="a in agreements" :key="a.type" class="detail"><text>{{a.title}}</text><text>{{a.content}}</text></view>
        <button v-if="agreements.length===2" :disabled="busy" class="consent" @click="login">同意以上两份协议并微信登录</button><text v-else>请在微信小程序登录后练习</text></view>
      <template v-if="authenticated">
        <view v-if="!ongoing">
          <!-- #ifdef MP-WEIXIN -->
          <button v-if="mode==='guide'" class="background" :disabled="busy" @click="background=!background">{{background?'单轨后台播放':'前台播放'}} · 切换模式</button>
          <!-- #endif -->
          <label>计划时长（秒）<input v-model="planned" type="number" maxlength="10"/></label>
          <button class="start" :disabled="busy || (mode==='mix' && dirty)" @click="run(openPlayer)">开始{{mode==='mix'?'配方':'引导'}}练习</button></view>
      </template>
    </template>
  </view></PageShell>
</template>
<style scoped>
.practice-controls {width:100%;max-width:335px;text-align:center;color:#c8e3db}.practice-controls text{display:block;margin:10px 0}.practice-controls button{margin:10px auto;padding:4px 16px;border-radius:14px;background:#a9dcc9;color:#123c33;font-size:15px}
.audio-page {padding:calc(var(--top) + 10px) 20px 80px;color:var(--text,#fff);}
.title,.heading,.detail text,.detail,.stats,.receipt,.audio-page label {display:block;margin:12px 0;}
.title {font-size:24px;font-weight:700;}
.detail {font-size:14px;overflow-wrap:anywhere;}
.audio-page button {margin:8px 0;font-size:14px;}
.track,.voice {border-bottom:1px solid currentColor;padding:8px 0;}
.audio-page input {border-bottom:1px solid currentColor;padding:6px;margin:8px 0;}
</style>

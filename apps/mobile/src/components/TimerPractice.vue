<script setup lang="ts">
import ScreenFrame from './ScreenFrame.vue';
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import type { Agreement, Bootstrap, Practice, PracticeEvent, PracticeStats } from '../../../../contracts/models';
import { loadAgreements, loadBootstrap, loginWithConsent } from '../services/course-session';
import { ApiError } from '../services/http';
import { catalogGet as get, hasSession as session } from '../services/user-session';
import { inTimerOrder, timerAccount, timerHistory, todayStats } from '../services/timer-practice';

const props = defineProps<{ visible: boolean }>();
const timer = ref<Practice | null>(null);
const stats = ref<PracticeStats | null>(null);
const records = ref<Practice[]>([]);
const total = ref(0), page = ref(1), planned = ref('300');
const rules = ref<Bootstrap['practiceRules'] | null>(null);
const agreements = ref<Agreement[]>([]);
const error = ref(''), busy = ref(false), ready = ref(false);
const names = { active: '进行中', paused: '已暂停', completed: '已完成', abandoned: '已放弃' };
const kinds = { timer: '定时静坐', noise: '白噪音', guided: '引导冥想' };
const ongoing = computed(() => timer.value && ['active', 'paused'].includes(timer.value.status));
let account: Awaited<ReturnType<typeof timerAccount>> | null = null;
let interval: ReturnType<typeof setInterval> | undefined;
let activeFrom = 0;
const now = ref(Date.now());
const elapsed = computed(() => timer.value?.status === 'active' && activeFrom
  ? Math.max(0, Math.floor(now.value / 1000) - Math.floor(activeFrom / 1000)) : 0);
const remaining = computed(() => Math.max(0, (timer.value?.plannedSeconds || 0) - (timer.value?.creditedSeconds || 0) - elapsed.value));
function shanghaiTime(value: string) { return new Date(Date.parse(value) + 8 * 3600000).toISOString().replace('T', ' ').slice(0, 19); }
function clock(seconds: number) { return Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0'); }
async function readRecords(number = 1) {
  const [list, daily] = await Promise.all([timerHistory(number), todayStats()]);
  records.value = list.items; page.value = number; total.value = list.total; stats.value = daily;
}
function tick() {
  now.value = Date.now();
  if (!props.visible || busy.value || !ready.value || timer.value?.status !== 'active' || !activeFrom) return;
  if (remaining.value === 0) action('finish');
  else if (elapsed.value >= timer.value.heartbeatSeconds) action('heartbeat');
}
function run(task: () => Promise<void>) {
  busy.value = true;
  return inTimerOrder(async () => {
    try { await task(); }
    catch (e) {
      ready.value = false;
      error.value = e instanceof Error ? e.message : '同步失败，请重试';
      if (e instanceof ApiError && (e.status === 401 || e.code === 'AGREEMENT_VERSION_CHANGED')) {
        account = null; timer.value = null; records.value = []; stats.value = null;
        agreements.value = await loadAgreements().catch(() => []);
      }
    } finally { busy.value = false; }
  });
}
async function update(action: PracticeEvent['action'], at: number) {
  if (!timer.value || !account) return;
  const delta = timer.value.status === 'active' && activeFrom
    ? Math.max(0, Math.floor(at / 1000) - Math.floor(activeFrom / 1000)) : 0;
  timer.value = await account.event(timer.value, action, at, delta);
  activeFrom = timer.value.status === 'active' ? at : 0;
  now.value = Date.now();
  if (action !== 'heartbeat') await readRecords();
}
function action(kind: PracticeEvent['action']) {
  if (busy.value || !ready.value) return;
  const at = Date.now();
  void run(() => update(kind, at));
}
async function load() {
  ready.value = false; error.value = ''; activeFrom = 0;
  // #ifdef MP-WEIXIN
  try { rules.value = (await loadBootstrap()).practiceRules; }
  catch { rules.value = null; error.value = '练习规则加载失败，请重新同步'; }
  // #endif
  if (!session()) {
    timer.value = null; stats.value = null; records.value = []; account = null;
    // #ifdef MP-WEIXIN
    agreements.value = await loadAgreements();
    // #endif
    return;
  }
  account = await timerAccount();
  timer.value = await account.restore();
  // A killed client has no reliable foreground interval to claim.
  if (timer.value?.status === 'active') await update('pause', Date.now());
  else await readRecords();
  ready.value = true;

}
function reload() { void run(load); }
function login() {
  if (busy.value) return;
  void run(async () => { await loginWithConsent(agreements.value); agreements.value = []; await load(); });
}
function start() {
  const seconds = Number(planned.value);
  // #ifdef MP-WEIXIN
  if (!rules.value) { error.value = '练习规则加载失败，请重新同步'; return; }
  // #endif
  if (!Number.isSafeInteger(seconds) || seconds < 1) { error.value = '请输入有效的正整数秒数'; return; }
  if (rules.value && (seconds < rules.value.minTimerSeconds || seconds > rules.value.maxTimerSeconds)) {
    error.value = `请输入 ${rules.value.minTimerSeconds} 至 ${rules.value.maxTimerSeconds} 秒之间的时长`;
    return;
  }
  if (!account || ongoing.value || !ready.value || busy.value) return;
  void run(async () => {
    error.value = '';
    timer.value = await account!.start(seconds);
    now.value = activeFrom = Date.now();
    await readRecords();
  });
}
function select(record: Practice) {
  if (busy.value || !ready.value || !account || ongoing.value || record.kind !== 'timer') return;
  void run(async () => { account!.select(record.id); await load(); });
}
function stopClock() {
  clearInterval(interval);
  const at = Date.now();
  void run(async () => {
    if (ready.value && timer.value?.status === 'active') await update('pause', at);
    activeFrom = 0;
  });
}
watch(() => props.visible, visible => {
  if (visible) { reload(); clearInterval(interval); interval = setInterval(tick, 250); }
  else stopClock();
}, { immediate: true });
onBeforeUnmount(stopClock);
function openGuides() { uni.switchTab({url:'/pages/meditation/index', fail:()=>{error.value='未能打开冥想目录，请重试';}}); }
function openMixer() { uni.navigateTo({url:'/pages/mixer/index', fail:()=>{error.value='未能打开混音，请重试';}}); }
</script>

<template>
  <ScreenFrame :screen="0"><view class="timer-page">
    <text class="title">定时静坐</text>
    <view class="audio-links"><button @click="openGuides">引导冥想</button><button @click="openMixer">环境音混音</button></view>
    <text v-if="error" class="notice" role="alert">{{ error }}</text>
    <button v-if="error" :disabled="busy" class="retry" @click="reload">重新同步</button>
    <view v-if="agreements.length" class="panel">
      <view v-for="item in agreements" :key="item.type" class="document">
        <text class="heading">{{ item.title }}</text><text>{{ item.content }}</text>
      </view>
      <button class="consent" :disabled="busy" @click="login">同意以上两份协议并微信登录</button>
    </view>
    <text v-else-if="!ready && !error && !busy" class="notice">请在微信小程序中登录，查看本人的练习记录。</text>
    <template v-if="ready || timer">
      <view v-if="timer" class="panel">
        <text class="status">{{ names[timer.status] }}</text>
        <text class="countdown" v-if="ongoing">{{ clock(remaining) }}</text>
        <text class="receipt">已计入 {{ timer.creditedSeconds }} 秒 · 计划 {{ timer.plannedSeconds }} 秒</text>
        <view v-if="ongoing" class="actions">
          <button v-if="timer.status === 'active'" class="pause" :disabled="busy || !ready" @click="action('pause')">暂停</button>
          <button v-else class="resume" :disabled="busy || !ready" @click="action('resume')">恢复</button>
          <button class="finish" :disabled="busy || !ready" @click="action('finish')">完成</button>
          <button class="abandon" :disabled="busy || !ready" @click="action('abandon')">放弃</button>
        </view>
      </view>
      <view v-if="!ongoing" class="panel">
        <label>定时静坐 · 计划时长（秒）<input v-model="planned" type="number" maxlength="10" class="duration" /></label>
        <button class="start" :disabled="busy || !ready" @click="start">开始练习</button>
      </view>
      <view v-if="stats" class="panel">
        <text class="heading">今日练习 · 上海时间</text>
        <text class="stats">{{ stats.from }} · 有效 {{ stats.totalSeconds }} 秒 · 完成 {{ stats.completedSessions }} 次</text>
      </view>
      <view class="panel">
        <text class="heading">本人练习记录</text>
        <text v-if="!total">暂无记录</text>
        <view v-for="item in records" :key="item.id" class="history-row">
          <text>{{ shanghaiTime(item.startedAt) }} 上海 · {{ kinds[item.kind] }}</text>
          <text>{{ names[item.status] }} · {{ item.creditedSeconds }} 秒</text>
          <button v-if="!ongoing && item.kind === 'timer' && ['active','paused'].includes(item.status)" :disabled="busy" @click="select(item)">打开练习</button>
        </view>
        <button v-if="page > 1" :disabled="busy" @click="run(() => readRecords(page - 1))">上一页</button>
        <button v-if="page * 10 < total" :disabled="busy" @click="run(() => readRecords(page + 1))">下一页</button>
      </view>
    </template>
  </view></ScreenFrame>
</template>

<style scoped>
.audio-links {display:flex;gap:10px}.audio-links button{flex:1}
.timer-page { padding: calc(var(--top) + 12px) 20px 80px; }
.title, .heading, .countdown, .status, .receipt, .stats, .document text, .history-row text { display: block; }
.title { font-size: 24px; font-weight: 700; }
.panel { padding: 16px; margin-top: 16px; border: 1px solid var(--line); border-radius: 16px; background:var(--surface); }
.heading, .status { font-weight: 600; margin-bottom: 6px; }
.countdown { font-size: 40px; font-variant-numeric: tabular-nums; }
.actions { display: flex; gap: 8px; }
.timer-page button { margin: 10px 0 0; font-size: 14px; }
.actions button { flex: 1; }
.duration { margin: 8px 0; padding: 6px; border-bottom: 1px solid currentColor; }
.history-row, .document { margin: 10px 0; font-size: 14px; }
</style>

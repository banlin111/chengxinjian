<script setup lang="ts">
import PlayerScene from './PlayerScene.vue';
import type { PlayerTransitionState } from '../composables/usePlayerTransition';
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import type { Agreement, Bootstrap, Practice, PracticeEvent, PracticeStats } from '../../../../contracts/models';
import { loadAgreements, loadBootstrap, loginWithConsent } from '../services/course-session';
import { ApiError } from '../services/http';
import { catalogGet as get, hasSession as session } from '../services/user-session';
import { inTimerOrder, timerAccount, timerHistory, timerPresentation, todayStats } from '../services/timer-practice';

const props = defineProps<{ visible: boolean; transitionState?: PlayerTransitionState }>();
const emit = defineEmits<{ (event: 'close'): void }>();
const showRecords = ref(false);
const showDuration = ref(false);
const timer = ref<Practice | null>(null);
const stats = ref<PracticeStats | null>(null);
const records = ref<Practice[]>([]);
const total = ref(0), page = ref(1), planned = ref(String(timerPresentation.totalSeconds));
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
const duration = computed(() => ongoing.value ? timer.value!.plannedSeconds : Math.max(0, Number(planned.value) || 0));
const playerCourse = computed(() => ({ ...timerPresentation, totalSeconds: duration.value }));
const active = computed(() => timer.value?.status === 'active');
const toggleLabel = computed(() => active.value ? '暂停练习' : ongoing.value ? '恢复练习' : '开始计时');
const position = computed(() => ongoing.value ? duration.value - remaining.value : 0);
function toggleTimer() {
  if (ongoing.value) action(active.value ? 'pause' : 'resume');
  else start();
}
function shanghaiTime(value: string) { return new Date(Date.parse(value) + 8 * 3600000).toISOString().replace('T', ' ').slice(0, 19); }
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
  showDuration.value = false;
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
</script>

<template>
  <PlayerScene embedded-practice from-home :course="playerCourse" :transition-state="transitionState"
    :source-label="timer ? '练习打卡 · ' + names[timer.status] : '练习打卡'"
    :practice-playing="active" :transport="{playing: active, position, sleepMinutes: 0}"
    :toggle-label="toggleLabel" :toggle-disabled="busy || !ready" @toggle="toggleTimer" @close="emit('close')">
    <view class="timer-tools">
      <button v-if="ready && !ongoing" class="duration-toggle" @click="showDuration = !showDuration" :aria-expanded="showDuration">调整时长</button>
      <button v-if="ongoing" class="finish" :disabled="busy || !ready" @click="action('finish')">完成练习</button>
      <button v-if="ongoing" class="abandon" :disabled="busy || !ready" @click="action('abandon')">放弃练习</button>
      <button v-if="ready" class="history-toggle" @click="showRecords = !showRecords" :aria-expanded="showRecords">练习记录</button>
    </view>
    <view v-if="showDuration && ready && !ongoing" class="panel">
      <label>计划时长（秒）<input v-model="planned" type="number" maxlength="10" class="duration" /></label>
    </view>
    <text v-if="error" class="notice" role="alert">{{ error }}</text>
    <button v-if="error" :disabled="busy" class="retry" @click="reload">重新同步</button>
    <view v-if="agreements.length" class="panel">
      <view v-for="item in agreements" :key="item.type" class="document">
        <text class="heading">{{ item.title }}</text><text>{{ item.content }}</text>
      </view>
      <button class="consent" :disabled="busy" @click="login">同意以上两份协议并微信登录</button>
    </view>
    <text v-else-if="!ready && !error && !busy" class="notice">请在微信小程序中登录，查看本人的练习记录。</text>
    <view v-if="showRecords && ready" class="records">
      <text v-if="timer" class="receipt">{{ names[timer.status] }} · 已计入 {{ timer.creditedSeconds }} 秒 · 计划 {{ timer.plannedSeconds }} 秒</text>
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
    </view>
  </PlayerScene>
</template>

<style scoped>
.timer-tools { display: flex; justify-content: center; gap: 18px; margin-top: 18px; }
.timer-tools button, .panel button, .retry { color: #bcd5cf; font-size: 13px; padding: 8px 0; }
.records, .panel { width: 100%; max-width: 335px; }
.panel { box-sizing: border-box; padding: 14px; margin-top: 12px; background: rgba(15,29,31,.8); border-radius: 14px; }
.heading, .stats, .document text, .history-row text { display: block; }
.heading { font-weight: 600; margin-bottom: 6px; }
.notice { margin-top: 10px; font-size: 13px; }
.duration { margin: 8px 0; padding: 6px; border-bottom: 1px solid currentColor; }
.history-row, .document { margin: 10px 0; font-size: 14px; }
</style>

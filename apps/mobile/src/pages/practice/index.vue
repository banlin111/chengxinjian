<script setup lang="ts">
import PlayerScene from '../../components/PlayerScene.vue';
import { usePlayerTransition } from '../../composables/usePlayerTransition';
import { computed, ref } from 'vue';
import { onShow, onHide } from '@dcloudio/uni-app';
import { config } from '../../config';
import { hasSession, catalogGet } from '../../services/user-session';
import TimerPractice from '../../components/TimerPractice.vue';
import { latestPractice, submitCheckin, todayStats, weekStart, timerPresentation } from '../../services/timer-practice';
import { loadBootstrap, operationId } from '../../services/course-session';
import type { PracticeStats } from '../../../../../contracts/models';

const daily = ref<PracticeStats | null>(null);
const monday = ref(0);
const week = ref<PracticeStats | null>(null);
const calendarError = ref(false);
const eligibleSession = ref('');
const threshold = ref(0);
const submitting = ref(false);
const checkedToday = computed(() => !!daily.value?.daily.some(day => day.date === daily.value?.from && day.checkedIn));
const calendarCaption = computed(() => {
  if (config.useMock) return '再坚持 1 天解锁 7 天徽章';
  if (checkedToday.value) return '今日已打卡';
  if (!daily.value) return '登录后查看打卡记录';
  return threshold.value ? `今日有效练习 ${daily.value.totalSeconds} / ${threshold.value} 秒` : '本周打卡记录';
});
let pending: { day: string; session: string; key: string } | undefined;
let readVersion = 0;
async function readCalendar() {
  const version = ++readVersion;
  daily.value = week.value = null;
  eligibleSession.value = '';
  calendarError.value = false;
  if (config.useMock || !hasSession()) return;
  try {
    let ruleSeconds = Promise.resolve(0);
    // #ifdef MP-WEIXIN
    ruleSeconds = loadBootstrap().then(result => result.practiceRules.checkinSeconds).catch(() => 0);
    // #endif
    const [stats, latest, seconds] = await Promise.all([todayStats(), latestPractice(), ruleSeconds]);
    if (version !== readVersion) return;
    daily.value = stats;
    eligibleSession.value = latest?.checkinEligible ? latest.id : '';
    threshold.value = seconds;
    const from = weekStart(stats.from);
    monday.value = Date.parse(from + 'T00:00:00Z');
    const result = await catalogGet<PracticeStats>('/me/practice/stats?from=' + from + '&to=' + stats.from);
    if (version === readVersion) week.value = result;
  } catch { if (version === readVersion) calendarError.value = true; }
}
async function checkIn() {
  const session = eligibleSession.value;
  const day = daily.value?.from;
  if (submitting.value || checkedToday.value || !session || !day) return;
  submitting.value = true;
  try {
    if (!pending || pending.day !== day || pending.session !== session) {
      pending = { day, session, key: operationId() };
    }
    const receipt = await submitCheckin(session, pending.key);
    pending = undefined;
    uni.showToast({ title: receipt.alreadyCheckedIn ? '今日已打卡' : '打卡成功', icon: 'success' });
    await readCalendar();
  } catch (error) {
    uni.showToast({ title: error instanceof Error ? error.message : '打卡失败，请重试', icon: 'none' });
    await readCalendar();
  } finally {
    submitting.value = false;
  }
}
onShow(readCalendar);
const days = computed(() => Array.from('一二三四五六日', (label, i) => {
  const date = new Date(monday.value + i * 86400000).toISOString().slice(0, 10);
  return { label, checked: config.useMock ? i < 6 : !!week.value?.daily.some(d => d.date === date && d.checkedIn),
    today: config.useMock ? i === 6 : date === daily.value?.from };
}));
import { sampleCourses } from '../../services/home';

import MotionButton from '../../components/MotionButton.vue';
import ScreenFrame from '../../components/ScreenFrame.vue';
import AppIcon from '../../components/AppIcon.vue';
import { useScreenPreview } from '../../composables/useScreenPreview';
const { busy: previewBusy, notice, action } = useScreenPreview(10);
const { state: playerTransition, busy: playerBusy, open: openPlayer, close: closePlayer } = usePlayerTransition(true);
const visible = ref(true);
onShow(() => { visible.value = true; });
onHide(() => { visible.value = false; });
function dismissPlayer() {
  closePlayer();
  if (!config.useMock) void readCalendar();
}
const busy = computed(() => previewBusy.value || playerBusy.value);
function openReport() { uni.navigateTo({ url: '/pages/report/index' }); }
function startPractice() {
  if (busy.value) return;
  openPlayer(config.useMock ? sampleCourses[0] : timerPresentation, { from: 'practice', label: '练习打卡', selector: '#practice-player-origin', artwork: false });
}
</script>

<template>
  <!-- #ifdef MP-WEIXIN -->
  <page-meta :page-style="playerTransition.nativeOpen ? 'overflow:hidden' : ''" />
  <page-container v-if="playerTransition.nativeOpen" :show="playerTransition.nativeOpen" :duration="0" :overlay="false" :z-index="1000"
    custom-style="height:0;background:transparent;" @beforeleave="dismissPlayer" />
  <!-- #endif -->

<ScreenFrame :screen="10" primary gradient :live-account="!config.useMock">

<view class="u-z-20 u-px-5 screen-content relative" style="padding-top:calc(var(--top) + 0px)">
<view class="u-text-_20px_ u-font-bold">练习 · 打卡</view>

<view class="u-mt-3_5 u-rounded-2xl u-bg-gradient-to-br u-from-jade_40 u-to-pine_30 u-border u-border-jade_40 u-p-5 u-text-center relative u-overflow-hidden">
<view class="u-absolute u--bottom-10 u--left-10 u-w-32 u-h-32 u-rounded-full u-bg-jade_20 u-blur-2xl"></view>
<view class="u-text-_11px_ u-text-sage">连续打卡</view>
<view class="u-mt-1"><text class="u-text-_44px_ u-font-bold u-leading-none">{{ config.useMock ? 6 : daily?.streakDays ?? '—' }}</text><text class="u-text-_14px_ u-text-sage u-ml-1">天</text></view>
<MotionButton v-if="!config.useMock && eligibleSession && !checkedToday" class="legacy-action action-link u-text-_11px_ u-text-gold u-mt-2" feedback="link" aria-label="今日打卡" :busy="submitting" @click="checkIn"><AppIcon asset="fas-fire-e9c08a" /> {{ submitting ? '正在打卡…' : '今日打卡' }}</MotionButton>
<view v-else class="u-text-_11px_ u-text-gold u-mt-2"><AppIcon asset="fas-fire-e9c08a" /> {{ calendarCaption }}</view>

<view class="u-flex u-justify-between u-mt-4 u-px-1">
<view v-for="day in days" :key="day.label" class="u-flex u-flex-col u-items-center u-gap-1">
  <view class="u-w-8 u-h-8 u-rounded-full u-flex u-items-center u-justify-center u-text-_11px_" :class="day.checked ? 'u-bg-gold u-text-night' : 'u-border-2 u-border-dashed u-border-jade u-text-jade'">
    <AppIcon v-if="day.checked" asset="fas-check-0f1d1f" /><text v-else>{{ day.today ? '今' : '·' }}</text>
  </view><text class="u-text-_9px_ u-text-sage">{{ day.label }}</text>
</view>
</view>
</view>

<MotionButton v-if="calendarError" feedback="link" @click="readCalendar">周记录加载失败，重试</MotionButton>
<view v-if="config.useMock" class="u-mt-5">
<view class="u-flex u-items-end u-justify-between u-mb-2_5">
<view class="u-text-_16px_ u-font-bold">打卡里程碑</view>
<MotionButton @click="notice('打卡奖励', '奖励目录与领取入口已保留，正式资格以后端结果为准。')" aria-label="全部奖励" class="legacy-action action-link u-text-_11px_ u-text-sage ui-action" data-action="全部奖励" role="button" feedback="icon" :busy="busy">全部奖励 <AppIcon asset="fas-chevron-right-a8c5bd" class="u-text-_9px_"></AppIcon></MotionButton>
</view>
<view class="u-rounded-2xl u-bg-white_8 u-border u-border-white_10 u-p-4">
<view class="u-flex u-items-center u-justify-between u-text-_11px_">
<text class="u-text-sage">{{ config.useMock ? '21 天实物礼盒' : '练习奖励' }}</text><text class="u-text-gold u-font-semibold">{{ config.useMock ? '21/21 · 待领取' : '待开放' }}</text>
</view>
<view class="u-mt-2 u-h-2 u-rounded-full u-bg-white_15"><view v-if="config.useMock" class="u-h-2 u-rounded-full u-bg-gradient-to-r u-from-gold u-to-__D9A35C_ u-w-full"></view></view>
<view class="u-mt-3 u-flex u-items-center u-gap-3">
<image class="u-w-14 u-h-14 u-rounded-xl u-object-cover" mode="aspectFill" src="/static/prototype/8a960cbf7f31.jpg"/>
<view class="u-flex-1">
<view class="u-text-_12px_ u-font-semibold">{{ config.useMock ? '静心礼盒 · 颂钵+线香' : '奖励规则待确认' }}</view>
<view v-if="config.useMock" class="u-text-_10px_ u-text-sage u-mt-0_5">领取前需确认收货地址 · 演示</view>
</view>
<MotionButton :disabled="!config.useMock" @click='action("领取")' :aria-label="config.useMock ? '领取' : '待开放'" class="legacy-action action-label u-px-3_5 u-py-2 u-rounded-full u-bg-gradient-to-r u-from-gold u-to-__D9A35C_ u-text-night u-text-_11px_ u-font-bold ui-action" data-action="领取" role="button" feedback="icon" :busy="busy">{{ config.useMock ? '领取' : '待开放' }}</MotionButton>
</view>
</view>

</view>

<view v-if="config.useMock" class="u-mt-4 u-rounded-2xl u-bg-white_8 u-border u-border-white_10 u-p-3_5 u-flex u-items-center u-justify-between">
<MotionButton @click="notice('练习心得', '录制入口已预留，尚未申请麦克风权限或上传文件。')" aria-label="录制上传练习心得" class="legacy-action u-flex u-items-center u-gap-2_5 ui-action" data-action="录制上传练习心得" role="button" feedback="icon" :busy="busy">
<AppIcon asset="fas-coins-e9c08a" class="u-text-gold u-text-_17px_"></AppIcon>
<view><view class="u-text-_12px_ u-font-semibold">录制上传练习心得</view><view class="u-text-_10px_ u-text-sage u-mt-0_5">{{ config.useMock ? '审核通过得 200 积分' : '录制功能待开放' }}</view></view>
</MotionButton>
<AppIcon asset="fas-chevron-right-a8c5bd" class="u-text-_11px_ u-text-sage_60"></AppIcon>
</view>

<MotionButton v-if="!config.useMock && daily" class="practice-report" feedback="card" aria-label="查看静心报告" @click="openReport">
  <AppIcon asset="fas-chart-simple-3fb3a3" /><view class="report-copy"><text>静心报告</text><text class="report-caption">回看本周的练习与打卡</text></view><AppIcon asset="fas-chevron-right-a8c5bd" />
</MotionButton>
<view id="practice-player-origin"><MotionButton @click="startPractice" :aria-label="config.useMock ? '今日打卡 · 完成 21 分钟冥想' : '开始练习'" class="legacy-action action-label u-mt-4 u-w-full u-py-4 u-rounded-full u-bg-gradient-to-r u-from-jade u-to-__6FCABB_ u-text-_15px_ u-font-bold u-shadow-xl u-shadow-jade_40 ui-action" data-action="今日打卡 · 完成 21 分钟冥想" role="button" feedback="icon" :busy="busy"><AppIcon asset="fas-spa-ffffff" class="u-mr-1_5"></AppIcon>{{ config.useMock ? '今日打卡 · 完成 21 分钟冥想' : '开始练习' }}</MotionButton></view>
</view>

</ScreenFrame>
  <TimerPractice v-if="!config.useMock && playerTransition.nativeOpen" class="live-timer" :visible="visible" :transition-state="playerTransition" @close="dismissPlayer" />
  <PlayerScene v-else-if="playerTransition.nativeOpen || playerTransition.expansion" :transition-state="playerTransition" @close="closePlayer" />
</template>

<style scoped>
.practice-report { display:flex; width:100%; align-items:center; gap:14px; margin-top:20px; padding:16px; color:var(--muted); border:1px solid var(--line); border-radius:16px; background:var(--surface); text-align:left; }
.report-copy { flex:1; color:var(--text); font-weight:600; }.report-caption { display:block; margin-top:4px; font-size:12px; color:var(--muted); font-weight:400; }
</style>

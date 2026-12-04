<script setup lang="ts">
import { demoMediaUrl } from '../../services/media-origin';
import { computed, ref } from 'vue';
import { onHide, onLoad, onShow, onUnload } from '@dcloudio/uni-app';
import type { PlaybackEvent } from '../../../../../contracts/models';
import { clockTime, lessonHeading, queueProgress, waitForProgress, uuid, type Ticket } from '../../services/lesson-session';
import { devtoolsVideoUrl, guestCourse, guestLesson, guestMedia, guestProgress, saveGuestProgress } from '../../services/guest-course';
import { hasSession, userPost } from '../../services/user-session';
import { useThemeStore } from '../../stores/theme';
import WechatLogin from '../../components/WechatLogin.vue';
import LessonAudio from '../../components/LessonAudio.vue';

const theme = useThemeStore();
const id = ref('');
const title = ref('课节播放');
const ticket = ref<Ticket | null>(null);
const sample = computed(() => guestLesson(id.value));
const heading = computed(() => lessonHeading(id.value) ?? (sample.value ? {
  mediaKind: sample.value.mediaKind, durationSeconds: sample.value.durationSeconds, cover: guestCourse.coverUrl,
  courseTitle: guestCourse.title, number: sample.value.sort, trial: false,
} : undefined));
const sampleUrl = ref('');
const mediaUrl = computed(() => {
  if (sample.value) return sampleUrl.value;
  const current = ticket.value;
  return current?.mediaKind === 'video' ? devtoolsVideoUrl(demoMediaUrl(current.url)) : current?.url ? demoMediaUrl(current.url) : undefined;
});
const kind = computed(() => ticket.value?.mediaKind || heading.value?.mediaKind);
const duration = computed(() => ticket.value?.durationSeconds ?? heading.value?.durationSeconds ?? 0);
const trial = computed(() => ticket.value ? ticket.value.access?.reason === 'trial' : heading.value?.trial);
const error = ref('');
const busy = ref(false);
const signed = ref(false);
const showLogin = ref(false);
const resume = ref(0);
const autoplay = ref(true);
const audio = ref<InstanceType<typeof LessonAudio>>();
let alive = true;
let visible = true;
let playing = false;
let playbackRate = 1;
let position = 0;
let previousPosition = 0;
let sequence = 0;
let lastTick = 0;
let elapsed = 0;
let lastReport = 0;
let startKey = uuid();
let renewTimer: ReturnType<typeof setTimeout> | undefined;
let reportedPosition = 0;
let finished = false;
const videoRate = ref(1);
const sleepMinutes = ref(0);
let sleepTimer: ReturnType<typeof setTimeout> | undefined;
function applyVideoRate() { uni.createVideoContext('lesson-video').playbackRate(videoRate.value); }
function chooseVideoRate() {
  const rates = [1, 1.25, 1.5, 2];
  uni.showActionSheet({ itemList: rates.map(rate => rate + ' 倍速'), success: ({ tapIndex }) => {
    const rate = rates[tapIndex];
    if (rate === undefined) return;
    tick();
    videoRate.value = playbackRate = rate;
    applyVideoRate();
  } });
}
function chooseVideoTimer() {
  const choices = [0, 15, 30, 45, 60];
  uni.showActionSheet({ itemList: choices.map(value => value ? value + ' 分钟后关闭' : '关闭定时'), success: ({ tapIndex }) => {
    clearTimeout(sleepTimer);
    sleepMinutes.value = choices[tapIndex] || 0;
    if (sleepMinutes.value) sleepTimer = setTimeout(() => {
      sleepMinutes.value = 0;
      uni.createVideoContext('lesson-video').pause();
    }, sleepMinutes.value * 60000);
  } });
}

function platform() {
  const info = uni.getSystemInfoSync();
  const name = (info.platform + ' ' + info.system).toLowerCase();
  if (name.includes('harmony')) return 'wechat_harmony';
  if (name.includes('android')) return 'wechat_android';
  if (name.includes('ios')) return 'wechat_ios';
  if (name.includes('windows') || info.platform === 'devtools') return 'wechat_windows';
  throw Error('此客户端暂不支持课程播放');
}
async function start() {
  if (busy.value) return;
  if (sample.value) {
    title.value = sample.value.title;
    reportedPosition = position = resume.value = guestProgress(sample.value).resumeSeconds;
    error.value = '';
    try { sampleUrl.value = guestMedia(sample.value); }
    catch { error.value = '未能打开体验素材，请重试'; }
    return;
  }
  signed.value = hasSession();
  if (!signed.value) return;
  busy.value = true;
  error.value = '';
  try {
    await waitForProgress();
    if (!alive) return;
    const next = await userPost<Ticket>('/playbacks', { target: { kind: 'lesson', id: id.value }, platform: platform() }, startKey);
    if (!alive) return;
    reportedPosition = position = previousPosition = resume.value = next.resumeSeconds;
    sequence = elapsed = 0;
    lastReport = Date.now();
    autoplay.value = visible;
    ticket.value = next;
    schedule(next);
  } catch (e) {
    error.value = (e as Error).message;
    signed.value = hasSession();
  } finally { busy.value = false; }
}
function fail(message: string) {
  clearTimeout(renewTimer);
  playing = false;
  ticket.value = null;
  startKey = uuid();
  error.value = message;
  signed.value = hasSession();
}
function schedule(current: Ticket) {
  clearTimeout(renewTimer);
  renewTimer = setTimeout(async () => {
    try {
      const next = await userPost<Ticket>('/playbacks/' + current.playbackId + '/renew', undefined, uuid());
      if (!alive || ticket.value?.playbackId !== current.playbackId) return;
      resume.value = position;
      autoplay.value = visible && playing;
      ticket.value = next;
      schedule(next);
    } catch (e) {
      if (alive && ticket.value?.playbackId === current.playbackId) fail((e as Error).message);
    }
  }, Math.max(1000, Date.parse(current.expiresAt) - Date.now() - 30000));
}
function tick() {
  const now = Date.now();
  if (playing) elapsed += Math.max(0, now - lastTick) / 1000 * playbackRate;
  lastTick = now;
}
function report(kind: PlaybackEvent['kind']) {
  reportedPosition = position;
  if (sample.value) {
    saveGuestProgress(id.value, position);
    lastReport = Date.now();
    return;
  }
  const current = ticket.value;
  if (!current) return;
  tick();
  const seconds = Math.min(current.durationSeconds, Math.max(0, Math.floor(position)));
  const delta = Math.max(0, Math.min(Math.floor(elapsed), seconds - previousPosition));
  previousPosition = seconds;
  elapsed = 0;
  lastReport = Date.now();
  const event = { eventId: uuid(), sequence: ++sequence, kind, positionSeconds: seconds,
    playedDeltaSeconds: kind === 'seek' || kind === 'foreground' ? 0 : delta,
    speed: playbackRate, occurredAt: new Date().toISOString() };
  const key = uuid();
  const send = () => userPost('/playbacks/' + current.playbackId + '/events', event, key);
  queueProgress(send, () => {
    if (alive) uni.showToast({ title: '学习进度同步失败，请检查网络', icon: 'none' });
  });
}
function update(seconds: number) {
  if (!Number.isFinite(seconds)) return;
  const jump = Math.abs(seconds - position) > 3;
  position = seconds;
  if (jump) report('seek');
  else if (playing && Date.now() - lastReport >= 1000 * (ticket.value?.heartbeatSeconds || 10)) report('playing');
}
function videoTime(event: Event) { update((event as CustomEvent<{ currentTime: number }>).detail.currentTime); }
function play() { finished = false; tick(); playing = true; }
function pause() { if (playing) report('pause'); playing = false; }
function ended() { finished = true; position = duration.value || position; report('ended'); playing = false; }
function seek(seconds: number) { position = seconds; report('seek'); }
function mediaFailed() {
  pause();
  if (sample.value) { sampleUrl.value = ''; error.value = '体验素材未能加载，请重试'; }
  else fail('媒体加载失败，请重新播放');
}

onLoad(q => {
  id.value = String(q?.lessonId || '');
  const value = String(q?.lessonTitle || q?.title || '课节播放');
  try { title.value = decodeURIComponent(value); } catch { title.value = value; }
  if (!id.value) { error.value = '缺少课节编号，请返回课程目录'; return; }
  void start();
});
onHide(() => {
  visible = false;
  if (playing) {
    report('background');
    playing = false;
    if (kind.value === 'audio') audio.value?.pause();
    else uni.createVideoContext('lesson-video').pause();
  }
});
onShow(() => { visible = true; if (ticket.value) report('foreground'); });
onUnload(() => {
  if (playing) pause();
  else if (!finished && position !== reportedPosition) report('pause');
  alive = false;
  clearTimeout(renewTimer);
  clearTimeout(sleepTimer);
});
</script>

<template>
  <view class="lesson-page">
  <LessonAudio v-if="mediaUrl && kind === 'audio'" ref="audio" :key="id" :url="mediaUrl" :duration="duration"
        :title="title" :cover="sample ? '/static/prototype/4ddf17d53d3d.jpg' : heading?.cover || ''"
        :label="heading?.courseTitle || '音频课节'" @rate="playbackRate = $event" :initial-time="resume" :autoplay="autoplay"
        @position="update" @play="play" @pause="pause" @ended="ended" @seek="seek" @failed="mediaFailed" />
  <view v-else class="lesson" :style="theme.cssVars">
    <view v-if="id" class="stage" :class="{ 'audio-stage': kind === 'audio' }">
      <video v-if="mediaUrl && kind === 'video'" id="lesson-video" :key="mediaUrl" class="video" :src="mediaUrl"
        :initial-time="resume" :poster="heading?.cover" controls :autoplay="autoplay"
        @loadedmetadata="applyVideoRate"
        @timeupdate="videoTime" @play="play" @pause="pause" @ended="ended" @error="mediaFailed" />
      <view v-else class="poster">
        <image v-if="heading?.cover" :class="kind === 'audio' ? 'disc' : 'cover'" :src="heading.cover" mode="aspectFill"/>
        <image v-else-if="kind === 'audio'" class="audio-mark" src="/static/icons/fas-headphones-a8c5bd.svg" mode="aspectFit" />
        <view v-if="busy" class="stage-status">正在准备播放…</view>
      </view>
    </view>
    <view class="lesson-content">
      <text v-if="heading" class="course-name">{{ heading.courseTitle }} · 第 {{ heading.number }} 节</text>
      <text class="heading">{{ title }}</text>
      <view v-if="mediaUrl && kind === 'video'" class="video-tools">
        <button @tap="chooseVideoRate">倍速 {{ videoRate }}×</button>
        <button @tap="chooseVideoTimer">{{ sleepMinutes ? '定时 ' + sleepMinutes + ' 分' : '定时关闭' }}</button>
      </view>
      <view v-if="kind || duration" class="meta">
        <text v-if="kind">{{ kind === 'video' ? '视频课节' : '音频课节' }}</text>
        <text v-if="duration">{{ clockTime(duration) }}</text>
        <text v-if="trial">{{ kind === 'video' ? '试看' : '试听' }}</text>
      </view>

      <view v-if="id && !sample && !signed" class="gate">
        <!-- #ifdef MP-WEIXIN -->
        <button v-if="!showLogin" class="play-action" @tap="showLogin = true">登录后{{ trial ? (kind === 'video' ? '试看' : '试听') : '播放' }}</button>
        <WechatLogin v-else standalone @authenticated="start" />
        <!-- #endif -->
        <!-- #ifndef MP-WEIXIN -->
        <text class="guest-note">请在微信小程序内登录后播放本课节。</text>
        <!-- #endif -->
      </view>
      <text v-if="error" class="error" role="alert">{{ error }}</text>
      <button v-if="id && !mediaUrl && !busy && (signed || (sample && error))" class="play-action" @tap="start">重试播放</button>
    </view>
  </view>
  </view>
</template>
<style scoped>
.lesson { min-height: 100vh; box-sizing: border-box; padding-bottom: env(safe-area-inset-bottom); background: var(--bg); color: var(--text); }
.stage { position: relative; height: 0; padding-top: 56.25%; overflow: hidden; background: #142b28; }
.video, .poster, .cover { position: absolute; inset: 0; width: 100%; height: 100%; }
.poster { display: flex; align-items: center; justify-content: center; background: linear-gradient(150deg,#254d45,#102724); }
.audio-stage .poster { background: radial-gradient(ellipse at center,#365e54,#142c28 76%); }
.disc { width: 35%; height: 62.22%; border-radius: 50%; box-shadow: 0 0 0 8px rgba(218,241,229,.08),0 0 0 9px rgba(218,241,229,.13); }
.audio-mark { width: 48px; height: 48px; }
.stage-status { position: absolute; bottom: 14px; left: 18px; padding: 5px 10px; border-radius: 20px; background: rgba(8,25,24,.84); color: #fff; font-size: 12px; }
.lesson-content { padding: 24px 20px 32px; }
.course-name, .heading, .error, .guest-note { display: block; }
.video-tools { display: flex; gap: 10px; margin: 12px 0; }
.video-tools button { margin: 0; padding: 4px 16px; border-radius: 18px; background: var(--surface); color: var(--text); font-size: 13px; }
.course-name, .meta, .guest-note { color: var(--muted); font-size: 13px; line-height: 20px; }
.heading { margin: 7px 0; font-size: 24px; font-weight: 650; line-height: 1.4; overflow-wrap: anywhere; }
.meta { display: flex; align-items: center; gap: 10px; margin-bottom: 22px; font-variant-numeric: tabular-nums; }
.meta text + text { padding-left: 10px; border-left: 1px solid var(--line); }
.gate { margin-top: 20px; padding-top: 20px; border-top: 1px solid var(--line); }
.play-action { width: 100%; min-height: 46px; margin-top: 8px; border-radius: 24px; background: #b9e6d3; color: #163f37; font-size: 16px; font-weight: 600; }
.error { margin: 16px 0; color: var(--text); font-size: 14px; }
</style>

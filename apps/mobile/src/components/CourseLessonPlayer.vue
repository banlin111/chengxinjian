<script setup lang="ts">
import { computed, getCurrentInstance, nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import type { Agreement, Playback, PlaybackAck, PlaybackEvent } from '../../../../contracts/models';
import { demoMediaUrl } from '../services/media-origin';
import { ApiError } from '../services/http';
import { hasSession as session } from '../services/user-session';
import { loadAgreements, loginWithConsent, operationId, platform, playbackPost, requireWechat } from '../services/course-session';
import { guestLesson, guestMedia, guestCourse, guestProgress, saveGuestProgress } from '../services/guest-course';
import LessonAudio from './LessonAudio.vue';
import ScreenFrame from './ScreenFrame.vue';

const props = defineProps<{ lessonId: string; title?: string }>();
const owner = getCurrentInstance()?.proxy;
const agreements = ref<Agreement[]>([]);
const ticket = ref<Playback | null>(null);
const busy = ref(false);
const error = ref('');
const status = ref('');
const current = ref(0);
const startPosition = ref(0);
const playing = ref(false);
const autoPlay = ref(false);
const speed = ref(1);
const speeds = [0.5, 0.75, 1, 1.25, 1.5, 2];
const audio = ref<InstanceType<typeof LessonAudio>>();
const sample = computed(() => guestLesson(props.lessonId));
const sampleUrl = ref('');
const kind = computed(() => ticket.value?.mediaKind || sample.value?.mediaKind);
const duration = computed(() => ticket.value?.durationSeconds || sample.value?.durationSeconds || 0);
const url = computed(() => ticket.value ? demoMediaUrl(ticket.value.url) : sampleUrl.value);
let renewal: ReturnType<typeof setTimeout> | undefined;
let live = true;
let hidden = false;
let sequence = 0;
let lastPosition = 0;
let lastEvent = 0;
let lastSample = 0;
let pending: Promise<void> = Promise.resolve();

function stopMedia() {
  clearTimeout(renewal);
  audio.value?.pause();
  playing.value = false;
  autoPlay.value = false;
}
function failed(cause: unknown) {
  if (!live) return;
  sampleUrl.value = '';
  ticket.value = null;
  stopMedia();
  error.value = cause instanceof Error ? cause.message : '播放失败，请重试';
}
function postEvent(kind: PlaybackEvent['kind']) {
  const t = ticket.value;
  if (!live) return;
  if (sample.value) { saveGuestProgress(props.lessonId,current.value); return; }
  if (!t) return;
  const position = Math.min(t.durationSeconds, Math.floor(current.value));
  const played = kind === 'seek' || kind === 'foreground' ? 0 : Math.max(0, position - lastPosition);
  const payload: PlaybackEvent = {
    eventId: operationId(), sequence: ++sequence, kind, positionSeconds: position,
    playedDeltaSeconds: played, speed: speed.value, occurredAt: new Date().toISOString(),
  };
  lastPosition = position;
  lastEvent = Date.now();
  pending = pending.then(async () => {
    const ack = await playbackPost<PlaybackAck>('/playbacks/' + t.playbackId + '/events', payload);
    if (live && ticket.value?.playbackId === t.playbackId && kind === 'ended') {
      status.value = ack.completed ? '本课节已完成' : '播放进度已保存';
    }
  }).catch(cause => { if (ticket.value?.playbackId === t.playbackId) failed(cause); });
}
function videoTime(event: Event) {
  timeUpdate((event as CustomEvent<{ currentTime: number }>).detail?.currentTime);
}
function timeUpdate(value: number) {
  if (!url.value || !Number.isFinite(value) || value < 0) return;
  const now = Date.now();
  const distance = value - current.value;
  current.value = value;
  // A discontinuity in the native media clock must not be reported as time learned.
  if (distance < -1 || distance > (now - lastSample) / 1000 * speed.value + 1.5) postEvent('seek');
  else if (playing.value && now - lastEvent >= (ticket.value?.heartbeatSeconds || 10) * 1000) postEvent('playing');
  lastSample = now;
}
function onPlay() {
  if (playing.value || !url.value) return;
  playing.value = true;
  lastSample = Date.now();
  postEvent('playing');
}
function onPause() {
  if (!playing.value) return;
  playing.value = false;
  postEvent('pause');
}
function onEnded() {
  if (!url.value) return;
  playing.value = false;
  current.value = duration.value;
  postEvent('ended');
}
function mediaError() { failed(new Error('媒体加载失败，请重新获取播放权限')); }
function video() { return uni.createVideoContext('lesson-video', owner); }
function setSpeed(value: number) {
  speed.value = value;
  if (kind.value === 'video') video().playbackRate(value);
}
function installMedia(t: Playback, position: number, resume: boolean) {
  stopMedia();
  startPosition.value = current.value = position;
  lastSample = Date.now();
  autoPlay.value = resume;
  ticket.value = t;
  if (t.mediaKind === 'video') nextTick(() => { if (ticket.value?.url === t.url && speed.value !== 1) video().playbackRate(speed.value); });
  scheduleRenewal();
}
function scheduleRenewal() {
  clearTimeout(renewal);
  const t = ticket.value;
  if (!t || hidden || !live) return;
  const remaining = Date.parse(t.expiresAt) - Date.now();
  renewal = setTimeout(async () => {
    try {
      const fresh = await playbackPost<Playback>('/playbacks/' + t.playbackId + '/renew');
      if (!live || hidden || ticket.value?.playbackId !== t.playbackId) return;
      installMedia(fresh, current.value, playing.value);
    } catch (cause) { if (live && ticket.value?.playbackId === t.playbackId) failed(cause); }
  }, Math.max(1000, remaining - Math.min(15000, remaining / 3)));
}
async function begin(consent = false) {
  if (busy.value || !live) return;
  if (sample.value) {
    error.value = '';
    try {
      startPosition.value = current.value = guestProgress(sample.value).resumeSeconds;
      sampleUrl.value = guestMedia(sample.value);
      autoPlay.value = true;
    } catch { failed(new Error('本机演示素材加载失败')); }
    return;
  }
  busy.value = true;
  error.value = status.value = '';
  try {
    if (!session()) {
      requireWechat();
      if (!consent || !agreements.value.length) { agreements.value = await loadAgreements(); return; }
      await loginWithConsent(agreements.value);
    }
    agreements.value = [];
    const t = await playbackPost<Playback>('/playbacks', { target: { kind: 'lesson', id: props.lessonId }, platform: platform() });
    if (!live) return;
    lastPosition = t.resumeSeconds;
    sequence = 0;
    lastEvent = Date.now();
    installMedia(t, t.resumeSeconds, !hidden);
  } catch (cause) {
    failed(cause);
    if (cause instanceof ApiError && cause.code === 'AGREEMENT_VERSION_CHANGED') {
      agreements.value = [];
      try { agreements.value = await loadAgreements(); } catch (e) { failed(e); }
    }
  } finally { busy.value = false; }
}
function hide() {
  hidden = true;
  clearTimeout(renewal);
  if (!url.value) return;
  if (playing.value) {
    if (audio.value) audio.value.pause(); else video().pause();
    playing.value = false;
  }
  postEvent('background');
}
function show() {
  if (!hidden) return;
  hidden = false;
  if (!ticket.value) return;
  if (Date.parse(ticket.value.expiresAt) <= Date.now()) { failed(new Error('播放授权已到期，请重新获取')); return; }
  postEvent('foreground');
  scheduleRenewal();
}
function clock(seconds: number) { return Math.floor(seconds / 60) + ':' + String(Math.floor(seconds % 60)).padStart(2, '0'); }
onMounted(() => begin());
onBeforeUnmount(() => {
  if (playing.value) postEvent('pause');
  live = false;
  stopMedia();
});
defineExpose({ hide, show });
</script>
<template>
  <LessonAudio v-if="url && kind==='audio'" ref="audio" :url="url" :title="title || '音频课节'" :cover="sample ? guestCourse.coverUrl : ''" label="音频课节" :duration="duration" :initial-time="startPosition" :autoplay="autoPlay" @position="timeUpdate" @play="onPlay" @pause="onPause" @ended="onEnded" @failed="mediaError" @rate="speed=$event" @seek="current=$event;postEvent('seek')" />
  <ScreenFrame v-else :screen="5">
    <view class="lesson">
      <text class="lesson-title">{{ title || '课程播放' }}</text>
      <text v-if="error" class="message" role="alert">{{ error }}</text>
      <view v-if="agreements.length">
        <text class="message">登录学习前，请阅读以下协议。</text>
        <view v-for="a in agreements" :key="a.type" class="agreement">
          <text class="heading">{{ a.title }} · {{ a.version }}</text>
          <text selectable class="body">{{ a.content }}</text>
        </view>
        <button :disabled="busy" @click="begin(true)">同意以上协议并微信登录</button>
      </view>
      <view v-else-if="url && kind==='video'">
        <video id="lesson-video" class="media"
          :key="url" :src="url" :initial-time="startPosition" :autoplay="autoPlay" controls
          @play="onPlay" @pause="onPause" @ended="onEnded" @timeupdate="videoTime"
          @error="mediaError" />
        <text class="message">{{ clock(current) }} / {{ clock(duration) }}</text>
        <picker :range="speeds" :value="speeds.indexOf(speed)" @change="setSpeed(speeds[Number($event.detail.value)])">
          <view class="speed">倍速 {{ speed }}×</view>
        </picker>
        <text v-if="status" class="message">{{ status }}</text>
      </view>
      <text v-else-if="busy" class="message">正在获取播放权限…</text>
      <button v-else-if="error" @click="begin()">重试</button>
    </view>
  </ScreenFrame>
</template>
<style scoped>
.lesson { padding: var(--top) 20px 32px; }
.lesson-title,.heading,.message,.body { display: block; }
.lesson-title { margin-bottom: 18px; font-size: 24px; font-weight: 650; }
.message,.agreement { margin: 12px 0; }
.body { white-space: pre-wrap; line-height: 1.75; }
.heading { margin-bottom: 6px; font-weight: 650; }
.media { width: 100%; aspect-ratio:16/9; height:auto; border-radius:14px; background:#101c1a; }
.speed { display: inline-block; padding: 8px 12px; border: 1px solid currentColor; border-radius: 8px; }
</style>

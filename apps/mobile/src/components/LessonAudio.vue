<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, watch } from 'vue';
import PlayerScene from './PlayerScene.vue';
import { usePreviewPreferences } from '../stores/preview-preferences';

const props = defineProps<{ url: string; title: string; cover: string; label: string; duration: number; initialTime: number; autoplay: boolean }>();
const emit = defineEmits<{
  (event: 'play' | 'pause' | 'ended' | 'failed'): void;
  (event: 'position' | 'seek' | 'rate', seconds: number): void;
}>();
const current = ref(props.initialTime);
let sleepTimer: ReturnType<typeof setTimeout> | undefined;
const preferences = usePreviewPreferences();
const playing = ref(false);
const sleepMinutes = ref(0);
let audio: ReturnType<typeof uni.createInnerAudioContext> | undefined;

let webAudio: HTMLAudioElement | undefined;
let rate = preferences.speed;
function onPlay() { playing.value = true; emit('play'); }
function onPause() { playing.value = false; emit('pause'); }
function onEnded() { playing.value = false; current.value = props.duration; emit('ended'); }
function onFailed() { emit('failed'); }
function onTime() {
  const engine = webAudio || audio;
  if (engine && Number.isFinite(engine.currentTime)) {
    current.value = engine.currentTime;
    emit('position', current.value);
  }
}
onMounted(() => {
  // #ifdef H5
  webAudio = new Audio();
  webAudio.onloadedmetadata = () => {
    if (webAudio) { webAudio.currentTime = props.initialTime; webAudio.playbackRate = rate; }
  };
  webAudio.onplay = onPlay; webAudio.onpause = onPause; webAudio.onended = onEnded;
  webAudio.ontimeupdate = onTime; webAudio.onerror = onFailed;
  // #endif
  // #ifndef H5
  audio = uni.createInnerAudioContext();
  audio.onPlay(onPlay);
  audio.onPause(onPause);
  audio.onEnded(onEnded);
  audio.onTimeUpdate(onTime);
  audio.onError(onFailed);
  // #endif
  loadSource(props.url);
});
function loadSource(url: string) {
  current.value = props.initialTime;
  if (webAudio) {
    webAudio.src = url;
    setRate(rate);
    if (props.autoplay) void webAudio.play().catch(() => {});
  } else if (audio) {
    audio.startTime = props.initialTime;
    audio.src = url;
    setRate(rate);
    if (props.autoplay) audio.play();
  }
}
watch(() => props.url, loadSource);
onBeforeUnmount(() => {
  clearTimeout(sleepTimer);
  if (webAudio) {
    webAudio.onplay = webAudio.onpause = webAudio.onended = webAudio.onerror = webAudio.ontimeupdate = webAudio.onloadedmetadata = null;
    webAudio.pause(); webAudio.removeAttribute('src'); webAudio.load();
    webAudio = undefined;
  }
  if (!audio) return;
  audio.offPlay(onPlay);
  audio.offPause(onPause);
  audio.offEnded(onEnded);
  audio.offTimeUpdate(onTime);
  audio.offError(onFailed);
  audio.destroy();
});
function pause() { (webAudio || audio)?.pause(); }
function toggle() {
  if (playing.value) pause();
  else {
    if (current.value >= props.duration && props.duration > 0) seek(0);
    if (webAudio) void webAudio.play().catch(onFailed);
    else audio?.play();
  }
}
function seek(seconds: number) {
  current.value = seconds;
  if (webAudio) webAudio.currentTime = seconds;
  else audio?.seek(seconds);
  emit('seek', seconds);
}
function setRate(value: number) {
  const engine = webAudio || audio;
  if (!engine) return;
  engine.playbackRate = value;
  rate = value;
  emit('rate', value);
}
function setSleep(minutes: number) {
  clearTimeout(sleepTimer);
  sleepMinutes.value = minutes;
  if (minutes > 0) sleepTimer = setTimeout(() => { sleepMinutes.value = 0; pause(); }, minutes * 60000);
}
defineExpose({ pause });
</script>
<template>
  <PlayerScene from-home :course="{ id: title, title, coverUrl: cover, totalSeconds: duration }"
    :source-label="label" :transport="{ playing, position: current, sleepMinutes }" @toggle="toggle"
    @seek="seek" @rate="setRate" @sleep="setSleep" />
</template>

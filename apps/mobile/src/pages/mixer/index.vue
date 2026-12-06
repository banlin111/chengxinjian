<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { onHide, onLoad, onShow } from '@dcloudio/uni-app';
import ScreenFrame from '../../components/ScreenFrame.vue';
import MotionButton from '../../components/MotionButton.vue';
import AppIcon from '../../components/AppIcon.vue';
import { useScreenPreview } from '../../composables/useScreenPreview';
import { useMixerPreviewStore, mixerTracks, mixerTimers } from '../../stores/mixer-preview';
import { config } from '../../config';
import { useLiveMixer } from '../../composables/useLiveMixer';
const live = reactive(useLiveMixer());
const showTimer = ref(false);
onShow(() => { if (!config.useMock) void live.load(); });
const mix = useMixerPreviewStore();
const { notice } = useScreenPreview(6);
const playing = ref(false);
const choosing = ref(false);
onLoad(() => mix.restoreSaved());
onHide(() => { playing.value = false; });
watch(() => mix.audible, value => { if (!value) playing.value = false; });
function soundAppearance(title: string) {
  if (/雨/.test(title)) return mixerTracks[0];
  if (/溪|河|流水|海浪/.test(title)) return { icon: 'fas-water-2c8c82', color: '#65C6B4' };
  if (/篝火/.test(title)) return mixerTracks[1];
  if (/虫鸣/.test(title)) return mixerTracks[2];
  return mixerTracks[3];
}
const rows = computed(() => config.useMock ? mixerTracks.map((t,i)=>({
  ...t, enabled:mix.enabled[i], volume:mix.volumes[i],
})) : live.noises.map(noise => {
  const selected = live.tracks.find(track => track.noiseId === noise.id);
  const { icon, color } = soundAppearance(noise.title);
  return { id: noise.id, name: noise.title, icon, color, enabled: !!selected, volume: Math.round((selected?.volume || 0) * 100) };
}));
function toggleTrack(index:number) {
  if (!config.useMock) { live.toggle(live.noises[index]); return; }
  if (mix.enabled[index]) mix.remove(index); else mix.add(index);
}
function changeVolume(index: number, event: { detail: { value: number } }) { if (config.useMock) mix.setVolume(index,event.detail.value); else live.volume(live.noises[index].id,event.detail.value); }
function chooseTimer() {
  if (!config.useMock) { live.manage = false; showTimer.value = !showTimer.value; return; }
  if (choosing.value) return;
  choosing.value = true;
  uni.showActionSheet({
    itemList: mixerTimers.map(value => `${value ? `${value} 分钟后关闭` : '关闭定时'}${value === mix.timer ? ' · 当前' : ''}`),
    success: result => { if (mixerTimers[result.tapIndex] !== undefined) mix.timer = mixerTimers[result.tapIndex]; },
    complete: () => { choosing.value = false; },
  });
}
function chooseRecipe() {
  if (!config.useMock) { showTimer.value = false; live.manage = !live.manage; return; }
  if (choosing.value) return;
  choosing.value = true;
  const options = ['应用示例：雨夜篝火','保存当前配方到本机',...(mix.saved ? ['恢复本机配方'] : []),'分享配方（预留）'];
  uni.showActionSheet({
    itemList: options,
    success: result => {
      const selected = options[result.tapIndex];
      if (selected === options[0]) { mix.applyExample(); playing.value = false; }
      else if (selected === options[1]) uni.showToast({title:mix.save() ? '配方已保存到本机' : '保存失败，请重试',icon:'none'});
      else if (selected === '恢复本机配方') { mix.applySaved(); playing.value = false; }
      else if (selected === '分享配方（预留）') notice('分享配方', '分享入口已预留，尚未接入微信分享，不会向他人发送内容。');
    },
    complete: () => { choosing.value = false; },
  });
}
function toggle() {
  if (!config.useMock) { void live.start(); return; }
  if (!mix.audible) { uni.showToast({title:'请添加声音并调高音量',icon:'none'}); return; }
  playing.value = !playing.value;
}
</script>
<template>
  <ScreenFrame :screen="6">
    <image class="mixer-background" src="/static/prototype/6f54511a47d6.jpg" mode="aspectFill" aria-hidden="true" />
    <view class="mixer-shade" />
    <view class="mixer-content screen-content">
      <text class="mixer-title">混合你的夜声</text>
      <text class="mixer-subtitle">叠加自然声音，调出专属入睡氛围</text>
      <view class="mixer-tracks" :class="{ 'live-tracks': !config.useMock }">
        <view v-for="(track,index) in rows" :key="track.id" class="mixer-track" :class="{ 'track-enabled': track.enabled }" :data-track="track.id">
          <view class="track-header">
            <view class="track-icon"><AppIcon :asset="track.icon" /></view><text class="track-name">{{ track.name }}</text>
            <text v-if="track.enabled" class="track-tag">{{ track.volume === 0 ? '已静音' : playing ? '演示中' : '已添加' }}</text>
            <text v-if="track.enabled" class="track-value">{{ track.volume }}%</text>
            <MotionButton v-if="track.enabled" class="remove-track" feedback="icon" :busy="choosing || live.busy" :aria-label="`移除${track.name}`" @click="toggleTrack(index)">×</MotionButton>
            <MotionButton v-else class="add-track" feedback="icon" :busy="choosing || live.busy" :aria-label="`添加${track.name}`" @click="toggleTrack(index)"><text>点击添加</text></MotionButton>
          </view>
          <view class="track-slider-reveal" :class="{ 'slider-open': track.enabled }">
            <slider v-if="track.enabled" class="track-slider" :aria-label="`${track.name}音量`" :value="track.volume" :disabled="choosing || live.busy" :active-color="track.color" background-color="rgba(255,255,255,.15)" block-color="#ffffff" :block-size="14" @changing="changeVolume(index,$event)" @change="changeVolume(index,$event)" />
          </view>
        </view>
      </view>
      <view class="mixer-options">
        <MotionButton class="mixer-option" feedback="icon" :busy="choosing || live.busy" aria-label="调整助眠定时" @click="chooseTimer"><text class="option-label">自动关闭</text><text class="option-value">{{ !config.useMock ? live.seconds + ' 秒' : mix.timer ? `${mix.timer} 分钟` : '已关闭' }}</text><text class="option-note">点击可调整</text></MotionButton>
        <MotionButton class="mixer-option recipe" feedback="icon" :busy="choosing || live.busy" aria-label="我的配方" @click="chooseRecipe"><text class="option-label">我的配方</text><text class="option-value">{{ !config.useMock ? live.selected?.title || '我的环境音' : mix.saved ? '本机配方' : '雨夜篝火' }}</text><text class="option-note">{{ !config.useMock ? '点击管理' : mix.saved ? '已保存 · 点击管理' : '示例配方 · 点击管理' }}</text></MotionButton>
      </view>
      <view v-if="!config.useMock && showTimer" class="mixer-track option-panel">
        <label>自动关闭（秒）<input v-model="live.seconds" class="panel-input" type="number" maxlength="10" confirm-type="done" @confirm="showTimer = false" /></label>
        <button class="panel-action" @tap="showTimer = false">完成</button>
      </view>
      <view v-if="!config.useMock && live.manage" class="mixer-track option-panel">
        <MotionButton v-for="p in live.presets" :key="p.id" class="preset" :busy="live.busy" @click="live.choose(p)">{{p.title}}</MotionButton>
        <input class="panel-input" v-model="live.title" placeholder="配方名称" maxlength="80" />
        <MotionButton class="save panel-action" :busy="live.busy" @click="live.save">保存配方</MotionButton>
        <MotionButton v-if="live.selected" :busy="live.busy" @click="live.selected=undefined; live.title='我的环境音'">另建配方</MotionButton>
      </view>
      <text v-if="live.error" role="alert">{{live.error}}</text><MotionButton v-if="live.error" @click="live.load">重新同步</MotionButton>
      <MotionButton class="start-sleep" feedback="icon" :busy="choosing || live.busy" :aria-label="!config.useMock ? '开始助眠' : playing ? '暂停助眠演示' : '开始助眠演示'" :aria-pressed="playing ? 'true' : 'false'" @click="toggle"><text>{{ playing ? '暂停助眠' : '开始助眠' }}</text><AppIcon :asset="playing ? 'fas-pause-ffffff' : 'fas-play-ffffff'" /></MotionButton>
      <text v-if="config.useMock" class="mixer-demo-note">界面演示 · 暂无音源，定时不实际执行</text>
    </view>
  </ScreenFrame>
</template>
<style scoped>
.mixer-background { position: absolute; inset: 0; width: 100%; height: 100%; opacity: .5; }
.mixer-shade { position: absolute; inset: 0; background: linear-gradient(rgba(15,29,31,.55),rgba(22,48,47,.7),#0F1D1F); }
.mixer-content { position: relative; padding: var(--top) 20px max(30px,env(safe-area-inset-bottom)); color: #fff; }
.mixer-title { display: block; font-size: 22px; font-weight: 700; line-height: 31px; }
.mixer-subtitle { display: block; margin-top: 5px; font-size: 12px; color: #BCD5CF; line-height: 20px; }
.mixer-tracks { display: flex; flex-direction: column; gap: 12px; margin-top: 22px; }
.live-tracks { min-height:clamp(200px,33vh,310px); }
.option-panel { margin-top:12px; color:#d7e9e4; font-size:13px; }
.panel-input { min-height:42px; margin-top:5px; padding:0 12px; border-radius:12px; background:rgba(7,25,29,.4); color:#fff; }
.panel-action,.preset { min-height:44px; padding:0 12px; color:#a4e4d7; }
@media (max-height:680px) { .live-tracks { min-height:0; } }
.mixer-track { padding: 10px 14px; border: 1px solid rgba(255,255,255,.12); border-radius: 16px; background: rgba(255,255,255,.08); }
.track-header { display: flex; align-items: center; gap: 8px; min-height: 44px; }
.track-icon { display: flex; font-size: 17px; flex-shrink: 0; }.track-name { font-size: 14px; font-weight: 600; flex-shrink: 0; }
.track-tag { padding: 2px 7px; border-radius: 20px; color: #8ED4C7; background: rgba(63,179,163,.16); font-size: 10px; white-space: nowrap; }
.track-value { margin-left: auto; color: #BCD5CF; font-size: 12px; font-variant-numeric: tabular-nums; }
.remove-track { display: flex; align-items: center; justify-content: center; width: 44px; height: 44px; flex-shrink: 0; margin-right: -10px; color: #BCD5CF; font-size: 22px; }
.add-track { display: flex; align-items: center; justify-content: center; margin-left: auto; min-height: 44px; min-width: 76px; color: #BCD5CF; font-size: 11px; }
.add-track text { display: block; padding: 5px 10px; border-radius: 20px; background: rgba(255,255,255,.12); }
.track-slider-reveal { overflow: hidden; max-height: 0; transition: max-height 200ms cubic-bezier(.22,1,.36,1); }.track-slider-reveal.slider-open { max-height: 44px; }
.track-slider { margin: 0; padding: 0 7px; height: 36px; }
.mixer-options { display: flex; gap: 12px; margin-top: 20px; }
.mixer-option { flex: 1; min-width: 0; padding: 14px 8px; border: 1px solid rgba(255,255,255,.12); border-radius: 16px; background-image: linear-gradient(rgba(255,255,255,.08),rgba(255,255,255,.08)); text-align: center; }
.recipe { background-image: linear-gradient(135deg,rgba(63,179,163,.35),rgba(44,140,130,.3)); border-color: rgba(63,179,163,.4); }
.option-label,.option-note { display: block; color: #BCD5CF; font-size: 11px; line-height: 18px; }.option-value { display: block; margin-top: 4px; font-size: 16px; font-weight: 600; line-height: 24px; }.option-note { font-size: 10px; margin-top: 3px; }
.start-sleep { display: flex; justify-content: center; align-items: center; gap: 9px; width: 100%; min-height: 52px; margin-top: 20px; padding: 14px; border-radius: 30px; background-image: linear-gradient(100deg,#3FB3A3,#6FCABB); color: #fff; font-size: 14px; font-weight: 600; box-shadow: 0 8px 24px rgba(63,179,163,.15); }
.start-sleep .app-icon { font-size: 12px; }
.mixer-demo-note { display: block; margin-top: 16px; text-align: center; color: #A8C5BD; font-size: 10px; line-height: 18px; }
@media (max-width:350px) { .mixer-content { padding-left: 16px; padding-right: 16px; }.mixer-track { padding-left: 12px; padding-right: 12px; }.track-header { gap: 6px; }.track-tag { padding: 2px 5px; }.track-name { font-size: 13px; } }
@media (prefers-reduced-motion:reduce) { .track-slider-reveal { transition: none; } }
</style>
<style>
.pdf-screen[data-screen="6"] { min-height: calc(100vh - 28px); padding-bottom: 0; background: #0F1D1F; }
</style>

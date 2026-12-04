import { computed, ref } from 'vue';
import type { MixTrack, Noise, Page } from '../../../../contracts/models';
import { catalogGet, hasSession, practiceWrite } from '../services/user-session';
import { operationId } from '../services/course-session';
import { practiceAudioRoute } from '../services/media-route';

type Preset = {id: string; title: string; version: number; tracks: MixTrack[]};
async function list<T>(path: string) {
  const items: T[] = [];
  for (let page = 1;; page++) {
    const result = await catalogGet<Page<T>>(path + '?pageSize=50&page=' + page);
    items.push(...result.items);
    if (!result.items.length || items.length >= result.total) return items;
  }
}

export function useLiveMixer() {
  const noises = ref<Noise[]>([]), presets = ref<Preset[]>([]), selected = ref<Preset>();
  const tracks = ref<MixTrack[]>([]), title = ref('我的环境音'), seconds = ref('20');
  const busy = ref(false), error = ref(''), manage = ref(false);
  let saveKey = '', signature = '';
  async function run(fn: () => Promise<void>) {
    if (busy.value) return;
    busy.value = true; error.value = '';
    try { await fn(); } catch(e) { error.value = e instanceof Error ? e.message : '操作失败，请重试'; }
    finally { busy.value = false; }
  }
  function load() {
    return run(async () => {
      noises.value = await list<Noise>('/noises');
      presets.value = hasSession() ? await list<Preset>('/me/mix-presets') : [];
      if (selected.value && !presets.value.some(p=>p.id === selected.value?.id)) {
        selected.value = undefined; tracks.value = []; title.value = '我的环境音';
      }
    });
  }
  function choose(p: Preset) {
    selected.value = p; tracks.value = p.tracks.map(t=>({...t})); title.value = p.title; manage.value = false;
  }
  function toggle(n: Noise) {
    if (tracks.value.some(t=>t.noiseId===n.id)) tracks.value = tracks.value.filter(t=>t.noiseId!==n.id);
    else if (!n.access.allowed) error.value='该音轨需要会员权益';
    else if (tracks.value.length >= 5) error.value='最多选择五条音轨';
    else tracks.value.push({noiseId:n.id, volume:0.5});
  }
  function volume(id: string, percent: number) {
    const track = tracks.value.find(t=>t.noiseId===id);
    if (track) track.volume = Math.max(0,Math.min(1,percent/100));
  }
  const dirty = computed(()=>!selected.value || title.value.trim()!==selected.value.title ||
    JSON.stringify(tracks.value)!==JSON.stringify(selected.value.tracks));
  function login() {
    if (hasSession()) return true;
    uni.navigateTo({url:'/pages/login/index?returnTo=previous'}); return false;
  }
  async function persist() {
    if (!title.value.trim() || !tracks.value.length) throw Error('请输入配方名称并选择音轨');
    const body = { title: title.value.trim(), tracks: tracks.value };
    const value = JSON.stringify(body);
    if (signature!==value || !saveKey) { signature=value; saveKey=operationId(); }
    const saved = selected.value
      ? await practiceWrite<Preset>('PUT','/me/mix-presets/'+selected.value.id,{...body,version:selected.value.version})
      : await practiceWrite<Preset>('POST','/me/mix-presets',body,saveKey);
    choose(saved); saveKey=''; presets.value = await list<Preset>('/me/mix-presets');
  }
  function save() { if (login()) return run(persist); }
  function start() {
    if (!login()) return;
    return run(async () => {
      const duration=Number(seconds.value);
      if (!Number.isSafeInteger(duration) || duration<1) throw Error('请输入正整数秒数');
      if (!tracks.value.some(t=>t.volume>0)) throw Error('请添加声音并调高音量');
      if (dirty.value) await persist();
      await uni.navigateTo({url:practiceAudioRoute('mix',selected.value!.id,duration,false)});
    });
  }
  return {noises,presets,selected,tracks,title,seconds,busy,error,manage,load,choose,toggle,volume,save,start};
}

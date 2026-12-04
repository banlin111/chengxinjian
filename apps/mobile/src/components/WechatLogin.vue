<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import userDraft from '../../../../docs/agreements/user-agreement-draft.md?raw';
import privacyDraft from '../../../../docs/agreements/privacy-policy-draft.md?raw';
import type { Agreement } from '../../../../contracts/models';
import { ApiError } from '../services/http';
import { agreements, signin } from '../services/user-session';

defineProps<{ standalone?: boolean }>();
const emit = defineEmits<{ (event: 'authenticated'): void }>();
const documents = ref<Agreement[]>([]);
const expanded = ref('');
const accepted = ref(false);
const busy = ref(false);
const error = ref('');
const drafts = [
  { type: 'user', title: '用户协议', version: '待甲方确认', content: userDraft },
  { type: 'privacy', title: '隐私政策', version: '待甲方确认', content: privacyDraft },
];
const readable = computed(() => documents.value.length ? documents.value : (busy.value ? [] : drafts));
const canSubmit = computed(() => documents.value.length === 2 && accepted.value && !busy.value);
const selected = computed(() => readable.value.find(item => item.type === expanded.value));
const paragraphs = computed(() => (selected.value?.content || '').split(/\r?\n/).map(line => {
  const text = line.trim().replace(/^#{1,6}\s+/, '').replace(/\*\*/g, '');
  if (/^\|[ |:-]+\|$/.test(text)) return '';
  return text.startsWith('|') ? text.split('|').map(cell => cell.trim()).filter(Boolean).join(' · ') : text;
}).filter(Boolean));

async function load() {
  accepted.value = false;
  expanded.value = '';
  documents.value = [];
  busy.value = true;
  error.value = '';
  try {
    const current = await agreements();
    if (current.some(doc => doc.version === 'local-test-2026-11-09')) {
      error.value = '协议待确认，暂时无法登录。';
    } else {
      documents.value = current;
      expanded.value = '';
    }
  }
  catch (e) { error.value = (e as Error).message; }
  finally { busy.value = false; }
}

async function submit() {
  if (busy.value || !accepted.value || documents.value.length !== 2) return;
  busy.value = true;
  error.value = '';
  try {
    await signin(documents.value);
    emit('authenticated');
  } catch (e) {
    if (e instanceof ApiError && e.code === 'AGREEMENT_VERSION_CHANGED') {
      await load();
      if (documents.value.length) error.value = '协议已更新，请重新阅读并确认';
    } else if (e instanceof ApiError && e.code === 'PROVIDER_UNAVAILABLE') {
      error.value = '微信登录暂不可用，请稍后再试。';
    } else error.value = (e as Error).message;
  } finally { busy.value = false; }
}

onMounted(load);
</script>
<template>
  <view class="wechat-login" :class="{ standalone }">
    <text v-if="!standalone" class="login-title">微信登录</text>
    <text class="section-title">登录协议</text>
    <view v-if="readable.length" class="documents">
      <view v-for="doc in readable" :key="doc.type" class="document-item">
        <button role="button" class="document-link" :aria-label="doc.title + ' · ' + doc.version"
          :aria-expanded="expanded === doc.type ? 'true' : 'false'" @tap="expanded = expanded === doc.type ? '' : doc.type">
          <text class="document-name">{{ doc.title }}</text>
          <text class="version">{{ doc.version }}</text>
          <view class="arrow" :class="{ opened: expanded === doc.type }" aria-hidden="true" />
        </button>
        <view v-if="expanded === doc.type" class="document-body">
          <scroll-view scroll-y class="reader" :key="doc.type + doc.version">
            <view class="reader-text"><text v-for="(line,index) in paragraphs" :key="index" class="document-paragraph" selectable>{{ line }}</text></view>
          </scroll-view>
          <button role="button" class="close-reader" @tap="expanded = ''">收起正文</button>
        </view>
      </view>
    </view>
    <text v-else class="pending">正在读取协议…</text>
    <checkbox-group v-if="documents.length" @change="accepted = !!$event.detail.value.length">
      <label class="consent"><checkbox value="agree" :checked="accepted" color="#348372" />我已阅读并同意以上协议</label>
    </checkbox-group>
    <view v-if="error" class="login-status">
      <text class="status-message">{{ error }}</text>
      <button v-if="!documents.length" role="button" class="retry" aria-label="重新读取协议" :disabled="busy" @tap="load">重新读取</button>
    </view>
    <button role="button" class="submit-login" :aria-disabled="canSubmit ? 'false' : 'true'" :disabled="!canSubmit" @tap="submit">
      <image class="wechat-mark" src="/static/icons/fab-weixin-4ed39a.svg" mode="aspectFit" aria-hidden="true" />
      <text>{{ busy && documents.length ? '正在登录…' : '微信一键登录' }}</text>
    </button>
  </view>
</template>
<style scoped>
.wechat-login { padding: 16px; border-radius: 16px; color: var(--text, #f4f8f5); background: var(--surface, #213a36); }
.wechat-login.standalone { padding: 0; border-radius: 0; background: transparent; }
.login-title, .section-title, .pending { display: block; }
.login-title { margin-bottom: 14px; font-size: 20px; font-weight: 600; }
.section-title { margin: 0 0 10px 2px; font-size: 14px; font-weight: 600; }
.documents { background: var(--surface, #203c37); border: 1px solid var(--line, #38554f); border-radius: 15px; overflow: hidden; }
.document-item + .document-item { border-top: 1px solid var(--line, #38554f); }
.wechat-login .document-link { display: flex; align-items: center; gap: 10px; width: 100%; min-height: 56px; padding: 12px 16px; background: transparent; color: inherit; text-align: left; }
.document-name { flex: 1; font-size: 15px; font-weight: 550; overflow-wrap: anywhere; }
.version { max-width: 45%; font-size: 12px; line-height: 1.4; color: var(--muted, #bdcfc5); overflow-wrap: anywhere; }
.arrow { width: 7px; height: 7px; margin-right: 2px; flex-shrink: 0; border: solid var(--muted, #bdcfc5); border-width: 1.5px 1.5px 0 0; transform: rotate(45deg); }
.arrow.opened { transform: rotate(135deg); }
.reader { height: 220px; height: min(34vh, 270px); background: var(--bg, #142924); }
.reader-text { padding: 12px 16px; }
.document-paragraph { display: block; margin-bottom: 10px; font-size: 14px; line-height: 1.8; overflow-wrap: anywhere; }
.wechat-login .close-reader, .wechat-login .retry { color: var(--text, #e1eee8); font-size: 13px; min-height: 44px; background: transparent; }
.wechat-login .close-reader { width: 100%; }
.consent { display: flex; align-items: center; min-height: 48px; gap: 6px; margin-top: 8px; font-size: 13px; }
.consent checkbox { flex-shrink: 0; }
.pending, .status-message { color: var(--muted, #bdcfc5); font-size: 13px; }
.pending { padding: 14px 0; }
.login-status { display: flex; align-items: center; gap: 10px; min-height: 48px; margin-top: 6px; }
.status-message { flex: 1; line-height: 1.6; }
.wechat-login .retry { flex-shrink: 0; padding: 0 4px; text-decoration: underline; }
.wechat-login .submit-login { display: flex; align-items: center; justify-content: center; gap: 9px; margin-top: 12px; width: 100%; min-height: 50px; border-radius: 14px; background: #b9e4c9; color: #12382c; font-size: 16px; font-weight: 600; }
.wechat-login .submit-login[disabled] { opacity: .6; background: var(--surface, #28403a); border: 1px solid var(--line, #496157); color: var(--muted, #b9cfc4); }
.wechat-mark { width: 23px; height: 21px; filter: brightness(.45); }
.submit-login[disabled] .wechat-mark { filter: grayscale(1); }
</style>

<script setup lang="ts">
import { config } from '../../config';
import { ref } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import type { User } from '../../../../../contracts/models';
import { currentUser, hasSession } from '../../services/user-session';
import MotionButton from '../../components/MotionButton.vue';
import ScreenFrame from '../../components/ScreenFrame.vue';
const navigating = ref(false);
const user = ref<User | null>(null);
const signed = ref(false);
const loading = ref(false);
const failure = ref('');
let revision = 0;
async function loadAccount() {
  const current = ++revision;
  signed.value = hasSession();
  user.value = null;
  failure.value = '';
  loading.value = signed.value;
  if (!signed.value) return;
  try {
    const profile = await currentUser();
    if (current === revision) user.value = profile;
  } catch (e) {
    if (current === revision) {
      signed.value = hasSession();
      failure.value = (e as Error).message;
    }
  } finally { if (current === revision) loading.value = false; }
}
function openPage(path: 'login' | 'settings' | 'report') {
  if (navigating.value) return;
  navigating.value = true;
  uni.navigateTo({
    url: `/pages/${path}/index`,
    fail: () => {
      navigating.value = false;
      uni.showToast({ title: '页面未能打开，请重试', icon: 'none' });
    },
  });
}

onShow(() => {
  navigating.value = false;
  void loadAccount();
});
</script>

<template>
  <ScreenFrame :screen="12" primary gradient live-account>
    <view class="profile-pane screen-content">
      <text class="profile-title">我的</text>
      <view class="identity-panel">
        <image class="identity-landscape" src="/static/reference/lake.jpg" mode="aspectFill" aria-hidden="true" />
        <view class="identity-shade" />
        <MotionButton v-if="!signed" class="identity-row" aria-label="点击登录"
          feedback="card" :busy="navigating" @click="openPage('login')">
          <view class="avatar"><image class="avatar-icon" src="/static/icons/fas-user-a8c5bd.svg" mode="aspectFit" /></view>
          <view class="identity-info">
            <text class="identity-name">点击登录</text>
            <text class="account-detail">使用微信账号</text>
          </view>
          <view class="entry-arrow" aria-hidden="true"><view class="chevron" /></view>
        </MotionButton>
        <view v-else class="identity-row">
          <view class="avatar">
            <image v-if="user && user.avatarUrl" class="avatar-photo" :src="user.avatarUrl" mode="aspectFill" />
            <image v-else class="avatar-icon" src="/static/icons/fas-user-a8c5bd.svg" mode="aspectFit" />
          </view>
          <view class="identity-info">
            <text class="identity-name">{{ user ? user.nickname : (loading ? '正在读取资料…' : '个人资料') }}</text>
            <text v-if="user" class="account-detail">微信已登录</text>
            <text v-if="user && user.phoneMasked" class="account-detail">{{ user.phoneMasked }}</text>
          </view>
        </view>
      </view>
      <view v-if="failure" class="profile-error">
        <text>{{ failure }}</text>
        <MotionButton v-if="signed" class="retry" aria-label="重新读取资料" @click="loadAccount">重新读取资料</MotionButton>
      </view>
      <MotionButton v-if="signed && !config.useMock" class="settings-entry report-entry" feedback="card" aria-label="静心报告" :busy="navigating" @click="openPage('report')">
        <view class="settings-icon"><image src="/static/icons/fas-chart-simple-3fb3a3.svg" mode="aspectFit" /></view>
        <text class="settings-name">静心报告</text><view class="chevron" aria-hidden="true" />
      </MotionButton>
      <MotionButton class="settings-entry" feedback="icon" aria-label="设置" :busy="navigating" @click="openPage('settings')">
        <view class="settings-icon"><image src="/static/icons/fas-gear-f2eee4.svg" mode="aspectFit" /></view>
        <text class="settings-name">设置</text>
        <view class="chevron" aria-hidden="true" />
      </MotionButton>
    </view>
  </ScreenFrame>
</template>

<style scoped>
.profile-pane { padding: var(--top) 20px 32px; color: var(--text); }
.profile-title { display: block; font-size: 27px; font-weight: 650; line-height: 1.4; }
.identity-panel { position: relative; overflow: hidden; margin: 22px 0 16px; border-radius: 20px; background: #21423e; }
.identity-landscape, .identity-shade { position: absolute; inset: 0; width: 100%; height: 100%; pointer-events: none; }
.identity-shade { background: linear-gradient(95deg, rgba(13,40,36,.94), rgba(15,42,37,.80) 46%, rgba(16,38,33,.30)); }
.identity-panel .identity-row { display: flex; position: relative; align-items: center; gap: 14px; width: 100%; min-height: 148px; padding: 22px 18px; text-align: left; color: #fff; }
.avatar { display: flex; align-items: center; justify-content: center; width: 58px; height: 58px; flex-shrink: 0; border-radius: 50%; background: #37574e; border: 1px solid #82988b; overflow: hidden; }
.avatar-icon { width: 24px; height: 27px; }
.avatar-photo { width: 100%; height: 100%; }
.identity-name { display: block; font-size: 22px; font-weight: 650; line-height: 1.4; overflow-wrap: anywhere; }
.identity-info { flex: 1; min-width: 0; }
.account-detail { display: block; margin-top: 5px; font-size: 13px; color: #dae6df; overflow-wrap: anywhere; }
.chevron { display: block; flex-shrink: 0; width: 8px; height: 8px; border: solid currentColor; border-width: 1.5px 1.5px 0 0; transform: rotate(45deg); }
.entry-arrow { display: flex; justify-content: center; align-items: center; width: 32px; height: 32px; padding-right: 3px; border-radius: 50%; background: rgba(14,36,32,.64); color: #f0f6ef; }
.profile-pane .settings-entry { display: flex; align-items: center; gap: 12px; width: 100%; min-height: 62px; padding: 12px 19px; text-align: left; background: var(--surface); border: 1px solid var(--line); border-radius: 15px; color: var(--muted); }
.report-entry { margin-bottom:10px; }.settings-icon { display: flex; align-items: center; justify-content: center; width: 30px; height: 30px; background: #344e49; border-radius: 9px; }
.settings-icon image { width: 16px; height: 16px; }
.settings-name { flex: 1; font-size: 16px; font-weight: 500; color: var(--text); }
.profile-error { margin-bottom: 14px; color: var(--muted); font-size: 13px; }
.profile-error .retry { display: block; min-height: 44px; color: var(--text); }
</style>

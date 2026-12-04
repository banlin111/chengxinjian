<script setup lang="ts">
import PageShell from '../../components/PageShell.vue';
import WechatLogin from '../../components/WechatLogin.vue';

import { ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
const back = ref(false);
onLoad(options => { back.value = options?.returnTo === 'previous'; });
function returnToProfile() {
  if (back.value && getCurrentPages().length > 1) { uni.navigateBack(); return; }
  uni.switchTab({ url: '/pages/profile/index' });
}
</script>

<template>
  <PageShell>
    <view class="login-masthead">
      <image src="/static/reference/lake.jpg" mode="aspectFill" class="lake" aria-hidden="true" />
      <view class="shade" />
      <view class="heading"><text class="name">登录澄心涧</text><text class="subtitle">使用当前微信账号登录</text></view>
    </view>
    <view class="login-content">
      <WechatLogin standalone @authenticated="returnToProfile" />
    </view>
  </PageShell>
</template>
<style scoped>
.login-masthead { position: relative; height: 190px; height: clamp(154px, 46vw, 215px); overflow: hidden; background: #264d46; }
.lake, .shade { position: absolute; inset: 0; width: 100%; height: 100%; }
.shade { background: linear-gradient(15deg, #102c28 0%, rgba(18,50,43,.76) 38%, rgba(21,51,45,.16) 100%); }
.heading { position: absolute; left: 24px; bottom: 23px; color: #fff; }
.name, .subtitle { display: block; }
.name { font-size: 29px; line-height: 1.3; font-weight: 650; }
.subtitle { margin-top: 6px; color: #e0eae3; font-size: 14px; }
.login-content { padding: 25px 20px max(28px, env(safe-area-inset-bottom)); }
</style>

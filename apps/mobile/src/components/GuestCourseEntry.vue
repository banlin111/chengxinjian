<script setup lang="ts">
import { guestCourseId } from '../services/guest-course';
import { courseDetailRoute } from '../services/course-catalog';
import { usePreviewNavigation } from '../composables/usePreviewNavigation';
const { navigating, navigate } = usePreviewNavigation();
</script>
<template>
  <button role="button" class="guest-course" :disabled="navigating" @tap="navigate(courseDetailRoute(guestCourseId))">
    <image class="thumb" src="/static/course-sample/cover.jpg" mode="aspectFill" />
    <view class="copy"><text class="title">呼吸节拍</text><text class="meta">免登录体验 · 视频和音频</text></view>
    <image class="arrow" src="/static/ui/chevron.svg" mode="aspectFit" />
  </button>
</template>
<style scoped>
.guest-course { width: 100%; display: flex; align-items: center; gap: 12px; padding: 10px 12px; margin: 14px 0 0; border: 1px solid var(--line); border-radius: 14px; background: var(--surface); color: var(--text); text-align: left; }
.thumb { width: 54px; height: 42px; flex: none; border-radius: 7px; }
.copy { flex: 1; min-width: 0; }
.title, .meta { display: block; }
.title { font-size: 15px; font-weight: 600; line-height: 22px; }
.meta { color: var(--muted); font-size: 12px; line-height: 18px; }
.arrow { width: 12px; height: 12px; }
</style>

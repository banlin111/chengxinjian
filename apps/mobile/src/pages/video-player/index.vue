<script setup lang="ts">
import { mediaTitle } from '../../services/media-route';
import { ref } from 'vue';
import { onLoad, onHide, onShow } from '@dcloudio/uni-app';
import CourseLessonPlayer from '../../components/CourseLessonPlayer.vue';
import ScreenFrame from '../../components/ScreenFrame.vue';
const id = ref('');
const title = ref('视频课节');
const player = ref<InstanceType<typeof CourseLessonPlayer>>();
onLoad(q => { id.value = String(q?.lessonId || ''); title.value = mediaTitle(q?.title, '视频课节'); });
onHide(() => player.value?.hide());
onShow(() => player.value?.show());
</script>
<template>
  <CourseLessonPlayer v-if="id" ref="player" :lesson-id="id" :title="title" />
  <ScreenFrame v-else :screen="5"><view class="page-header"><text class="page-title">{{title}}</text><text class="page-subtitle">暂无可播放的视频</text></view></ScreenFrame>
</template>

<script setup lang="ts">
import { mediaTitle } from '../../services/media-route';
import { ref } from 'vue';
import { onHide, onLoad, onShow } from '@dcloudio/uni-app';
import TimerPractice from '../../components/TimerPractice.vue';
import PracticeAudio from '../../components/PracticeAudio.vue';
import CourseLessonPlayer from '../../components/CourseLessonPlayer.vue';
import PlayerScene from '../../components/PlayerScene.vue';
import ScreenFrame from '../../components/ScreenFrame.vue';
import { usePlayerPreviewStore } from '../../stores/player-preview';
import type { PlayerPreviewCourse } from '../../stores/player-preview';
import { sampleCourses } from '../../services/home';
import { config } from '../../config';
import { meditationPreviews } from '../../services/meditation-preview';
import { replayPreview } from '../../services/replay-preview';
import { coursePreviews, coursePlayerPreview } from '../../services/course-preview';
const preview = usePlayerPreviewStore();
const selectedCourse = ref<typeof preview.course>(null);
const fromHome = ref(false);
const sourceLabel = ref('首页精选');
const invalid = ref(false);
const lessonId = ref('');
const lessonTitle = ref('');
const lessonPlayer = ref<InstanceType<typeof CourseLessonPlayer> | null>(null);
const practice = ref<{ mode: 'guide' | 'mix'; id: string; seconds: number; background: boolean }>();
const visible = ref(true);
const timerPlayer = ref(false);
onHide(() => { visible.value = false; lessonPlayer.value?.hide(); });
onShow(() => { visible.value = true; lessonPlayer.value?.show(); });
onLoad(options => {
  if (!config.useMock && options?.from === 'practice') {
    timerPlayer.value = true;
    return;
  }
  if (!config.useMock && options?.practice) {
    const seconds = Number(options.seconds);
    if ((options.practice === 'guide' || options.practice === 'mix') && typeof options.id === 'string' && options.id && Number.isSafeInteger(seconds) && seconds > 0) {
      practice.value = { mode: options.practice, id: options.id, seconds, background: options.practice === 'guide' && options.background === '1' };
    } else invalid.value = true;
    return;
  }
  lessonTitle.value = mediaTitle(options?.title, '音频课节');
  if (!config.useMock && (options?.lessonId || options?.from === 'course' || options?.from === 'home')) {
    if (typeof options?.lessonId === 'string' && options.lessonId) lessonId.value = options.lessonId;
    else invalid.value = true;
    return;
  }
  if (!options || !['home','meditation','course','replay','practice'].includes(options.from || '')) return;
  const fromMeditation = options.from === 'meditation';
  const fromCourse = options.from === 'course';
  const fromReplay = options.from === 'replay';
  sourceLabel.value = options.from === 'practice' ? '练习打卡' : fromReplay ? '回放演示' : fromCourse ? '课程试听' : fromMeditation ? '冥想精选' : '首页精选';
  const fixtures: PlayerPreviewCourse[] = fromReplay ? [replayPreview] : fromCourse ? Object.values(coursePreviews).map(coursePlayerPreview) : fromMeditation ? Object.values(meditationPreviews) : sampleCourses;
  selectedCourse.value = preview.course?.id === options.courseId ? preview.course
    : (config.useMock || fromMeditation || fromCourse || fromReplay) ? fixtures.find(course => course.id === options.courseId) ?? null : null;
  fromHome.value = Boolean(selectedCourse.value);
  invalid.value = !selectedCourse.value;
});
</script>
<template>
  <TimerPractice v-if="timerPlayer" class="live-timer" :visible="visible" />
  <PracticeAudio v-else-if="practice" :mode="practice.mode" :guide-id="practice.id" :play-target="practice" :visible="visible" />
  <CourseLessonPlayer v-else-if="lessonId" ref="lessonPlayer" :lesson-id="lessonId" :title="lessonTitle" />
  <ScreenFrame v-else-if="invalid" :screen="5"><view class="page-header"><text class="page-title">暂时找不到这段音频</text><text class="page-subtitle">请返回重新选择。</text></view></ScreenFrame>
  <PlayerScene v-else :course="selectedCourse" :from-home="fromHome" :source-label="sourceLabel" />
</template>

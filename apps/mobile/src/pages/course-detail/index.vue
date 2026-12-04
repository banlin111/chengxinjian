<script setup lang="ts">
import { demoMediaUrl } from '../../services/media-origin';
import PlayerScene from '../../components/PlayerScene.vue';
import { usePlayerTransition } from '../../composables/usePlayerTransition';

import { computed, ref } from 'vue';
import { onLoad, onShow, onUnload } from '@dcloudio/uni-app';
import type { Course, Lesson } from '../../../../../contracts/models';
import { config } from '../../config';
import ScreenFrame from '../../components/ScreenFrame.vue';
import MotionButton from '../../components/MotionButton.vue';
import AppIcon from '../../components/AppIcon.vue';
import { useScreenPreview } from '../../composables/useScreenPreview';
import { coursePreviews, coursePlayerPreview } from '../../services/course-preview';
import { courseAccessLabels, getCourse, listLessons } from '../../services/course-catalog';
import { rememberLesson, clockTime, lessonPlayerRoute, waitForProgress } from '../../services/lesson-session';
import { guestPreview, guestCourseId, guestCourse, guestLessons, guestProgress } from '../../services/guest-course';
import { ApiError } from '../../services/http';
import { usePreviewNavigation } from '../../composables/usePreviewNavigation';
const { liked, followed, notice, action } = useScreenPreview(4);
const previewCourse = ref(coursePreviews.body);
const liveCourse = ref<Course | null>(null);
const liveLessons = ref<Lesson[]>([]);
const state = ref<'loading' | 'ready' | 'missing' | 'error'>(config.useMock ? 'ready' : 'loading');
const lessonPage = ref(0);
const hasMoreLessons = ref(false);
const lessonsLoading = ref(false);
const lessonError = ref('');
let courseId = '';
let requestVersion = 0;
let returningFromLesson = false;
const isBody = computed(() => config.useMock && previewCourse.value.id === coursePreviews.body.id);
const course = computed(() => {
  if (config.useMock) return { ...previewCourse.value, label: previewCourse.value.vip ? 'VIP 专享' : '课程预览' };
  const data = liveCourse.value;
  if (!data) return null;
  return {
    title: data.title, summary: data.description || data.summary, detailCoverUrl: demoMediaUrl(data.coverUrl),
    label: courseAccessLabels[data.accessPolicy], lessonCount: data.lessonCount, minutes: Math.round(data.totalSeconds / 60),
  };
});
const totalDuration = computed(() => {
  if (config.useMock) return previewCourse.value.minutes ? `${previewCourse.value.minutes} 分钟` : '';
  const seconds = liveCourse.value?.totalSeconds || 0;
  return seconds > 0 ? (seconds < 60 ? `${seconds} 秒` : `${Math.round(seconds / 60)} 分钟`) : '';
});
const summary = computed(() => isBody.value ? '从脚到头的 12 段式扫描，逐节放松肌肉与神经，缓解久坐紧张与入睡困难。' : course.value?.summary);
const purchaseLabel = computed(() => previewCourse.value.priceYuan === null ? '价格待确认' : `¥${previewCourse.value.priceYuan} 买断`);
const previewLessons = computed(() => [
  { id: 'preview-01', number: '01', title: previewCourse.value.firstLesson, duration: isBody.value ? '12:30 · 试听' : '试听演示 · 时长待配置', playable: true, label: '免费' },
  ...(isBody.value ? [
    { id: 'preview-02', number: '02', title: '脚与小腿的觉察', duration: '15:00', playable: false, label: '锁定' },
    { id: 'preview-03', number: '03', title: '腹腔与呼吸的空间', duration: '14:20', playable: false, label: '锁定' },
  ] : []),
]);
const lessons = computed(() => config.useMock ? previewLessons.value : liveLessons.value.map((lesson, index) => {
  const playable = lesson.access.allowed && lesson.access.reason !== 'locked';
  const trial = playable && lesson.access.reason === 'trial';
  return {
    id: lesson.id, title: lesson.title, number: String(index + 1).padStart(2, '0'),
    duration: [lesson.mediaKind === 'audio' ? '音频' : lesson.mediaKind === 'video' ? '视频' : '',
      clockTime(trial ? lesson.access.trialSeconds : lesson.durationSeconds)].filter(Boolean).join(' · '),
    playable, label: !playable ? '锁定' : trial ? (lesson.mediaKind === 'video' ? '试看' : '试听')
      : lesson.completed ? '重新学习' : lesson.resumeSeconds > 0 ? '继续学习' : '开始学习',
  };
}));
const { state: playerTransition, busy: playerBusy, open: openPlayer, close: closePlayer } = usePlayerTransition(false);
const { navigating: routeNavigating, navigate } = usePreviewNavigation();
const navigating = computed(() => routeNavigating.value || playerBusy.value);
async function loadDetail() {
  if (guestPreview && courseId === guestCourseId) {
    liveCourse.value = guestCourse;
    liveLessons.value = guestLessons.map(lesson => ({ ...lesson, ...guestProgress(lesson) }));
    state.value = 'ready';
    return;
  }
  if (!courseId) { state.value = 'missing'; return; }
  const version = ++requestVersion;
  state.value = 'loading';
  try {
    await waitForProgress();
    const pages = Array.from({ length: Math.max(1, lessonPage.value) }, (_, index) => listLessons(courseId, index + 1));
    const [data, results] = await Promise.all([getCourse(courseId), Promise.all(pages)]);
    if (version !== requestVersion) return;
    liveCourse.value = data;
    const result = results[results.length - 1];
    liveLessons.value = results.flatMap(page => page.items);
    lessonPage.value = result.page;
    hasMoreLessons.value = result.page * result.pageSize < result.total;
    state.value = 'ready';
  } catch (error) {
    if (version === requestVersion) state.value = error instanceof ApiError && error.status === 404 ? 'missing' : 'error';
  }
}
async function loadMoreLessons() {
  if (lessonsLoading.value) return;
  const version = requestVersion;
  lessonsLoading.value = true;
  lessonError.value = '';
  try {
    const result = await listLessons(courseId, lessonPage.value + 1);
    if (version !== requestVersion) return;
    liveLessons.value = [...liveLessons.value, ...result.items];
    lessonPage.value = result.page;
    hasMoreLessons.value = result.page * result.pageSize < result.total;
  } catch (error) {
    if (version !== requestVersion) return;
    if (error instanceof ApiError && error.status === 404) state.value = 'missing';
    else lessonError.value = '暂时无法加载更多课节';
  } finally {
    if (version === requestVersion) lessonsLoading.value = false;
  }
}
onLoad(options => {
  courseId = options?.courseId || '';
  if (!config.useMock) { void loadDetail(); return; }
  if (!courseId) return;
  const found = Object.values(coursePreviews).find(item => item.id === courseId);
  if (found) previewCourse.value = found;
  else state.value = 'missing';
});
onUnload(() => { requestVersion++; });
onShow(() => {
  if (returningFromLesson) { returningFromLesson = false; void loadDetail(); }
});
function selectLesson(lesson: { id:string; title:string; number: string; playable: boolean }) {
  if (!config.useMock) {
    if (lesson.playable) {
      const record = liveLessons.value.find(item => item.id === lesson.id);
      if (record && liveCourse.value) rememberLesson(liveCourse.value, record, Number(lesson.number));
      if (!navigating.value) {
        returningFromLesson = true;
        navigate(lessonPlayerRoute(lesson.id, lesson.title));
      }
    }
    else notice('课节锁定', '当前没有本节的播放权限。');
    return;
  }
  if (lesson.playable) playPreview();
  else membershipPreview();
}
function playPreview() {
  if (navigating.value) return;
  openPlayer(coursePlayerPreview(previewCourse.value), { from: 'course', label: '课程试听', selector: '.course-hero-image', fallbackSelector: '#course-player-origin' });
}
function membershipPreview() {
  if (navigating.value) return;
  if (previewCourse.value.vip) navigate('/pages/membership/index');
  else notice('课程权益', '当前示例未确认会员权益，具体以后端配置为准。');
}
function purchasePreview() {
  if (navigating.value) return;
  if (previewCourse.value.priceYuan === null) notice('价格待确认', '当前示例没有确定售价，暂不提供购买。');
  else action(purchaseLabel.value);
}
</script>

<template>
  <!-- #ifdef MP-WEIXIN -->
  <page-meta :page-style="playerTransition.nativeOpen ? 'overflow:hidden' : ''" />
  <page-container v-if="playerTransition.nativeOpen" :show="playerTransition.nativeOpen" :duration="0" :overlay="false" :z-index="1000"
    custom-style="height:0;background:transparent;" @beforeleave="closePlayer" />
  <!-- #endif -->

  <ScreenFrame v-if="state === 'ready' && course" :screen="4" :footer="config.useMock">
    <view class="course-hero" aria-hidden="true">
      <image class="course-hero-image" mode="aspectFill" :src="course.detailCoverUrl" />
      <view class="course-hero-shade" />
    </view>
    <view class="course-detail-content screen-content">
      <view class="course-badges">
        <view class="course-badge course-access"><AppIcon v-if="config.useMock && previewCourse.vip" asset="fas-crown-ffffff" /><text>{{ course.label }}</text></view>
        <text class="course-badge course-length">{{ course.lessonCount }} 节{{ totalDuration ? ` · ${totalDuration}` : '' }}</text>
      </view>
      <text class="course-detail-title">{{ course.title }}</text>
      <text class="course-summary">{{ summary }}</text>
      <view v-if="isBody" class="course-teacher">
        <image class="teacher-avatar" mode="aspectFill" src="/static/prototype/b3732e014658.jpg" />
        <view class="teacher-copy">
          <view class="teacher-heading"><text class="teacher-name">林涧</text><view class="teacher-verified"><AppIcon asset="fas-circle-check-e9c08a" /><text>认证导师</text></view></view>
          <text class="teacher-description">正念减压 MBSR 认证 · 从业 9 年</text>
        </view>
        <MotionButton class="teacher-follow" :class="{ 'is-followed': followed }" feedback="icon" :busy="navigating" :aria-label="followed ? '取消关注林涧' : '关注林涧'" :aria-pressed="followed ? 'true' : 'false'" data-action="+ 关注" @click="followed = !followed"><text>{{ followed ? '已关注' : '+ 关注' }}</text></MotionButton>
      </view>
      <view class="course-directory">
        <view class="directory-heading"><text class="directory-title">课程目录</text><text class="directory-count">共 {{ course.lessonCount }} 节</text></view>
        <view class="lesson-list">
          <view v-for="lesson in lessons" :key="lesson.id" :id="config.useMock && lesson.playable ? 'course-player-origin' : undefined"><MotionButton class="course-lesson" feedback="icon" :busy="navigating" :aria-label="`${lesson.number} ${lesson.title}`" :data-action="`${lesson.number} ${lesson.title}`" @click="selectLesson(lesson)">
            <view class="lesson-number" :class="{ 'lesson-play': lesson.playable }"><AppIcon v-if="lesson.playable" asset="fas-play-ffffff" /><text v-else>{{ lesson.number }}</text></view>
            <view class="lesson-copy"><text class="lesson-title">{{ lesson.number }} {{ lesson.title }}</text><text class="lesson-duration">{{ lesson.duration }}</text></view>
            <text v-if="lesson.playable" class="lesson-free">{{ lesson.label }}</text><view v-else class="lesson-lock"><AppIcon asset="fas-lock-a8c5bd" /><text v-if="!config.useMock">{{ lesson.label }}</text></view>
          </MotionButton></view>
        </view>
        <MotionButton v-if="config.useMock" class="directory-more" feedback="icon" :busy="navigating" :aria-label="`展开全部 ${course.lessonCount} 节`" :data-action="`展开全部 ${course.lessonCount} 节`" @click="notice('课程目录', '当前为示例目录，完整课节将在接入后端后展示。')"><text>展开全部 {{ course.lessonCount }} 节</text><AppIcon asset="fas-chevron-down-a8c5bd" /></MotionButton>
        <text v-else-if="!lessons.length" class="lesson-duration">暂无已发布课节</text>
        <view v-if="lessonError" class="lesson-duration">{{ lessonError }}</view>
        <MotionButton v-if="hasMoreLessons" class="directory-more" :busy="lessonsLoading" @click="loadMoreLessons">{{ lessonsLoading ? '正在加载…' : lessonError ? '重新加载课节' : '加载更多课节' }}</MotionButton>
      </view>
    </view>
    <view v-if="config.useMock" class="course-footer screen-footer">
      <view class="course-purchase-bar">
        <MotionButton class="course-save" :class="{ 'is-saved': liked }" feedback="icon" :busy="navigating" :aria-label="liked ? '取消收藏' : '收藏'" :aria-pressed="liked ? 'true' : 'false'" data-action="收藏" @click="liked = !liked"><view class="save-heart"><AppIcon :asset="liked ? 'fas-heart-3fb3a3' : 'far-heart-a8c5bd'" /></view><text>{{ liked ? '已收藏' : '收藏' }}</text></MotionButton>
        <MotionButton class="course-buy" feedback="icon" :busy="navigating" :aria-label="purchaseLabel" :data-action="purchaseLabel" @click="purchasePreview">{{ purchaseLabel }}</MotionButton>
        <MotionButton class="course-membership" feedback="icon" :busy="navigating" :aria-label="previewCourse.vip ? '开通会员 0 元学' : '权益待确认'" :data-action="previewCourse.vip ? '开通会员 0 元学' : '权益待确认'" @click="membershipPreview">{{ previewCourse.vip ? '开通会员 0 元学' : '权益待确认' }}</MotionButton>
      </view>
    </view>
  </ScreenFrame>
  <ScreenFrame v-else :screen="4">
    <view class="page-header">
      <text class="page-title">{{ state === 'loading' ? '正在加载课程…' : state === 'missing' ? '暂时找不到这门课程' : '暂时无法加载课程' }}</text>
      <text v-if="state === 'missing'" class="page-subtitle">请返回课程库重新选择。</text>
      <MotionButton v-if="state === 'error'" class="directory-more" @click="loadDetail">重新加载</MotionButton>
    </view>
  </ScreenFrame>
  <PlayerScene v-if="playerTransition.nativeOpen || playerTransition.expansion" :transition-state="playerTransition" @close="closePlayer" />
</template>

<style scoped>
.course-hero { position: absolute; top: 0; left: 0; right: 0; height: calc(var(--top) + 216px); overflow: hidden; }
.course-hero-image { width: 100%; height: 100%; }
.course-hero-shade { position: absolute; inset: 0; background: linear-gradient(to bottom,rgba(15,29,31,.32),rgba(15,29,31,.18) 40%,var(--bg) 100%); }
.course-detail-content { padding: calc(var(--top) + 164px) 20px 0; color: var(--text); }
.course-badges { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.course-badge { display: inline-flex; align-items: center; gap: 4px; padding: 4px 10px; border-radius: 20px; font-size: 10px; line-height: 18px; }
.course-access { color: #fff; font-weight: 600; background-image: linear-gradient(110deg,#3FB3A3,#6FCABB); }
.course-length { color: var(--muted); background: rgba(255,255,255,.12); }
.course-detail-title { display: block; margin-top: 10px; font-size: 22px; font-weight: 700; line-height: 31px; }
.course-summary { display: block; margin-top: 8px; color: var(--muted); font-size: 12px; line-height: 21px; }
.course-teacher { display: flex; align-items: center; gap: 10px; margin-top: 18px; padding: 12px; border: 1px solid var(--line); border-radius: 16px; background: var(--surface); }
.teacher-avatar { width: 44px; height: 44px; border-radius: 50%; flex-shrink: 0; }
.teacher-copy { flex: 1; min-width: 0; }
.teacher-heading { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; }
.teacher-name { font-size: 14px; font-weight: 600; line-height: 22px; }
.teacher-verified { display: flex; align-items: center; gap: 3px; color: var(--gold); font-size: 10px; }
.teacher-description { display: block; margin-top: 3px; color: var(--muted); font-size: 10px; line-height: 17px; }
.teacher-follow { display: flex; align-items: center; justify-content: center; min-width: 62px; min-height: 44px; flex-shrink: 0; color: var(--accent); font-size: 11px; }
.teacher-follow text { display: block; padding: 6px 10px; border: 1px solid var(--accent); border-radius: 20px; }
.teacher-follow.is-followed text { background: var(--surface); border-color: var(--line); color: var(--muted); }
.course-directory { margin-top: 22px; }
.directory-heading { display: flex; align-items: baseline; gap: 8px; margin-bottom: 12px; }
.directory-title { font-size: 16px; font-weight: 700; line-height: 24px; }
.directory-count { font-size: 11px; color: var(--muted); }
.lesson-list { display: flex; flex-direction: column; gap: 8px; }
.course-lesson { display: flex; align-items: center; gap: 12px; width: 100%; min-height: 62px; padding: 10px 12px; border-radius: 13px; background-image: linear-gradient(var(--surface),var(--surface)); text-align: left; }
.lesson-number { display: flex; align-items: center; justify-content: center; flex-shrink: 0; width: 28px; height: 28px; border-radius: 50%; background: rgba(255,255,255,.12); color: var(--muted); font-size: 10px; }
.lesson-play { background: var(--accent); font-size: 9px; }
.lesson-copy { flex: 1; min-width: 0; }
.lesson-title { display: block; color: var(--text); font-size: 14px; font-weight: 600; line-height: 21px; overflow-wrap: anywhere; }
.lesson-duration { display: block; color: var(--muted); font-size: 12px; line-height: 18px; }
.lesson-free { color: var(--gold); font-size: 10px; flex-shrink: 0; }.lesson-lock { font-size: 12px; }
.directory-more { display: flex; align-items: center; justify-content: center; gap: 7px; min-height: 44px; width: 100%; margin-top: 4px; color: var(--muted); font-size: 11px; }
.course-footer.screen-footer { padding-left: 20px; padding-right: 20px; background: linear-gradient(transparent,var(--bg) 30%); color: var(--text); }
.course-purchase-bar { display: flex; align-items: center; gap: 8px; padding: 10px; border: 1px solid var(--line); border-radius: 16px; background: var(--bg); }
.course-save { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 3px; flex-shrink: 0; width: 44px; min-height: 46px; font-size: 10px; color: var(--muted); }
.save-heart { display: flex; font-size: 19px; transform: scale(1); transition: transform 320ms cubic-bezier(.22,1.4,.36,1); }
.is-saved { color: var(--accent); }.is-saved .save-heart { transform: scale(1.12); }
.course-buy, .course-membership { display: flex; align-items: center; justify-content: center; flex: 1; min-width: 0; min-height: 46px; padding: 8px 5px; border-radius: 11px; font-size: 12px; font-weight: 600; line-height: 18px; text-align: center; }
.course-buy { color: #0F1D1F; background-image: linear-gradient(110deg,#E9C08A,#D9A35C); }
.course-membership { flex: 1.25; color: #fff; background-image: linear-gradient(110deg,#3FB3A3,#6FCABB); }
@media (max-width: 350px) { .course-detail-content { padding-left: 16px; padding-right: 16px; }.course-footer.screen-footer { padding-left: 12px; padding-right: 12px; }.course-teacher { gap: 8px; padding: 10px; }.teacher-avatar { width: 38px; height: 38px; }.course-detail-title { font-size: 21px; } }
@media (prefers-reduced-motion: reduce) { .save-heart { transition: none; transform: none; } }
</style>
<style>
.pdf-screen[data-screen="4"].screen-with-footer { padding-bottom: calc(112px + env(safe-area-inset-bottom)); }
</style>

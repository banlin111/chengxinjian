<script setup lang="ts">
import { demoMediaUrl } from '../../services/media-origin';
import GuestCourseEntry from '../../components/GuestCourseEntry.vue';
import { guestPreview } from '../../services/guest-course';
import { computed, ref } from 'vue';
import { onLoad, onUnload } from '@dcloudio/uni-app';
import type { Category, Course } from '../../../../../contracts/models';
import { config } from '../../config';
import ScreenFrame from '../../components/ScreenFrame.vue';
import MotionButton from '../../components/MotionButton.vue';
import AppIcon from '../../components/AppIcon.vue';
import { courseFilters, coursePreviews } from '../../services/course-preview';
import { courseAccessLabels, courseDetailRoute, formatLearners, listCourseCategories, listCourses } from '../../services/course-catalog';
import { usePreviewNavigation } from '../../composables/usePreviewNavigation';

const { navigating, navigate } = usePreviewNavigation();
const selectedFilter = ref('all');
const categories = ref<Category[]>([]);
const categoriesFailed = ref(false);
const items = ref<Course[]>([]);
const page = ref(0);
const hasMore = ref(false);
const loading = ref(false);
const error = ref('');
let requestVersion = 0;
let disposed = false;

const filters = computed(() => config.useMock ? courseFilters : [
  { id: 'all', label: '全部' },
  ...categories.value.map(category => ({ id: category.id, label: category.name })),
]);
function catalogCard(course: Course) {
  return {
    id: course.id, title: course.title, coverUrl: course.coverUrl, summary: course.summary,
    lessonCount: course.lessonCount, duration: course.totalSeconds > 0 ? (course.totalSeconds < 60 ? course.totalSeconds + ' 秒' : Math.round(course.totalSeconds / 60) + ' 分钟') : '',
    learners: formatLearners(course.learnerCount), label: courseAccessLabels[course.accessPolicy],
  };
}
const featured = computed(() => config.useMock
  ? { ...coursePreviews.camp, label: `¥${coursePreviews.camp.priceYuan}` }
  : items.value.length > 0 && selectedFilter.value === 'all' ? catalogCard(items.value[0]) : null);
const courses = computed(() => {
  if (config.useMock) {
    const filter = courseFilters.find(item => item.id === selectedFilter.value) ?? courseFilters[0];
    const course = coursePreviews[filter.preview];
    return [{ ...course, duration: course.minutes ? course.minutes + ' 分钟' : '', label: course.vip ? '会员课程' : course.hot ? '热' : '' }];
  }
  return items.value.slice(featured.value ? 1 : 0).map(catalogCard);
});

async function loadCategories() {
  categoriesFailed.value = false;
  try {
    const result = await listCourseCategories();
    if (!disposed) categories.value = result;
  } catch { if (!disposed) categoriesFailed.value = true; }
}
async function loadCourses(nextPage = 1) {
  const version = ++requestVersion;
  loading.value = true;
  error.value = '';
  if (nextPage === 1) {
    items.value = [];
    page.value = 0;
    hasMore.value = false;
  }
  try {
    const result = await listCourses(nextPage, selectedFilter.value === 'all' ? '' : selectedFilter.value);
    if (version !== requestVersion) return;
    items.value = nextPage === 1 ? result.items : [...items.value, ...result.items];
    page.value = result.page;
    hasMore.value = result.page * result.pageSize < result.total;
  } catch (cause) {
    if (version === requestVersion) error.value = cause instanceof Error ? cause.message : '课程暂时无法加载';
  } finally {
    if (version === requestVersion) loading.value = false;
  }
}
function selectFilter(id: string) {
  if (navigating.value || id === selectedFilter.value) return;
  selectedFilter.value = id;
  if (!config.useMock) void loadCourses();
}
function loadNext() { if (!loading.value) void loadCourses(page.value + 1); }
function openCourse(item: { id: string }) { navigate(courseDetailRoute(item.id)); }
onLoad(() => {
  if (config.useMock) return;
  void loadCategories();
  void loadCourses();
});
onUnload(() => { disposed = true; requestVersion++; });
</script>

<template>
  <ScreenFrame :screen="3" primary gradient>
    <view class="courses-content screen-content">
      <text class="courses-title">课程</text>
      <GuestCourseEntry v-if="guestPreview" />
      <MotionButton class="courses-search" feedback="icon" :busy="navigating" :aria-label="config.useMock ? '搜索课程 / 导师 / 专题' : '搜索课程 / 冥想'"
        @click="navigate('/pages/search/index')">
        <AppIcon asset="fas-magnifying-glass-a8c5bd" /><text>{{ config.useMock ? '搜索课程 / 导师 / 专题' : '搜索课程 / 冥想' }}</text>
      </MotionButton>

      <scroll-view scroll-x :show-scrollbar="false">
      <view class="course-filters" role="group" aria-label="课程分类筛选">
        <MotionButton v-for="item in filters" :key="item.id" class="course-filter" feedback="icon"
          :busy="navigating" :aria-label="item.label" :aria-pressed="selectedFilter === item.id ? 'true' : 'false'"
          :data-action="item.label" @click="selectFilter(item.id)">
          <view class="filter-pill" :class="{ 'filter-active': selectedFilter === item.id }">{{ item.label }}</view>
        </MotionButton>
      </view>
      </scroll-view>
      <MotionButton v-if="categoriesFailed" class="catalog-action" @click="loadCategories">重新加载课程分类</MotionButton>

      <MotionButton v-if="featured" class="featured-course" feedback="icon" :busy="navigating" :aria-label="featured.title" :data-action="featured.title" @click="openCourse(featured)">
        <image class="featured-cover" :src="demoMediaUrl(featured.coverUrl)" mode="aspectFill" />
        <view class="featured-shade" />
        <view class="featured-info">
          <view class="featured-copy"><text class="featured-title">{{ featured.title }}</text><text class="featured-meta">{{ featured.lessonCount }} 节 · 已 {{ featured.learners }}人加入</text></view>
          <text class="featured-price">{{ featured.label }}</text>
        </view>
      </MotionButton>

      <view class="course-list" aria-live="polite">
        <MotionButton v-for="course in courses" :key="course.id" class="course-row" feedback="icon" :busy="navigating" :aria-label="course.title" :data-action="course.title" @click="openCourse(course)">
          <image class="course-cover" :src="demoMediaUrl(course.coverUrl)" mode="aspectFill" />
          <view class="course-copy">
            <view class="course-title-line">
              <text class="course-row-title">{{ course.title }}</text>
            </view>
            <text v-if="course.label" class="course-badge">{{ course.label }}</text>
            <text class="course-summary">{{ course.summary }}</text>
            <view class="course-meta"><AppIcon asset="fas-user-a8c5bd" /><text>{{ course.learners }} · 共 {{ course.lessonCount }} 节{{ course.duration ? ' · ' + course.duration : '' }}</text></view>
          </view>
        </MotionButton>
        <text v-if="loading" class="catalog-status">正在加载课程…</text>
        <view v-else-if="error" class="catalog-status">
          <text>{{ error }}</text>
          <MotionButton class="catalog-action" @click="loadNext">重新加载</MotionButton>
        </view>
        <text v-else-if="!courses.length && !featured" class="catalog-status">这个分类暂无课程</text>
        <MotionButton v-else-if="hasMore" class="catalog-action" @click="loadNext">加载更多课程</MotionButton>
      </view>
    </view>
  </ScreenFrame>
</template>

<style scoped>
.courses-content { padding: var(--top) 20px 0; }
.courses-title { display: block; padding-left: 4px; color: var(--text); font-size: 22px; font-weight: 700; line-height: 33px; letter-spacing: -.35px; }
.courses-search { display: flex; align-items: center; gap: 8px; width: 100%; min-height: 44px; margin-top: 12px; padding: 10px 16px; border: 1px solid rgba(255,255,255,.14); border-radius: 24px; background-image: linear-gradient(rgba(255,255,255,.1),rgba(255,255,255,.1)); color: var(--muted); font-size: 12px; line-height: 20px; text-align: left; }
.course-filters { display: flex; gap: 8px; margin-top: 10px; }
.course-filter { display: flex; flex-shrink: 0; align-items: center; justify-content: center; min-height: 44px; min-width: 44px; border-radius: 24px; }
.filter-pill { padding: 7px 15px; border: 1px solid rgba(255,255,255,.08); border-radius: 24px; background: rgba(255,255,255,.08); color: var(--muted); font-size: 12px; line-height: 18px; white-space: nowrap; transition: background-color 160ms ease, color 160ms ease, border-color 160ms ease; }
.filter-active { background: #3FB3A3; color: #0F1D1F; border-color: #3FB3A3; font-weight: 600; }
.featured-course { position: relative; display: block; width: 100%; height: 176px; margin-top: 10px; overflow: hidden; border-radius: 18px; text-align: left; background: #16302F; }
.featured-cover { position: absolute; inset: 0; width: 100%; height: 100%; }
.featured-shade { position: absolute; inset: 0; background: linear-gradient(180deg,rgba(15,29,31,0) 20%,rgba(15,29,31,.12) 45%,rgba(15,29,31,.92) 100%); }
.featured-info { position: absolute; left: 14px; right: 14px; bottom: 14px; display: flex; align-items: flex-end; justify-content: space-between; gap: 10px; }
.featured-copy { min-width: 0; flex: 1; }
.featured-title { display: block; color: #fff; font-size: 15px; font-weight: 700; line-height: 23px; }
.featured-meta { display: block; margin-top: 3px; color: #C4D7D1; font-size: 10px; line-height: 17px; }
.featured-price { flex-shrink: 0; padding: 7px 12px; border-radius: 24px; background: linear-gradient(100deg,#E9C08A,#D9A35C); color: #172522; font-size: 12px; font-weight: 700; line-height: 18px; }
.course-list { margin-top: 16px; min-height: 116px; }
.course-row + .course-row { margin-top: 8px; }
.catalog-status { display: block; padding: 16px 0; color: var(--muted); text-align: center; }
.catalog-action { display: block; width: 100%; min-height: 44px; color: var(--accent); font-size: 12px; }
.course-row { display: flex; align-items: center; gap: 12px; width: 100%; min-height: 116px; padding: 12px; border: 1px solid rgba(255,255,255,.12); border-radius: 18px; background-image: linear-gradient(rgba(255,255,255,.055),rgba(255,255,255,.055)); text-align: left; }
.course-cover { flex-shrink: 0; width: 88px; height: 84px; border-radius: 12px; }
.course-copy { min-width: 0; flex: 1; }
.course-title-line { display: flex; align-items: center; gap: 6px; }
.course-row-title { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; overflow: hidden; color: var(--text); font-size: 14px; font-weight: 600; line-height: 21px; }
.course-badge { display: inline-block; padding: 1px 6px; border-radius: 5px; color: var(--accent); background: rgba(63,179,163,.2); font-size: 10px; }
.course-summary { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; overflow: hidden; margin-top: 5px; color: var(--muted); font-size: 11px; line-height: 18px; }
.course-meta { display: flex; align-items: center; gap: 4px; margin-top: 7px; color: var(--muted); font-size: 10px; line-height: 16px; }
@media (min-width: 390px) and (max-width: 599px) {
  .courses-title { font-size: 24px; line-height: 36px; }
  .featured-course { height: 188px; }
}
@media (max-width: 350px) {
  .courses-content { padding-left: 16px; padding-right: 16px; }
  .course-filters { gap: 5px; }
  .filter-pill { padding: 7px 12px; }
  .featured-title { font-size: 14px; line-height: 21px; }
  .course-row { gap: 10px; padding: 11px; }
  .course-cover { width: 68px; height: 82px; }
  .course-row-title { font-size: 13px; line-height: 20px; }
}
@media (prefers-reduced-motion: reduce) { .filter-pill { transition: none; } }
</style>
<style>
.pdf-screen[data-screen="3"] { min-height: 0; padding-bottom: 0; }
</style>

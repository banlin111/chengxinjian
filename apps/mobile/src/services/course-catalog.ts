import type { AccessPolicy, Category, Course, Lesson, Page } from '../../../../contracts/models';
import { get } from './http';
import { catalogGet } from './user-session';

export const courseAccessLabels: Record<AccessPolicy, string> = {
  free: '免费',
  purchase: '单课购买',
  member: '会员课程',
  member_or_purchase: '会员可学 · 可单购',
};

export function formatLearners(count: number) {
  return count >= 10000 ? `${(count / 10000).toFixed(1)}万` : String(count);
}

export function listCourseCategories() {
  return get<Category[]>('/categories?kind=course');
}

const pageSize = 20;
export function listCourses(page: number, categoryId: string) {
  const category = categoryId ? `&categoryId=${encodeURIComponent(categoryId)}` : '';
  return catalogGet<Page<Course>>(`/courses?page=${page}&pageSize=${pageSize}&sort=newest${category}`);
}

export function getCourse(id: string) {
  return catalogGet<Course>(coursePath(id));
}

export function listLessons(id: string, page: number) {
  return catalogGet<Page<Lesson>>(`${coursePath(id)}/lessons?page=${page}&pageSize=${pageSize}`);
}

function coursePath(id: string) {
  return `/courses/${encodeURIComponent(id)}`;
}

export function courseDetailRoute(id: string) {
  return `/pages/course-detail/index?courseId=${encodeURIComponent(id)}`;
}

export function courseAccessLabel(course: Course) {
  const price = course.priceFen > 0 ? ` ¥${(course.priceFen / 100).toFixed(2)}` : '';
  switch (course.accessPolicy) {
    case 'free': return '免费';
    case 'member': return '会员专享';
    case 'purchase': return `单课购买${price}`;
    case 'member_or_purchase': return `会员可学 · 单课${price}`;
  }
}

export function lessonAccessLabel(lesson: Lesson) {
  if (lesson.access.reason === 'trial') return `试听 ${lesson.access.trialSeconds} 秒`;
  if (!lesson.access.allowed) return '需解锁';
  if (lesson.completed) return '已完成';
  if (lesson.resumeSeconds > 0) return '继续学习';
  return '开始学习';
}

export function durationLabel(seconds: number) {
  const minutes = Math.floor(seconds / 60);
  return `${minutes}:${String(seconds % 60).padStart(2, '0')}`;
}

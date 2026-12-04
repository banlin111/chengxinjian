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

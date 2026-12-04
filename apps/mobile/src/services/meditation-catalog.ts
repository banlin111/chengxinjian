import type { Category, Meditation, Page } from '../../../../contracts/models';
import { catalogGet } from './user-session';
import { demoMediaUrl } from './media-origin';

export const meditationCategories = () => catalogGet<Category[]>('/categories?kind=meditation');
export function meditationPage(page: number, category?: string) {
  return catalogGet<Page<Meditation>>('/meditations?pageSize=20&page=' + page +
    (category && category !== 'all' ? '&categoryId=' + encodeURIComponent(category) : ''));
}
export function guideCard(item: Meditation) {
  return { id: item.id, title: item.title, totalSeconds: item.durationSeconds, coverUrl: demoMediaUrl(item.coverUrl),
    vip: item.accessPolicy === 'member', teacher: '', listeners: '' };
}

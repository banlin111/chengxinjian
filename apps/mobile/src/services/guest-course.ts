import type { Course, Lesson } from '../../../../contracts/models';

export const guestPreview = import.meta.env.MODE === 'wechat-preview' && import.meta.env.VITE_STAGING_DEMO_MEDIA !== 'true';
export function devtoolsVideoUrl(ticketUrl?: string) {
  // #ifdef MP-WEIXIN
  const media = import.meta.env.VITE_PREVIEW_MEDIA_ORIGIN;
  if (guestPreview && media && uni.getSystemInfoSync().platform === 'devtools') {
    if (!ticketUrl) return media + '/breathing.mp4';
    const objectOrigin = import.meta.env.VITE_PREVIEW_OBJECT_ORIGIN;
    if (objectOrigin && ticketUrl.startsWith(objectOrigin + '/object/')) {
      return media + ticketUrl.slice(objectOrigin.length);
    }
  }
  // #endif
  return ticketUrl || '';
}
export const guestCourseId = 'preview-breathing';
const base = '/static/course-sample/';
const record = { version: 1, createdAt: '2026-11-21T00:00:00Z', updatedAt: '2026-11-21T00:00:00Z' };
const access = { allowed: true, reason: 'free' as const, trialSeconds: 0, expiresAt: null };
export const guestCourse: Course = {
  ...record, id: guestCourseId, title: '呼吸节拍', summary: '跟随画面或提示音，完成两个呼吸循环。', description: '',
  coverUrl: base + 'cover.jpg', categoryId: '', teacherId: '', difficulty: 'beginner', totalSeconds: 24,
  lessonCount: 2, priceFen: 0, originalPriceFen: null, accessPolicy: 'free', access,
  favorite: false, liked: false, likeCount: 0, learnerCount: 0, progressPercent: 0, status: 'published',
};
const lesson = { ...record, courseId: guestCourseId, durationSeconds: 12, trialSeconds: 0, access,
  resumeSeconds: 0, completed: false, status: 'published' as const };
export const guestLessons: Lesson[] = [
  { ...lesson, id: 'preview-breathing-video', title: '12 秒呼吸练习', mediaKind: 'video', sort: 1 },
  { ...lesson, id: 'preview-breathing-audio', title: '呼吸提示音', mediaKind: 'audio', sort: 2 },
];

export function guestLesson(id: string) {
  return guestPreview ? guestLessons.find(item => item.id === id) : undefined;
}
export function guestProgress(lesson: Lesson) {
  const seconds = Number(uni.getStorageSync('cxj.preview.progress.' + lesson.id)) || 0;
  const completed = seconds >= lesson.durationSeconds;
  return { resumeSeconds: completed ? 0 : Math.max(0, seconds), completed };
}
export function saveGuestProgress(id: string, seconds: number) {
  uni.setStorageSync('cxj.preview.progress.' + id, Math.floor(seconds));
}
declare const wx: {
  env: { USER_DATA_PATH: string };
  getFileSystemManager(): { copyFileSync(source: string, destination: string): void };
};
export function guestMedia(lesson: Lesson) {
  const filename = lesson.mediaKind === 'video' ? 'breathing.mp4' : 'breathing.mp3';
  // #ifdef MP-WEIXIN
  if (lesson.mediaKind === 'video') {
    const url = devtoolsVideoUrl();
    if (url) return url;
    const target = wx.env.USER_DATA_PATH + '/cxj-guest-breathing.mp4';
    wx.getFileSystemManager().copyFileSync(base + 'breathing.mp4', target);
    return target;
  }
  // #endif
  return base + filename;
}

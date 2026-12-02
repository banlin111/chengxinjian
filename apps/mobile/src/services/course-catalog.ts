import type { Course, Lesson } from '../../../../contracts/models';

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

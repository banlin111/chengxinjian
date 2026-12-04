import type { Lesson } from '../../../../contracts/models';
export function lessonRoute(lesson: Lesson) {
  const path = lesson.mediaKind === 'video' ? 'video-player' : 'player';
  return '/pages/'+path+'/index?lessonId='+encodeURIComponent(lesson.id)+'&title='+encodeURIComponent(lesson.title)+'&courseId='+encodeURIComponent(lesson.courseId);
}

export function mediaTitle(value: unknown, fallback: string) {
  if (typeof value !== 'string' || !value) return fallback;
  try { return decodeURIComponent(value); } catch { return value; }
}

export function practiceAudioRoute(mode: 'guide' | 'mix', id: string, seconds: number, background: boolean) {
  return '/pages/player/index?practice='+mode+'&id='+encodeURIComponent(id)+'&seconds='+seconds+'&background='+(background?'1':'0');
}

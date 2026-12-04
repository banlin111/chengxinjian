import type { Course, Lesson, Playback } from '../../../../contracts/models';

export function uuid(){return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g,c=>{const n=Math.floor(Math.random()*16);return(c==='x'?n:(n&3)|8).toString(16)})}
export type Ticket = Playback;
type LessonHeading = Pick<Lesson, 'id' | 'mediaKind' | 'durationSeconds'> & { cover: string; courseTitle: string; number: number; trial: boolean };
let selected: LessonHeading | undefined;

export function lessonPlayerRoute(id: string, title: string) {
  return `/pages/lesson-player/index?lessonId=${encodeURIComponent(id)}&lessonTitle=${encodeURIComponent(title)}`;
}

// Progress is written asynchronously on exit. Re-entry must read after those writes.
let pendingProgress = Promise.resolve();
export function queueProgress(send: () => Promise<unknown>, failed: () => void) {
  pendingProgress = pendingProgress.then(async () => {
    try { await send(); } catch { await send(); }
  }).catch(failed);
}
export function waitForProgress() { return pendingProgress; }

export function rememberLesson(course: Course, lesson: Lesson, number: number) {
  selected = { id: lesson.id, mediaKind: lesson.mediaKind, durationSeconds: lesson.access.reason === 'trial' ? lesson.access.trialSeconds : lesson.durationSeconds,
    cover: course.coverUrl, courseTitle: course.title, number, trial: lesson.access.reason === 'trial' };
}
export function lessonHeading(id: string) { return selected?.id === id ? selected : undefined; }
export function clockTime(seconds: number) {
  const whole = Math.max(0, Math.floor(seconds));
  return `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')}`;
}

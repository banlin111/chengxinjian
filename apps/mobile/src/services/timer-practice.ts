import type { Checkin, Page, Practice, PracticeEvent, PracticeStart, PracticeStats, User } from '../../../../contracts/models';
import { config } from '../config';
import { operationId } from './course-session';
import { ApiError } from './http';
import { catalogGet as get, practiceWrite as request } from './user-session';

export const timerPresentation = {
  id: 'timer', title: '定时静坐', coverUrl: '/static/reference/mountain.jpg', totalSeconds: 300,
};

type Write = { key: string; path: string; data: PracticeStart | PracticeEvent };
type Journal = { id?: string; pending?: Write };
const sessions = '/practice/sessions';

export async function timerAccount() {
  const user = await get<User>('/me');
  const key = 'cxj:timer:' + config.apiBase + ':' + user.id;
  const journal = (): Journal => uni.getStorageSync(key) || {};
  const save = (state: Journal) => uni.setStorageSync(key, state);
  const detail = (id: string) => get<Practice>(sessions + '/' + id);

  async function send(write: Write) {
    const state = journal();
    save({ ...state, pending: write });
    try {
      const result = await request<Practice>('POST', write.path, write.data, write.key);
      save({ id: result.id });
      return result;
    } catch (error) {
      // A missing response can mean that the server already committed. Keep the entire request for replay.
      if (error instanceof ApiError && [400, 403, 404, 409].includes(error.status)) {
        save({ id: error.status === 404 ? undefined : state.id });
      }
      throw error;
    }
  }
  return {
    async restore() {
      const state = journal();
      const id = state.pending ? (await send(state.pending)).id : state.id;
      return id ? detail(id) : null;
    },
    select(id: string) { save({ id }); },
    start(seconds: number) {
      return send({ key: operationId(), path: sessions, data: { kind: 'timer', plannedSeconds: seconds, tracks: [] } });
    },
    event(timer: Practice, action: PracticeEvent['action'], at: number, seconds: number) {
      return send({ key: operationId(), path: sessions + '/' + timer.id + '/events',
        data: { sequence: timer.version, eventId: operationId(), action, occurredAt: new Date(at).toISOString(), activeDeltaSeconds: seconds } });
    },
    detail,
  };
}

export function timerHistory(page: number) {
  return get<Page<Practice>>('/me/practice/sessions?pageSize=10&page=' + page);
}
export function latestPractice() {
  return get<Page<Practice>>('/me/practice/sessions?page=1&pageSize=1').then(page => page.items[0]);
}

export function submitCheckin(practiceSessionId: string, key: string) {
  return request<Checkin>('POST', '/checkins', { practiceSessionId }, key);
}

export function shanghaiToday() {
  return new Date(Date.now() + 8 * 3600000).toISOString().slice(0, 10);
}

export function weekStart(day: string) {
  const date = new Date(day + 'T00:00:00Z');
  date.setUTCDate(date.getUTCDate() - (date.getUTCDay() + 6) % 7);
  return date.toISOString().slice(0, 10);
}

export function practiceDuration(seconds: number) {
  if (seconds < 60) return seconds + ' 秒';
  const minutes = Math.floor(seconds / 60);
  return minutes + ' 分钟' + (seconds % 60 ? ' ' + seconds % 60 + ' 秒' : '');
}

export function todayStats() {
  const day = shanghaiToday();
  return get<PracticeStats>('/me/practice/stats?from=' + day + '&to=' + day);
}

// Lifecycle callbacks from an outgoing page and its replacement can overlap.
let tail: Promise<unknown> = Promise.resolve();
export function inTimerOrder(task: () => Promise<void>) {
  tail = tail.then(task, task);
  return tail;
}

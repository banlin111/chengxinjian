// Playback positions can include a fractional second heard before a pause.
// Bound new whole seconds by both the active interval and the furthest audible track.
export function mixProgress(credited: number, planned: number, lastEventMs: number, nowMs: number, advances: number[]) {
  const active = Math.max(0, Math.floor(nowMs / 1000) - Math.floor(lastEventMs / 1000));
  const played = Math.max(0, ...advances);
  return Math.min(planned, credited + Math.min(active, played));
}

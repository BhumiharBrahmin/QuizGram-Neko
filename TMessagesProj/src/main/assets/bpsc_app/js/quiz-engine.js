/**
 * क्विज़ व मॉक टेस्ट इंजन (Timer, Navigation, Auto-save)
 */

export function formatSeconds(totalSec) {
  const safe = Math.max(0, Math.floor(totalSec));
  const hrs = Math.floor(safe / 3600);
  const mins = Math.floor((safe % 3600) / 60);
  const secs = safe % 60;
  if (hrs > 0) {
    return `${String(hrs).padStart(2, '0')}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  }
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

export function shuffle(arr) {
  const copy = [...arr];
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy;
}

export function createMockSession({ title, questions, durationMinutes, mode = 'tre4', meta = null }) {
  const now = Date.now();
  return {
    id: `sess-${now}`,
    title,
    questionIds: questions.map((q) => q.id),
    answers: {},      // { [qId]: 'A' | 'B' | 'C' | 'D' | 'E' | 'NA' }
    marked: {},       // { [qId]: true }
    timeSpent: {},    // { [qId]: seconds }
    currentIndex: 0,
    startedAt: now,
    endsAt: now + durationMinutes * 60 * 1000,
    durationMinutes,
    mode,
    meta,             // { isAiMock, rejectedDuplicates, checkedAgainst, optionPattern, model }
  };
}

export function getBlankCount(session) {
  let count = 0;
  for (const qId of session.questionIds) {
    if (!session.answers[qId]) count += 1;
  }
  return count;
}

export function getSkippedECount(session) {
  let count = 0;
  for (const qId of session.questionIds) {
    if (session.answers[qId] === 'NA') count += 1;
  }
  return count;
}

export function getAnsweredADCount(session) {
  let count = 0;
  for (const qId of session.questionIds) {
    const a = session.answers[qId];
    if (a && a !== 'NA') count += 1;
  }
  return count;
}

export function remainingSeconds(session) {
  return Math.max(0, Math.ceil((session.endsAt - Date.now()) / 1000));
}

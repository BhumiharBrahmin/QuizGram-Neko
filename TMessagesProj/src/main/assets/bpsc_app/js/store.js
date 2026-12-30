/**
 * लोकल-फर्स्ट डेटा स्टोर (localStorage) — केशव (BPSC TRE 4.0 • वर्ग 9–10)
 */

import { DEFAULT_GEMINI_MODEL } from './data/meta.js';
import { hashText, normalizeQuestionText } from './services/dedup.js';

const STORAGE_KEY = 'bpsc_tre_prep_keshav_v1';

export function getDefaultExamDate() {
  const d = new Date();
  d.setDate(d.getDate() + 60);
  return d.toISOString().slice(0, 10);
}

export const DEFAULT_STATE = {
  profile: {
    name: 'केशव सिंह',
    level: 'tgt',
    mainSubject: 'sst_hp', // इतिहास + राजनीति विज्ञान (वर्ग 9–10 सामाजिक विज्ञान)
    category: 'UR',
    examMode: 'tre4',      // 'tre4' (Advt 15/2026: -1/3 wrong & blank, NA safe) | 'tre3' (no negative)
    examDate: getDefaultExamDate(),
    dailyGoal: 40,
    theme: 'light',        // 'light' | 'sepia' | 'dark'
    fontScale: 'md',       // 'sm' | 'md' | 'lg'
  },
  aiSettings: {
    model: DEFAULT_GEMINI_MODEL,
    useSearch: true,
    savedModels: [],
  },
  aiChat: [],               // [{ id, role: 'user'|'model', text, sources, model, at }]
  aiPdfs: [],               // SEPARATE from bundled 23 notes PDFs!
  aiQuestionHistory: [],    // Compact anti-repetition registry [{ h, stem, subtopic, at }]
  aiActivePool: [],         // Questions belonging to active/last AI mock test for safe resume & review
  focusLog: {},             // { 'YYYY-MM-DD': { minutes, sessions } }
  bookmarks: [],
  mistakes: {},             // { [qId]: { count, reason, picked, subject, lastAt, reviewLevel, nextReviewAt } }
  chapterProgress: {},      // { [chapter]: { [qId]: picked } }
  attemptedBySubject: {},   // { [subject]: { correct, wrong, total } }
  dailyLog: {},             // { 'YYYY-MM-DD': count }
  mockHistory: [],
  syllabusDone: {},
  knownFlashcards: [],
  customQuestions: [],
  lastChapter: '1. सामान्य अध्ययन (भाग-II • TRE 3.0)',
  activeSession: null,
};

function todayKey() {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}

function deepMergeDefault(saved) {
  if (!saved || typeof saved !== 'object') return structuredClone(DEFAULT_STATE);
  return {
    ...structuredClone(DEFAULT_STATE),
    ...saved,
    profile: { ...DEFAULT_STATE.profile, ...(saved.profile || {}) },
    aiSettings: { ...DEFAULT_STATE.aiSettings, ...(saved.aiSettings || {}) },
    aiChat: Array.isArray(saved.aiChat) ? saved.aiChat : [],
    aiPdfs: Array.isArray(saved.aiPdfs) ? saved.aiPdfs : [],
    aiQuestionHistory: Array.isArray(saved.aiQuestionHistory) ? saved.aiQuestionHistory : [],
    aiActivePool: Array.isArray(saved.aiActivePool) ? saved.aiActivePool : [],
    focusLog: saved.focusLog && typeof saved.focusLog === 'object' ? saved.focusLog : {},
    mistakes: saved.mistakes && typeof saved.mistakes === 'object' ? saved.mistakes : {},
    chapterProgress: saved.chapterProgress && typeof saved.chapterProgress === 'object' ? saved.chapterProgress : {},
    attemptedBySubject: saved.attemptedBySubject && typeof saved.attemptedBySubject === 'object' ? saved.attemptedBySubject : {},
    dailyLog: saved.dailyLog && typeof saved.dailyLog === 'object' ? saved.dailyLog : {},
    syllabusDone: saved.syllabusDone && typeof saved.syllabusDone === 'object' ? saved.syllabusDone : {},
    bookmarks: Array.isArray(saved.bookmarks) ? saved.bookmarks : [],
    mockHistory: Array.isArray(saved.mockHistory) ? saved.mockHistory : [],
    knownFlashcards: Array.isArray(saved.knownFlashcards) ? saved.knownFlashcards : [],
    customQuestions: Array.isArray(saved.customQuestions) ? saved.customQuestions : [],
  };
}

class PrepStore {
  constructor() {
    this.state = this.load();
    this.listeners = new Set();
  }

  load() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return structuredClone(DEFAULT_STATE);
      return deepMergeDefault(JSON.parse(raw));
    } catch {
      return structuredClone(DEFAULT_STATE);
    }
  }

  save() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(this.state));
    } catch {
      // Storage full fallback
    }
    this.listeners.forEach((fn) => fn(this.state));
  }

  subscribe(fn) {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  updateProfile(partial) {
    this.state.profile = { ...this.state.profile, ...partial };
    this.save();
  }

  setLastChapter(ch) {
    this.state.lastChapter = ch;
    this.save();
  }

  toggleBookmark(qId) {
    const idx = this.state.bookmarks.indexOf(qId);
    let added = false;
    if (idx >= 0) this.state.bookmarks.splice(idx, 1);
    else {
      this.state.bookmarks.push(qId);
      added = true;
    }
    this.save();
    return added;
  }

  isBookmarked(qId) {
    return this.state.bookmarks.includes(qId);
  }

  recordAttempt(q, isCorrect, picked = null, isBlank = false) {
    const key = todayKey();
    this.state.dailyLog[key] = (this.state.dailyLog[key] || 0) + 1;

    const ch = q.chapter || 'अन्य';
    if (!this.state.chapterProgress[ch]) this.state.chapterProgress[ch] = {};
    if (picked !== null && picked !== undefined) {
      this.state.chapterProgress[ch][q.id] = picked;
    }

    const sub = q.subject || 'gs';
    if (!this.state.attemptedBySubject[sub]) {
      this.state.attemptedBySubject[sub] = { correct: 0, wrong: 0, total: 0 };
    }
    this.state.attemptedBySubject[sub].total += 1;
    if (isCorrect) {
      this.state.attemptedBySubject[sub].correct += 1;
      const prevM = this.state.mistakes[q.id];
      if (prevM) {
        const nextLvl = (prevM.reviewLevel || 0) + 1;
        if (nextLvl >= 3) {
          delete this.state.mistakes[q.id];
        } else {
          const days = nextLvl === 1 ? 1 : 3;
          this.state.mistakes[q.id] = {
            ...prevM,
            reviewLevel: nextLvl,
            nextReviewAt: Date.now() + days * 86400000,
          };
        }
      }
    } else {
      this.state.attemptedBySubject[sub].wrong += 1;
      const prev = this.state.mistakes[q.id];
      this.state.mistakes[q.id] = {
        count: (prev?.count || 0) + 1,
        reason: isBlank ? 'blank' : 'wrong',
        picked: picked || '',
        subject: sub,
        lastAt: Date.now(),
        reviewLevel: 0,
        nextReviewAt: Date.now(),
      };
    }
    this.save();
  }

  recordChapterChoice(q, picked) {
    const ch = q.chapter || 'अन्य';
    if (!this.state.chapterProgress[ch]) this.state.chapterProgress[ch] = {};
    if (picked === null || picked === undefined) {
      delete this.state.chapterProgress[ch][q.id];
    } else {
      this.state.chapterProgress[ch][q.id] = picked;
    }
    this.save();
  }

  clearChapterProgress(ch) {
    if (this.state.chapterProgress[ch]) {
      delete this.state.chapterProgress[ch];
      this.save();
    }
  }

  addMistakeOnly(q, reason = 'wrong', picked = '') {
    const prev = this.state.mistakes[q.id];
    this.state.mistakes[q.id] = {
      count: (prev?.count || 0) + 1,
      reason,
      picked,
      subject: q.subject || 'gs',
      lastAt: Date.now(),
      reviewLevel: 0,
      nextReviewAt: Date.now(),
    };
    this.save();
  }

  removeMistake(qId) {
    if (this.state.mistakes[qId]) {
      delete this.state.mistakes[qId];
      this.save();
    }
  }

  clearAllMistakes() {
    this.state.mistakes = {};
    this.save();
  }

  recordMockResult(entry) {
    this.state.mockHistory.unshift({
      ...entry,
      id: `mock-${Date.now()}`,
      date: new Date().toISOString(),
    });
    if (this.state.mockHistory.length > 50) this.state.mockHistory.length = 50;
    const key = todayKey();
    this.state.dailyLog[key] = (this.state.dailyLog[key] || 0) + (entry.attempted || 0);
    this.state.activeSession = null;
    this.save();
  }

  saveActiveSession(session) {
    this.state.activeSession = session;
    this.save();
  }

  clearActiveSession() {
    this.state.activeSession = null;
    this.save();
  }

  toggleSyllabusTopic(topicId) {
    if (this.state.syllabusDone[topicId]) delete this.state.syllabusDone[topicId];
    else this.state.syllabusDone[topicId] = true;
    this.save();
  }

  toggleFlashcardKnown(cardId) {
    const idx = this.state.knownFlashcards.indexOf(cardId);
    if (idx >= 0) this.state.knownFlashcards.splice(idx, 1);
    else this.state.knownFlashcards.push(cardId);
    this.save();
  }

  addCustomQuestions(questions) {
    const existingIds = new Set(this.state.customQuestions.map((q) => q.id));
    let added = 0;
    for (const q of questions) {
      if (!existingIds.has(q.id)) {
        this.state.customQuestions.push(q);
        existingIds.add(q.id);
        added += 1;
      }
    }
    this.save();
    return added;
  }

  clearCustomQuestions() {
    this.state.customQuestions = [];
    this.save();
  }

  getTodayCount() {
    return this.state.dailyLog[todayKey()] || 0;
  }

  getStreakDays() {
    let streak = 0;
    const d = new Date();
    while (true) {
      const k = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
      if ((this.state.dailyLog[k] || 0) > 0) {
        streak += 1;
        d.setDate(d.getDate() - 1);
      } else {
        break;
      }
    }
    return streak;
  }

  updateAiSettings(partial) {
    this.state.aiSettings = { ...this.state.aiSettings, ...partial };
    this.save();
  }

  addAiChatMessage(msg) {
    this.state.aiChat.push({
      id: `msg_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      role: msg.role === 'model' ? 'model' : 'user',
      text: String(msg.text || ''),
      sources: Array.isArray(msg.sources) ? msg.sources : [],
      model: msg.model || '',
      at: Date.now(),
    });
    if (this.state.aiChat.length > 60) {
      this.state.aiChat = this.state.aiChat.slice(-60);
    }
    this.save();
  }

  clearAiChat() {
    this.state.aiChat = [];
    this.save();
  }

  addAiPdf(rec) {
    this.state.aiPdfs.unshift(rec);
    if (this.state.aiPdfs.length > 100) this.state.aiPdfs.length = 100;
    this.save();
  }

  removeAiPdf(id) {
    this.state.aiPdfs = this.state.aiPdfs.filter((p) => p.id !== id);
    this.save();
  }

  recordFocusSession(minutes) {
    const k = todayKey();
    const prev = this.state.focusLog[k] || { minutes: 0, sessions: 0 };
    this.state.focusLog[k] = {
      minutes: prev.minutes + Math.max(1, Number(minutes) || 25),
      sessions: prev.sessions + 1,
    };
    this.save();
  }

  getTodayFocusStats() {
    return this.state.focusLog[todayKey()] || { minutes: 0, sessions: 0 };
  }

  getLast7DaysActivity() {
    const out = [];
    const days = ['रवि', 'सोम', 'मंगल', 'बुध', 'गुरु', 'शुक्र', 'शनि'];
    for (let i = 6; i >= 0; i--) {
      const d = new Date();
      d.setDate(d.getDate() - i);
      const k = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
      out.push({
        key: k,
        label: i === 0 ? 'आज' : days[d.getDay()],
        count: Number(this.state.dailyLog[k] || 0),
        focusMin: Number(this.state.focusLog[k]?.minutes || 0),
      });
    }
    return out;
  }

  recordAiGeneratedQuestions(questions) {
    const existingHashes = new Set((this.state.aiQuestionHistory || []).map((x) => x.h));
    const additions = [];
    const now = Date.now();
    for (const q of questions || []) {
      if (!q || !q.question) continue;
      const h = hashText(q.question);
      if (existingHashes.has(h)) continue;
      existingHashes.add(h);
      additions.push({
        h,
        stem: normalizeQuestionText(q.question).slice(0, 72),
        subtopic: String(q.subtopic || q.topic || '').slice(0, 36),
        at: now,
      });
    }
    this.state.aiQuestionHistory = [...additions, ...(this.state.aiQuestionHistory || [])].slice(0, 5000);
    this.save();
  }

  saveAiActivePool(questions) {
    // Keep up to 300 most recent AI mock questions (~250 KB) for safe offline resume & review
    const merged = [...(questions || [])];
    const seen = new Set(merged.map((q) => q.id));
    for (const q of this.state.aiActivePool || []) {
      if (q && q.id && !seen.has(q.id) && merged.length < 300) {
        merged.push(q);
        seen.add(q.id);
      }
    }
    this.state.aiActivePool = merged.slice(0, 300);
    this.save();
  }

  clearAiQuestionHistory() {
    this.state.aiQuestionHistory = [];
    this.save();
  }

  getDueReviewIds() {
    const now = Date.now();
    return Object.entries(this.state.mistakes || {})
      .filter(([, meta]) => !meta?.nextReviewAt || meta.nextReviewAt <= now)
      .map(([id]) => id);
  }

  getWeakestSubject() {
    const rows = Object.entries(this.state.attemptedBySubject || {})
      .filter(([k, v]) => ['history', 'polity', 'gs'].includes(k) && v.total >= 5)
      .map(([k, v]) => ({ subject: k, total: v.total, correct: v.correct, acc: Math.round((v.correct / v.total) * 100) }))
      .sort((a, b) => a.acc - b.acc);
    return rows[0] || null;
  }

  exportBackupJSON() {
    return JSON.stringify(this.state, null, 2);
  }

  importBackupJSON(jsonString) {
    const parsed = JSON.parse(jsonString);
    if (!parsed || typeof parsed !== 'object' || !parsed.profile) {
      throw new Error('अमान्य बैकअप फ़ाइल।');
    }
    this.state = deepMergeDefault(parsed);
    this.save();
  }

  resetAll() {
    const theme = this.state.profile.theme;
    const fontScale = this.state.profile.fontScale || 'md';
    const savedAiPdfs = this.state.aiPdfs;
    const savedHistory = this.state.aiQuestionHistory;
    this.state = structuredClone(DEFAULT_STATE);
    this.state.profile.theme = theme;
    this.state.profile.fontScale = fontScale;
    this.state.aiPdfs = Array.isArray(savedAiPdfs) ? savedAiPdfs : [];
    this.state.aiQuestionHistory = Array.isArray(savedHistory) ? savedHistory : [];
    this.save();
  }
}

export const store = new PrepStore();

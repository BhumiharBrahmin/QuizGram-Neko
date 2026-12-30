/**
 * संयुक्त प्रश्न डेटा रिपॉज़िटरी (ऑफलाइन)
 * - 1,904 प्रश्न: BPSC TRE 4.0 & 5.0 पुस्तक बैंक (YCT • वर्ग 9–10 • 47 अध्याय)
 * - 30 प्रश्न: भाग I भाषा (English 8 + हिंदी व्याकरण 22 — क्वालिफाइंग)
 * - + अतिरिक्त विषय अभ्यास (गणित, विज्ञान, हिंदी साहित्य) व यूज़र के इम्पोर्टेड प्रश्न
 */

import { QUESTIONS_LANG } from './questions-lang.js';
import { QUESTIONS_SUBJECT } from './questions-subj.js';
import { store } from '../store.js';

export const SUBJECT_META = {
  history: { label: 'इतिहास', full: 'इतिहास (History)', badge: 'badge--amber' },
  polity: { label: 'राजनीति विज्ञान', full: 'राजनीति विज्ञान (Polity)', badge: 'badge--success' },
  gs: { label: 'सामान्य अध्ययन', full: 'सामान्य अध्ययन (GS)', badge: 'badge--info' },
  lang_hi: { label: 'हिंदी भाषा', full: 'हिंदी भाषा (भाग I)', badge: 'badge--accent' },
  lang_en: { label: 'English', full: 'English Language (भाग I)', badge: 'badge--accent' },
  sst: { label: 'सामाजिक विज्ञान', full: 'अतिरिक्त SST', badge: 'badge--amber' },
  maths: { label: 'गणित', full: 'गणित (अतिरिक्त)', badge: 'badge--info' },
  science: { label: 'विज्ञान', full: 'विज्ञान (अतिरिक्त)', badge: 'badge--success' },
  hindi: { label: 'हिंदी साहित्य', full: 'हिंदी साहित्य (अतिरिक्त)', badge: 'badge--accent' },
  custom: { label: 'कस्टम', full: 'इम्पोर्टेड प्रश्न', badge: 'badge--accent' },
};

export const GROUP_LABELS = {
  all: 'सभी अध्याय',
  tre_pyq: 'TRE 1–3 पेपर',
  scert: 'SCERT 9–10',
  stet: 'STET 2023',
  practice_set: 'प्रैक्टिस सेट',
  language: 'भाषा (भाग I)',
  bonus: 'अतिरिक्त विषय',
  custom: 'कस्टम',
};

let bookQuestionsCache = [];
let allQuestionsCache = [];
let byIdCache = new Map();

function normalizeLangQuestions() {
  return QUESTIONS_LANG.map((q, idx) => ({
    ...q,
    part: 1,
    group: 'language',
    chapter: 'भाग I: भाषा अभ्यास (English 8 + हिंदी 22)',
    sectionOrder: 0,
    order: idx + 1,
    examYear: 'TRE 4.0 क्वालिफाइंग पैटर्न (न्यूनतम 30% = 9 अंक)',
    ncertRef: 'व्यावहारिक व्याकरण एवं बोध',
    keyFacts: [],
  }));
}

function normalizeBonusSubjectQuestions() {
  // Include maths, science, and hindi bonus sets (skip sst duplicate since YCT has 1,384 History+Polity)
  return QUESTIONS_SUBJECT.filter((q) => q.subject !== 'sst').map((q, idx) => {
    const chMap = {
      maths: 'अतिरिक्त विषय: गणित (कक्षा 9–10 • 18 प्रश्न)',
      science: 'अतिरिक्त विषय: विज्ञान (कक्षा 9–10 • 18 प्रश्न)',
      hindi: 'अतिरिक्त विषय: हिंदी साहित्य (कक्षा 9–10 • 16 प्रश्न)',
    };
    const secMap = { maths: 101, science: 102, hindi: 103 };
    return {
      ...q,
      part: 3,
      group: 'bonus',
      chapter: chMap[q.subject] || 'अतिरिक्त विषय अभ्यास',
      sectionOrder: secMap[q.subject] || 105,
      order: idx + 1,
      examYear: 'अतिरिक्त NCERT आधारित अभ्यास सेट',
      ncertRef: 'NCERT कक्षा 9–10',
      keyFacts: [],
    };
  });
}

export async function loadAllQuestions() {
  if (bookQuestionsCache.length === 0) {
    const res = await fetch('./js/data/book-bank.json');
    if (!res.ok) {
      throw new Error('प्रश्न बैंक लोड नहीं हो सका।');
    }
    bookQuestionsCache = await res.json();
  }
  rebuildIndex();
  return allQuestionsCache;
}

export function rebuildIndex() {
  const lang = normalizeLangQuestions();
  const bonus = normalizeBonusSubjectQuestions();
  const custom = store.state.customQuestions || [];
  const aiPool = store.state.aiActivePool || [];

  allQuestionsCache = [...lang, ...bookQuestionsCache, ...bonus, ...custom];
  byIdCache = new Map();
  for (const q of allQuestionsCache) {
    byIdCache.set(q.id, q);
  }
  // Register active AI mock questions in ID lookup so resume/review/mistakes always resolve them
  for (const q of aiPool) {
    if (q && q.id && !byIdCache.has(q.id)) {
      byIdCache.set(q.id, q);
    }
  }
}

export function getAllQuestions() {
  return allQuestionsCache;
}

export function getBookQuestions() {
  return bookQuestionsCache;
}

export function getLanguageQuestions() {
  return allQuestionsCache.filter((q) => q.group === 'language');
}

export function getQuestionById(id) {
  return byIdCache.get(id) || null;
}

export function getQuestionsByIds(ids) {
  const out = [];
  for (const id of ids || []) {
    const q = byIdCache.get(id);
    if (q) out.push(q);
  }
  return out;
}

export function getChapters() {
  const map = new Map();
  for (const q of allQuestionsCache) {
    const ch = q.chapter || 'अन्य';
    if (!map.has(ch)) {
      map.set(ch, {
        chapter: ch,
        sectionOrder: q.sectionOrder ?? 999,
        group: q.group || 'other',
        subject: q.subject || 'gs',
        part: q.part || 2,
        questions: [],
      });
    }
    map.get(ch).questions.push(q);
  }
  return [...map.values()].sort((a, b) => a.sectionOrder - b.sectionOrder);
}

export function searchQuestions(query, limit = 40) {
  const qLower = query.trim().toLowerCase();
  if (!qLower) return [];
  const results = [];
  for (const item of allQuestionsCache) {
    const hay = `${item.question} ${item.chapter} ${item.explanation} ${Object.values(item.options || {}).join(' ')}`.toLowerCase();
    if (hay.includes(qLower)) {
      results.push(item);
      if (results.length >= limit) break;
    }
  }
  return results;
}

export function getSubjectLabel(subj) {
  return SUBJECT_META[subj]?.full || SUBJECT_META[subj]?.label || subj;
}

export function getSubjectShort(subj) {
  return SUBJECT_META[subj]?.label || subj;
}

export function getSubjectBadge(subj) {
  return SUBJECT_META[subj]?.badge || 'badge--info';
}

export function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

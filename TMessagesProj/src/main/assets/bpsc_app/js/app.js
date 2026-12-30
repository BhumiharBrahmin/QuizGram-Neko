/**
 * मुख्य ऐप कंट्रोलर (v3.0.0 — Tablet Sidebar + Bottom Nav Sync, Sepia/Dark/Light Themes,
 * Font Scale, Offline Ambient Focus Soundscapes, AI Non-Repeating Mocks, Voice & Locked Creator Credit)
 */

import { store } from './store.js';
import { APP_META } from './data/meta.js';
import { CATEGORY_CUTOFFS } from './scoring.js';
import { createMockSession, shuffle, formatSeconds } from './quiz-engine.js';
import {
  loadAllQuestions,
  getAllQuestions,
  getChapters,
  getQuestionsByIds,
  escapeHtml,
} from './data/repository.js';
import {
  getSoundMode,
  getSoundVolume,
  setFocusSound,
  setSoundVolume,
  playSoftBell,
} from './services/focus-audio.js';
import { stopSpeaking, stopVoiceInput } from './services/voice.js';
import { renderHome } from './ui/home.js';
import { renderChapters } from './ui/chapters.js';
import { renderAi, queueAiQuestion, queuePdfTopic } from './ui/ai.js';
import { renderMock } from './ui/mock.js';
import { renderRevision, setRevisionTab } from './ui/revision.js';
import { renderProgress } from './ui/progress.js';
import { renderQuiz, stopQuizTimer } from './ui/quiz.js';
import { renderResult } from './ui/result.js';

const appMain = document.getElementById('appMain');
const bottomNav = document.getElementById('bottomNav');
const sideNav = document.getElementById('sideNav');
const headerTitle = document.getElementById('headerTitle');
const headerSubtitle = document.getElementById('headerSubtitle');
const progressTopBtn = document.getElementById('progressTopBtn');
const themeToggleBtn = document.getElementById('themeToggleBtn');
const themeIcon = document.getElementById('themeIcon');
const fontCycleBtn = document.getElementById('fontCycleBtn');
const topFocusBtn = document.getElementById('topFocusBtn');
const sideFocusBtn = document.getElementById('sideFocusBtn');
const settingsBtn = document.getElementById('settingsBtn');
const modalRoot = document.getElementById('modalRoot');
const toastRoot = document.getElementById('toastRoot');

let currentRoute = 'home';
let lastMainRoute = 'home';
let modalOpen = false;
let toastTimer = null;
let focusTimerInterval = null;

const MOON_SVG = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/></svg>`;
const SUN_SVG = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="5"/><line x1="12" y1="1" x2="12" y2="3"/><line x1="12" y1="21" x2="12" y2="23"/><line x1="4.22" y1="4.22" x2="5.64" y2="5.64"/><line x1="18.36" y1="18.36" x2="19.78" y2="19.78"/><line x1="1" y1="12" x2="3" y2="12"/><line x1="21" y1="12" x2="23" y2="12"/><line x1="4.22" y1="19.78" x2="5.64" y2="18.36"/><line x1="18.36" y1="5.64" x2="19.78" y2="4.22"/></svg>`;
const BOOK_SVG = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z"/><path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z"/></svg>`;

function applyTheme(theme) {
  const mode = ['light', 'sepia', 'dark'].includes(theme) ? theme : 'light';
  document.documentElement.setAttribute('data-theme', mode);
  if (mode === 'dark') themeIcon.innerHTML = SUN_SVG;
  else if (mode === 'sepia') themeIcon.innerHTML = MOON_SVG;
  else themeIcon.innerHTML = BOOK_SVG;

  if (window.AndroidBridge && typeof window.AndroidBridge.setThemeMode === 'function') {
    window.AndroidBridge.setThemeMode(mode);
  } else if (window.AndroidBridge && typeof window.AndroidBridge.setTheme === 'function') {
    window.AndroidBridge.setTheme(mode === 'dark');
  }
}

function applyFontScale(scale) {
  const clean = ['sm', 'md', 'lg'].includes(scale) ? scale : 'md';
  document.documentElement.setAttribute('data-font', clean);
  document.querySelectorAll('[data-font-btn]').forEach((b) => {
    b.classList.toggle('active', b.dataset.fontBtn === clean);
  });
}

function updateHeader() {
  const { name } = store.state.profile;
  headerTitle.textContent = APP_META.appName;
  headerSubtitle.textContent = `${name} • TGT 9–10`;
}

function toast(msg) {
  toastRoot.innerHTML = `<div class="toast">${escapeHtml(msg)}</div>`;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    toastRoot.innerHTML = '';
  }, 2800);
}

function closeModal() {
  if (focusTimerInterval) {
    clearInterval(focusTimerInterval);
    focusTimerInterval = null;
  }
  modalRoot.innerHTML = '';
  modalOpen = false;
}

function openModal(html, onBind) {
  modalOpen = true;
  modalRoot.innerHTML = `
    <div class="modal-backdrop" id="modalBackdrop">
      <div class="modal-sheet" role="dialog" aria-modal="true">
        ${html}
      </div>
    </div>
  `;
  const backdrop = modalRoot.querySelector('#modalBackdrop');
  backdrop.addEventListener('click', (e) => {
    if (e.target === backdrop) closeModal();
  });
  modalRoot.querySelectorAll('[data-close-modal]').forEach((b) => {
    b.addEventListener('click', closeModal);
  });
  if (typeof onBind === 'function') onBind(modalRoot);
}

function setNavActive(route) {
  const isMain = ['home', 'chapters', 'ai', 'mock', 'revision'].includes(route);
  bottomNav.classList.toggle('hidden', !isMain && route !== 'progress');
  appMain.classList.toggle('app-main--quiz', route === 'quiz');
  if (isMain) {
    lastMainRoute = route;
  }
  bottomNav.querySelectorAll('.nav-item').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.route === route);
  });
  sideNav?.querySelectorAll('.side-nav__item').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.route === route);
  });
}

function navigate(route) {
  stopQuizTimer();
  stopVoiceInput();
  stopSpeaking();
  currentRoute = route;
  setNavActive(route);
  window.scrollTo({ top: 0 });

  if (route === 'home') renderHome(appMain, actions);
  else if (route === 'chapters') renderChapters(appMain, actions);
  else if (route === 'ai') renderAi(appMain, actions);
  else if (route === 'mock') renderMock(appMain, actions);
  else if (route === 'revision') renderRevision(appMain, actions);
  else if (route === 'progress') renderProgress(appMain, actions);
}

function openQuiz(ctx) {
  currentRoute = 'quiz';
  setNavActive('quiz');
  window.scrollTo({ top: 0 });
  renderQuiz(appMain, ctx, actions);
}

function showResult(ctx) {
  currentRoute = 'result';
  setNavActive('result');
  window.scrollTo({ top: 0 });
  renderResult(appMain, ctx, actions);
}

function startCustomQuiz(title, questions, mode = 'practice', startIndex = 0) {
  openQuiz({ title, questions, mode, session: null, startIndex });
}

function startGeneratedMock({ title, questions, durationMinutes, stats }) {
  const session = createMockSession({
    title,
    questions,
    durationMinutes,
    mode: store.state.profile.examMode,
    meta: stats || { isAiMock: true },
  });
  store.saveActiveSession(session);
  openQuiz({ title, questions, mode: 'exam', session });
}

function openChapter(chapterName, mode = 'practice') {
  const chObj = getChapters().find((c) => c.chapter === chapterName);
  if (!chObj) {
    toast('अध्याय नहीं मिला।');
    return;
  }
  store.setLastChapter(chapterName);
  if (mode === 'exam') {
    const mins = Math.max(10, chObj.questions.length);
    const session = createMockSession({
      title: chapterName,
      questions: chObj.questions,
      durationMinutes: mins,
      mode: store.state.profile.examMode,
    });
    store.saveActiveSession(session);
    openQuiz({ title: chapterName, questions: chObj.questions, mode: 'exam', session });
  } else {
    openQuiz({ title: chapterName, questions: chObj.questions, mode: 'practice', session: null });
  }
}

function startPresetMock(preset) {
  const all = getAllQuestions();
  const lang = shuffle(all.filter((q) => q.group === 'language'));
  const gs = shuffle(all.filter((q) => q.subject === 'gs'));
  const hist = shuffle(all.filter((q) => q.subject === 'history'));
  const pol = shuffle(all.filter((q) => q.subject === 'polity'));
  const pyq = shuffle(all.filter((q) => q.group === 'tre_pyq'));

  let title = '';
  let picked = [];
  let mins = 120;

  if (preset === 'full150') {
    title = 'पूर्ण BPSC TRE 4.0 मॉक (150 प्रश्न)';
    picked = [...lang.slice(0, 30), ...gs.slice(0, 40), ...hist.slice(0, 40), ...pol.slice(0, 40)];
    mins = 150;
  } else if (preset === 'merit120') {
    title = 'TGT मुख्य विषय मॉक (120 प्रश्न)';
    picked = [...gs.slice(0, 40), ...hist.slice(0, 40), ...pol.slice(0, 40)];
    mins = 120;
  } else {
    title = 'TRE 1–3 हल पेपर मॉक (80 प्रश्न)';
    picked = pyq.slice(0, 80);
    mins = 80;
  }

  const session = createMockSession({
    title,
    questions: picked,
    durationMinutes: mins,
    mode: store.state.profile.examMode,
  });
  store.saveActiveSession(session);
  openQuiz({ title, questions: picked, mode: 'exam', session });
}

function startCustomMock(source, count, minutes) {
  const all = getAllQuestions();
  let pool = [];
  let label = 'कस्टम मॉक टेस्ट';

  if (source === 'all_sst') {
    pool = all.filter((q) => ['history', 'polity', 'gs'].includes(q.subject));
    label = `मिश्रित TGT मॉक (${count} Q)`;
  } else if (source === 'history') {
    pool = all.filter((q) => q.subject === 'history');
    label = `इतिहास मॉक (${count} Q)`;
  } else if (source === 'polity') {
    pool = all.filter((q) => q.subject === 'polity');
    label = `राजनीति विज्ञान मॉक (${count} Q)`;
  } else if (source === 'gs') {
    pool = all.filter((q) => q.subject === 'gs');
    label = `सामान्य अध्ययन मॉक (${count} Q)`;
  } else if (source === 'scert') {
    pool = all.filter((q) => q.group === 'scert');
    label = `SCERT 9–10 मॉक (${count} Q)`;
  } else if (source === 'tre_pyq') {
    pool = all.filter((q) => q.group === 'tre_pyq');
    label = `TRE 1–3 PYQ मॉक (${count} Q)`;
  } else if (source === 'language') {
    pool = all.filter((q) => q.group === 'language');
    label = `भाग I भाषा मॉक`;
  }

  const selected = shuffle(pool).slice(0, Math.min(count, pool.length));
  const session = createMockSession({
    title: label,
    questions: selected,
    durationMinutes: minutes,
    mode: store.state.profile.examMode,
  });
  store.saveActiveSession(session);
  openQuiz({ title: label, questions: selected, mode: 'exam', session });
}

function startQuickSubjectDrill(subj, count = 30) {
  const all = getAllQuestions();
  let pool = [];
  let label = 'त्वरित अभ्यास';
  if (subj === 'language') {
    pool = all.filter((q) => q.group === 'language');
    label = 'भाग I: भाषा अभ्यास';
  } else {
    pool = all.filter((q) => q.subject === subj);
    const map = { history: 'इतिहास अभ्यास', polity: 'राजनीति विज्ञान अभ्यास', gs: 'सामान्य अध्ययन अभ्यास' };
    label = map[subj] || label;
  }
  const picked = shuffle(pool).slice(0, Math.min(count, pool.length));
  startCustomQuiz(label, picked, 'practice');
}

function resumeActiveSession() {
  const session = store.state.activeSession;
  if (!session) return;
  const qs = getQuestionsByIds(session.questionIds);
  if (qs.length === 0) {
    store.clearActiveSession();
    toast('पुराना टेस्ट उपलब्ध नहीं था।');
    return;
  }
  openQuiz({ title: session.title, questions: qs, mode: 'exam', session });
}

function askAiForQuestion(q) {
  const optsText = Object.entries(q.options || {})
    .map(([k, v]) => `(${k}) ${v}`)
    .join('\n');
  const prompt = `इस BPSC TRE 4.0 प्रश्न को विस्तार से, सरल हिंदी में और याद रखने की ट्रिक के साथ समझाएँ:\n\nप्रश्न: ${q.question}\n${optsText}\nसही उत्तर: ${q.answer}\n\nकृपया NCERT/SCERT संदर्भ और बिहार विशेष तथ्य (यदि हों) भी बताएं।`;
  queueAiQuestion(prompt, true);
  navigate('ai');
}

function askAiPrompt(promptText) {
  queueAiQuestion(promptText, true);
  navigate('ai');
}

function openAiPdfWithTopic(topicText) {
  queuePdfTopic(topicText, 'detailed');
  navigate('ai');
}

function openFocusTimer() {
  let presetMin = 25;
  let remaining = presetMin * 60;
  let running = false;
  const curSound = getSoundMode();
  const curVol = Math.round(getSoundVolume() * 100);

  const paint = (modalEl) => {
    const disp = modalEl.querySelector('#focusClock');
    const toggle = modalEl.querySelector('#focusStartBtn');
    if (disp) disp.textContent = formatSeconds(remaining);
    if (toggle) toggle.textContent = running ? 'रोकें ⏸' : 'शुरू करें ▶';
  };

  openModal(`
    <div class="stack">
      <div class="row-between">
        <h2 class="section-title">⏱ फोकस टाइमर व ऑफलाइन साउंड</h2>
        <button type="button" class="icon-btn" data-close-modal aria-label="बंद करें">✕</button>
      </div>
      <div class="chips" style="justify-content:center;">
        <button type="button" class="chip active" data-fm="25">25 मि. (पोमोडोरो)</button>
        <button type="button" class="chip" data-fm="50">50 मि. (डीप वर्क)</button>
        <button type="button" class="chip" data-fm="90">90 मि. (स्टैमिना)</button>
        <button type="button" class="chip" data-fm="10">10 मि. ब्रेक</button>
      </div>
      <div class="focus-display" id="focusClock">25:00</div>
      <div class="quick-grid">
        <button type="button" class="btn btn--secondary" id="focusResetBtn">रीसेट</button>
        <button type="button" class="btn btn--primary" id="focusStartBtn">शुरू करें ▶</button>
      </div>

      <div class="stack-sm" style="border-top:1px solid var(--border-subtle);padding-top:12px;">
        <strong style="font-size:0.86rem;">🎧 एकाग्रता बैकग्राउंड साउंड (ऑफलाइन):</strong>
        <div class="sound-grid">
          <button type="button" class="sound-btn ${curSound === 'off' ? 'active' : ''}" data-snd="off">🔇 बंद</button>
          <button type="button" class="sound-btn ${curSound === 'rain' ? 'active' : ''}" data-snd="rain">🌧 बारिश</button>
          <button type="button" class="sound-btn ${curSound === 'brown' ? 'active' : ''}" data-snd="brown">🌊 ब्राउन नॉइज़</button>
          <button type="button" class="sound-btn ${curSound === 'pad' ? 'active' : ''}" data-snd="pad">🧘 शांत पैड</button>
        </div>
        <label class="row muted" style="font-size:0.78rem;">
          <span>आवाज़:</span>
          <input type="range" id="soundVolRange" min="5" max="100" value="${curVol}" style="flex:1;accent-color:var(--accent);" />
        </label>
      </div>

      <p class="muted" style="font-size:0.76rem;text-align:center;">
        सत्र पूरा होने पर मधुर घंटी बजेगी और आपके फोकस मिनट प्रगति चार्ट में जुड़ जाएँगे।
      </p>
    </div>
  `, (modalEl) => {
    modalEl.querySelectorAll('[data-fm]').forEach((b) => {
      b.addEventListener('click', () => {
        if (focusTimerInterval) {
          clearInterval(focusTimerInterval);
          focusTimerInterval = null;
        }
        running = false;
        presetMin = Number(b.dataset.fm) || 25;
        remaining = presetMin * 60;
        modalEl.querySelectorAll('[data-fm]').forEach((x) => x.classList.toggle('active', x === b));
        paint(modalEl);
      });
    });

    modalEl.querySelectorAll('[data-snd]').forEach((b) => {
      b.addEventListener('click', () => {
        const mode = b.dataset.snd;
        setFocusSound(mode);
        modalEl.querySelectorAll('[data-snd]').forEach((x) => x.classList.toggle('active', x === b));
      });
    });

    modalEl.querySelector('#soundVolRange')?.addEventListener('input', (e) => {
      setSoundVolume(Number(e.target.value) / 100);
    });

    modalEl.querySelector('#focusResetBtn')?.addEventListener('click', () => {
      if (focusTimerInterval) {
        clearInterval(focusTimerInterval);
        focusTimerInterval = null;
      }
      running = false;
      remaining = presetMin * 60;
      paint(modalEl);
    });

    modalEl.querySelector('#focusStartBtn')?.addEventListener('click', () => {
      if (running) {
        clearInterval(focusTimerInterval);
        focusTimerInterval = null;
        running = false;
        paint(modalEl);
        return;
      }
      running = true;
      paint(modalEl);
      focusTimerInterval = setInterval(() => {
        remaining -= 1;
        if (remaining <= 0) {
          clearInterval(focusTimerInterval);
          focusTimerInterval = null;
          running = false;
          remaining = presetMin * 60;
          playSoftBell();
          if (presetMin >= 25) {
            store.recordFocusSession(presetMin);
          }
          toast(`शानदार! ${presetMin} मिनट का फोकस सत्र पूरा हुआ।`);
        }
        paint(modalEl);
      }, 1000);
    });
  });
}

function openSettingsModal() {
  const p = store.state.profile;
  let pickedTheme = p.theme || 'light';
  let pickedFont = p.fontScale || 'md';

  openModal(`
    <div class="stack">
      <div class="row-between">
        <h2 class="section-title">परीक्षा व डिस्प्ले सेटिंग्स</h2>
        <button type="button" class="icon-btn" data-close-modal aria-label="बंद करें">✕</button>
      </div>

      <!-- Locked Non-Editable Creator Info -->
      <div class="creator-lock" style="justify-content:space-between;">
        <span>🔒 ${escapeHtml(APP_META.creatorCredit)}</span>
        <span class="badge">v${escapeHtml(APP_META.version)}</span>
      </div>

      <div class="field">
        <label>पठन थीम (आँखों की सुविधा हेतु)</label>
        <div class="theme-pills">
          <button type="button" class="theme-pill ${pickedTheme === 'light' ? 'active' : ''}" data-th="light">☀ लाइट</button>
          <button type="button" class="theme-pill ${pickedTheme === 'sepia' ? 'active' : ''}" data-th="sepia">📖 सेपिया</button>
          <button type="button" class="theme-pill ${pickedTheme === 'dark' ? 'active' : ''}" data-th="dark">🌙 डार्क</button>
        </div>
      </div>

      <div class="field">
        <label>फ़ॉन्ट आकार (टैबलेट व फ़ोन हेतु)</label>
        <div class="font-scale-group">
          <button type="button" class="font-scale-btn ${pickedFont === 'sm' ? 'active' : ''}" data-fs="sm">छोटा (A−)</button>
          <button type="button" class="font-scale-btn ${pickedFont === 'md' ? 'active' : ''}" data-fs="md">सामान्य (A)</button>
          <button type="button" class="font-scale-btn ${pickedFont === 'lg' ? 'active' : ''}" data-fs="lg">बड़ा (A+)</button>
        </div>
      </div>

      <div class="field">
        <label for="setName">अभिवादन नाम (Greeting Only)</label>
        <input id="setName" class="input" type="text" value="${escapeHtml(p.name)}" maxlength="30" />
      </div>

      <div class="field">
        <label for="setExamMode">नेगेटिव मार्किंग नियम</label>
        <select id="setExamMode" class="select">
          <option value="tre4" ${p.examMode === 'tre4' ? 'selected' : ''}>TRE 4.0 (Advt 15/2026): −1/3 गलत/खाली, NA सुरक्षित</option>
          <option value="tre3" ${p.examMode === 'tre3' ? 'selected' : ''}>TRE 3.0 अभ्यास मोड: बिना नेगेटिव मार्किंग</option>
        </select>
      </div>

      <div class="field">
        <label for="setCategory">कटऑफ श्रेणी (Qualifying Marks)</label>
        <select id="setCategory" class="select">
          ${Object.entries(CATEGORY_CUTOFFS).map(([k, v]) => `
            <option value="${k}" ${p.category === k ? 'selected' : ''}>${escapeHtml(v.label)} (${v.percent}%)</option>
          `).join('')}
        </select>
      </div>

      <div class="quick-grid">
        <div class="field">
          <label for="setGoal">दैनिक प्रश्न लक्ष्य</label>
          <input id="setGoal" class="input" type="number" min="5" max="200" value="${Number(p.dailyGoal) || 40}" />
        </div>
        <div class="field">
          <label for="setDate">लक्षित परीक्षा तिथि</label>
          <input id="setDate" class="input" type="date" value="${escapeHtml(p.examDate || '')}" />
        </div>
      </div>

      <button type="button" class="btn btn--primary btn--full" id="saveSettingsBtn">सेटिंग्स सेव करें</button>
    </div>
  `, (modalEl) => {
    modalEl.querySelectorAll('[data-th]').forEach((b) => {
      b.addEventListener('click', () => {
        pickedTheme = b.dataset.th;
        modalEl.querySelectorAll('[data-th]').forEach((x) => x.classList.toggle('active', x === b));
        applyTheme(pickedTheme);
      });
    });
    modalEl.querySelectorAll('[data-fs]').forEach((b) => {
      b.addEventListener('click', () => {
        pickedFont = b.dataset.fs;
        modalEl.querySelectorAll('[data-fs]').forEach((x) => x.classList.toggle('active', x === b));
        applyFontScale(pickedFont);
      });
    });
    modalEl.querySelector('#saveSettingsBtn')?.addEventListener('click', () => {
      store.updateProfile({
        name: modalEl.querySelector('#setName').value.trim() || APP_META.creator,
        examMode: modalEl.querySelector('#setExamMode').value,
        category: modalEl.querySelector('#setCategory').value,
        dailyGoal: Math.max(5, Math.min(200, Number(modalEl.querySelector('#setGoal').value) || 40)),
        examDate: modalEl.querySelector('#setDate').value,
        theme: pickedTheme,
        fontScale: pickedFont,
      });
      updateHeader();
      closeModal();
      toast('सेटिंग्स सेव हो गईं।');
      navigate(lastMainRoute);
    });
  });
}

const actions = {
  navigate,
  openPdfNotes: () => {
    setRevisionTab('pdfs');
    navigate('revision');
  },
  openChapter,
  startPresetMock,
  startCustomMock,
  startCustomQuiz,
  startGeneratedMock,
  startQuickSubjectDrill,
  resumeActiveSession,
  askAiForQuestion,
  askAiPrompt,
  openAiPdfWithTopic,
  openFocusTimer,
  showResult,
  exitQuiz: () => navigate(lastMainRoute),
  openModal,
  closeModal,
  toast,
};

// Native Android hardware Back button integration
window.__appHandleBack = function () {
  if (modalOpen) {
    closeModal();
    return true;
  }
  if (currentRoute === 'quiz' || currentRoute === 'result' || currentRoute === 'progress') {
    stopQuizTimer();
    navigate(lastMainRoute);
    return true;
  }
  if (currentRoute !== 'home') {
    navigate('home');
    return true;
  }
  return false;
};

// Nav bindings (Phone bottom nav + Tablet/Desktop sidebar)
bottomNav.querySelectorAll('.nav-item').forEach((btn) => {
  btn.addEventListener('click', () => navigate(btn.dataset.route));
});
sideNav?.querySelectorAll('.side-nav__item').forEach((btn) => {
  btn.addEventListener('click', () => navigate(btn.dataset.route));
});
sideNav?.querySelectorAll('[data-font-btn]').forEach((btn) => {
  btn.addEventListener('click', () => {
    const f = btn.dataset.fontBtn;
    store.updateProfile({ fontScale: f });
    applyFontScale(f);
    toast(f === 'lg' ? 'फ़ॉन्ट: बड़ा' : (f === 'sm' ? 'फ़ॉन्ट: छोटा' : 'फ़ॉन्ट: सामान्य'));
  });
});

progressTopBtn?.addEventListener('click', () => navigate('progress'));
topFocusBtn?.addEventListener('click', openFocusTimer);
sideFocusBtn?.addEventListener('click', openFocusTimer);

fontCycleBtn?.addEventListener('click', () => {
  const order = ['sm', 'md', 'lg'];
  const cur = store.state.profile.fontScale || 'md';
  const next = order[(order.indexOf(cur) + 1) % order.length];
  store.updateProfile({ fontScale: next });
  applyFontScale(next);
  toast(next === 'lg' ? 'फ़ॉन्ट: बड़ा (A+)' : (next === 'sm' ? 'फ़ॉन्ट: छोटा (A−)' : 'फ़ॉन्ट: सामान्य (A)'));
});

themeToggleBtn.addEventListener('click', () => {
  const order = ['light', 'sepia', 'dark'];
  const cur = store.state.profile.theme || 'light';
  const next = order[(order.indexOf(cur) + 1) % order.length];
  store.updateProfile({ theme: next });
  applyTheme(next);
  toast(next === 'dark' ? 'थीम: डार्क' : (next === 'sepia' ? 'थीम: सेपिया (पठन मोड)' : 'थीम: लाइट'));
});

settingsBtn.addEventListener('click', openSettingsModal);

window.addEventListener('online', () => {
  if (currentRoute === 'home') renderHome(appMain, actions);
  else if (currentRoute === 'ai') renderAi(appMain, actions);
  else if (currentRoute === 'mock') renderMock(appMain, actions);
});
window.addEventListener('offline', () => {
  if (currentRoute === 'home') renderHome(appMain, actions);
  else if (currentRoute === 'ai') renderAi(appMain, actions);
  else if (currentRoute === 'mock') renderMock(appMain, actions);
});

async function bootstrap() {
  applyTheme(store.state.profile.theme);
  applyFontScale(store.state.profile.fontScale);
  updateHeader();

  try {
    await loadAllQuestions();
    navigate('home');
  } catch (err) {
    appMain.innerHTML = `
      <div class="card stack-sm" style="text-align:center;">
        <h2 class="section-title">लोडिंग त्रुटि</h2>
        <p class="secondary" style="font-size:0.86rem;">${escapeHtml(err.message)}</p>
        <button type="button" class="btn btn--primary" onclick="location.reload()">पुनः प्रयास करें</button>
      </div>
    `;
  }

  if ('serviceWorker' in navigator && location.hostname !== 'bpsctre.appassets.local') {
    navigator.serviceWorker.register('./sw.js').catch(() => {});
  }
}

bootstrap();

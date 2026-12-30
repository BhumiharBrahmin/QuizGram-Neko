/**
 * क्विज़ एवं मॉक टेस्ट स्क्रीन — Tablet CBT Split-View + असली OMR A–E + TTS सुनकर पढ़ें + AI स्टडी चिप्स
 */

import { store } from '../store.js';
import {
  OPTION_NOT_ATTEMPTED,
  hasOriginalOptionE,
  calculateSectionScore,
  evaluateMockTest,
  fmtScore,
} from '../scoring.js';
import { formatSeconds, remainingSeconds, getBlankCount, getSkippedECount, getAnsweredADCount } from '../quiz-engine.js';
import { getSubjectShort, getSubjectBadge, escapeHtml } from '../data/repository.js';
import { toggleSpeak, stopSpeaking } from '../services/voice.js';

let activeTimer = null;

export function stopQuizTimer() {
  stopSpeaking();
  if (activeTimer) {
    clearInterval(activeTimer);
    activeTimer = null;
  }
}

export function renderQuiz(container, ctx, actions) {
  stopQuizTimer();
  const { title, questions, mode, session, startIndex = 0 } = ctx;
  const examMode = store.state.profile.examMode; // 'tre4' | 'tre3'

  if (!questions || questions.length === 0) {
    container.innerHTML = `
      <div class="empty-state">
        <div class="empty-state__icon">📭</div>
        <p>इस सेट में कोई प्रश्न उपलब्ध नहीं है।</p>
        <button type="button" class="btn btn--primary" id="emptyBackBtn">वापस जाएँ</button>
      </div>
    `;
    container.querySelector('#emptyBackBtn')?.addEventListener('click', () => actions.exitQuiz());
    return;
  }

  let idx = Math.min(Math.max(0, startIndex), questions.length - 1);
  if (session && Number.isInteger(session.currentIndex)) {
    idx = Math.min(Math.max(0, session.currentIndex), questions.length - 1);
  }

  const answers = session ? session.answers : {};
  const marked = session ? session.marked : {};
  const timeSpent = session ? (session.timeSpent || (session.timeSpent = {})) : {};
  const checked = {}; // Practice reveal state
  let qStartMs = Date.now();

  function commitQuestionTime() {
    const q = questions[idx];
    if (!q) return;
    const elapsedSec = Math.max(0, Math.round((Date.now() - qStartMs) / 1000));
    if (elapsedSec > 0 && elapsedSec < 1800) {
      timeSpent[q.id] = (timeSpent[q.id] || 0) + elapsedSec;
    }
    qStartMs = Date.now();
  }

  function persistIfMock() {
    if (session) {
      session.currentIndex = idx;
      session.timeSpent = timeSpent;
      store.saveActiveSession(session);
    }
  }

  function updateTimerDisplay() {
    if (!session) return;
    const rem = remainingSeconds(session);
    container.querySelectorAll('.quiz-timer-sync').forEach((pill) => {
      pill.textContent = `⏱ ${formatSeconds(rem)}`;
      pill.classList.toggle('timer-pill--urgent', rem <= 300);
    });
    if (rem <= 0) {
      stopQuizTimer();
      submitTest(true);
    }
  }

  function submitTest(auto = false) {
    commitQuestionTime();
    stopQuizTimer();
    const evaluation = evaluateMockTest(questions, answers, {
      mode: examMode,
      category: store.state.profile.category,
    });

    const totalSec = session
      ? Math.max(1, Math.round((Date.now() - session.startedAt) / 1000))
      : Object.values(timeSpent).reduce((a, b) => a + b, 0);

    // Save wrong & blank questions into Spaced-Repetition Mistake Notebook
    for (const q of questions) {
      const picked = answers[q.id] ?? null;
      if (picked === null || picked === '') {
        if (examMode === 'tre4') {
          store.addMistakeOnly(q, 'blank', '');
        }
      } else if (picked !== OPTION_NOT_ATTEMPTED && !(picked === 'E' && !hasOriginalOptionE(q))) {
        if (picked === q.answer) {
          store.removeMistake(q.id);
        } else {
          store.addMistakeOnly(q, 'wrong', picked);
        }
        store.recordChapterChoice(q, picked);
      }
    }

    store.recordMockResult({
      title,
      mode: examMode,
      score: evaluation.overall.netScore,
      max: evaluation.overall.total,
      correct: evaluation.overall.correct,
      wrong: evaluation.overall.wrong,
      skippedE: evaluation.overall.skippedE,
      blank: evaluation.overall.blank,
      attempted: evaluation.overall.attempted,
      wrongPenalty: evaluation.overall.wrongPenalty,
      blankPenalty: evaluation.overall.blankPenalty,
      accuracy: evaluation.overall.accuracy,
      part1Qualified: evaluation.part1Qualified,
      part1Score: evaluation.part1 ? evaluation.part1.netScore : null,
      part1Total: evaluation.part1 ? evaluation.part1.total : null,
      meritScore: evaluation.merit ? evaluation.merit.netScore : null,
      meritTotal: evaluation.merit ? evaluation.merit.total : null,
      isAiMock: Boolean(session?.meta?.isAiMock),
      totalSec,
    });

    if (auto) actions.toast('समय समाप्त! मॉक टेस्ट अपने-आप सबमिट हो गया।');
    actions.showResult({
      title,
      questions,
      answers,
      evaluation,
      mode: examMode,
      timeSpent,
      totalSec,
      meta: session?.meta || null,
    });
  }

  function openSubmitModal() {
    const blankCount = questions.filter((q) => !answers[q.id]).length;
    const naCount = questions.filter((q) => answers[q.id] === OPTION_NOT_ATTEMPTED).length;
    const answeredCount = questions.filter((q) => answers[q.id] && answers[q.id] !== OPTION_NOT_ATTEMPTED).length;
    const blankLoss = examMode === 'tre4' ? (blankCount / 3).toFixed(2) : '0.00';

    actions.openModal(`
      <div class="stack">
        <div class="row-between">
          <h2 class="section-title">टेस्ट सबमिट करें?</h2>
          <button type="button" class="icon-btn" data-close-modal aria-label="बंद करें">✕</button>
        </div>

        <div class="stat-grid-4">
          <div class="stat-box">
            <span class="stat-box__val" style="color:var(--success);">${answeredCount}</span>
            <span class="stat-box__lbl">उत्तर दिए (A–E)</span>
          </div>
          <div class="stat-box">
            <span class="stat-box__val" style="color:var(--amber);">${naCount}</span>
            <span class="stat-box__lbl">सुरक्षित स्किप (0)</span>
          </div>
          <div class="stat-box" style="grid-column: span 2;">
            <span class="stat-box__val" style="color:${blankCount > 0 && examMode === 'tre4' ? 'var(--danger)' : 'var(--text-primary)'};">${blankCount} बिल्कुल खाली</span>
            <span class="stat-box__lbl">
              ${blankCount > 0 && examMode === 'tre4'
                ? `TRE 4.0 चेतावनी: इन पर लगभग −${blankLoss} अंक कटेंगे!`
                : 'कोई खाली पेनल्टी नहीं।'}
            </span>
          </div>
        </div>

        ${blankCount > 0 && examMode === 'tre4' ? `
          <div class="notice-box">
            <span class="notice-box__icon">⚠</span>
            <div>आपने <strong>${blankCount}</strong> प्रश्न बिल्कुल खाली छोड़े हैं। उन्हें "प्रयास नहीं किया गया" चुनने पर आपके <strong>${blankLoss} अंक बच जाएँगे</strong>।</div>
          </div>
          <button type="button" class="btn btn--secondary btn--full" id="jumpFirstBlankBtn">
            पहले खाली प्रश्न पर जाएँ
          </button>
          <button type="button" class="btn btn--outline btn--full" id="markAllBlankNABtn">
            सभी खाली को "प्रयास नहीं किया गया" करें (0 अंक)
          </button>
        ` : ''}

        <div class="quick-grid">
          <button type="button" class="btn btn--secondary" data-close-modal>वापस टेस्ट में</button>
          <button type="button" class="btn btn--primary" id="confirmSubmitBtn">अभी सबमिट करें</button>
        </div>
      </div>
    `, (modalEl) => {
      modalEl.querySelector('#jumpFirstBlankBtn')?.addEventListener('click', () => {
        const firstBlank = questions.findIndex((q) => !answers[q.id]);
        actions.closeModal();
        if (firstBlank >= 0) {
          commitQuestionTime();
          idx = firstBlank;
          draw();
        }
      });
      modalEl.querySelector('#markAllBlankNABtn')?.addEventListener('click', () => {
        for (const q of questions) {
          if (!answers[q.id]) answers[q.id] = OPTION_NOT_ATTEMPTED;
        }
        persistIfMock();
        actions.closeModal();
        draw();
        actions.toast('सभी खाली प्रश्न "प्रयास नहीं किया गया" चिह्नित किए गए।');
      });
      modalEl.querySelector('#confirmSubmitBtn')?.addEventListener('click', () => {
        actions.closeModal();
        submitTest(false);
      });
    });
  }

  function buildPaletteHtml() {
    return questions.map((q, i) => {
      const a = answers[q.id];
      const cls = [
        'palette-cell',
        i === idx ? 'current' : '',
        a === OPTION_NOT_ATTEMPTED ? 'skipped-e' : (a ? 'answered' : ''),
        marked[q.id] ? 'marked' : '',
      ].filter(Boolean).join(' ');
      return `<button type="button" class="${cls}" data-jump="${i}">${i + 1}</button>`;
    }).join('');
  }

  function openPaletteModal() {
    actions.openModal(`
      <div class="stack">
        <div class="row-between">
          <h2 class="section-title">प्रश्न पैलेट (${questions.length})</h2>
          <button type="button" class="icon-btn" data-close-modal aria-label="बंद करें">✕</button>
        </div>
        <div class="palette-legend">
          <span><i class="legend-dot" style="background:var(--success)"></i>उत्तर दिया</span>
          <span><i class="legend-dot" style="background:var(--amber)"></i>स्किप (0 अंक)</span>
          <span><i class="legend-dot" style="border:1px solid var(--border-strong);background:var(--bg-surface)"></i>खाली</span>
          <span><i class="legend-dot" style="background:var(--info)"></i>समीक्षा</span>
        </div>
        <div class="palette-grid">${buildPaletteHtml()}</div>
      </div>
    `, (modalEl) => {
      modalEl.querySelectorAll('[data-jump]').forEach((b) => {
        b.addEventListener('click', () => {
          commitQuestionTime();
          stopSpeaking();
          idx = Number(b.dataset.jump);
          persistIfMock();
          actions.closeModal();
          draw();
        });
      });
    });
  }

  function draw() {
    const q = questions[idx];
    const picked = answers[q.id] ?? null;
    const isOrigE = hasOriginalOptionE(q);
    const isPractice = mode === 'practice';
    const isRevealed = isPractice && !!checked[q.id];
    const isBookmarked = store.isBookmarked(q.id);
    const isMarked = !!marked[q.id];
    const diffLabel = q.difficulty === 'hard' ? 'कठिन' : (q.difficulty === 'easy' ? 'सरल' : '');

    const keys = ['A', 'B', 'C', 'D', ...(isOrigE ? ['E'] : [])].filter((k) => q.options && q.options[k]);

    const optionsHtml = keys.map((k) => {
      const cls = ['option-btn'];
      if (isRevealed) {
        if (k === q.answer) cls.push('correct');
        else if (picked === k && k !== q.answer) cls.push('wrong');
      } else if (picked === k) {
        cls.push('selected');
      }
      return `
        <button type="button" class="${cls.join(' ')}" data-opt="${k}" ${isRevealed ? 'disabled' : ''}>
          <span class="omr-bubble">${k}</span>
          <span class="option-label">${escapeHtml(q.options[k])}</span>
        </button>
      `;
    }).join('');

    const skipLabel = isOrigE ? '—' : 'E';
    const skipTitle = isOrigE
      ? 'छोड़ें — प्रयास नहीं किया गया (Not Attempted)'
      : 'प्रयास नहीं किया गया (Not Attempted)';
    const skipSub = examMode === 'tre4'
      ? '0 अंक • कोई नेगेटिव कटौती नहीं (खाली छोड़ने पर −1/3)'
      : 'प्रश्न छोड़ें (0 अंक)';
    const skipCls = ['option-btn', 'option-btn--e'];
    if (picked === OPTION_NOT_ATTEMPTED) skipCls.push('selected');

    const skipHtml = `
      <button type="button" class="${skipCls.join(' ')}" data-opt="${OPTION_NOT_ATTEMPTED}" ${isRevealed ? 'disabled' : ''}>
        <span class="omr-bubble">${skipLabel}</span>
        <span class="option-label">
          ${skipTitle}
          <span class="option-sub">${skipSub}</span>
        </span>
      </button>
    `;

    let feedbackHtml = '';
    if (isRevealed) {
      let boxCls = 'explanation-box';
      let verdict = '';
      if (picked === OPTION_NOT_ATTEMPTED) {
        boxCls += ' explanation-box--amber';
        verdict = '🟡 सुरक्षित स्किप (0 अंक) — सही उत्तर: ' + q.answer;
      } else if (picked === q.answer) {
        boxCls += ' explanation-box--success';
        verdict = '✓ बिल्कुल सही! (+1 अंक)';
      } else {
        boxCls += ' explanation-box--danger';
        verdict = `✕ गलत (${examMode === 'tre4' ? '−1/3 अंक' : '0 अंक'}) — सही उत्तर: ${q.answer}`;
      }
      const facts = Array.isArray(q.keyFacts) && q.keyFacts.length > 0
        ? `<ul style="margin:8px 0 0;padding-left:18px;font-size:0.86rem;">${q.keyFacts.map((f) => `<li>${escapeHtml(f)}</li>`).join('')}</ul>`
        : '';
      feedbackHtml = `
        <div class="${boxCls}">
          <div class="row-between wrap" style="margin-bottom:4px;">
            <strong>${verdict}</strong>
            <button type="button" class="tts-btn" id="speakExpBtn">🔊 व्याख्या सुनें</button>
          </div>
          <p>${escapeHtml(q.explanation || 'व्याख्या उपलब्ध नहीं है।')}</p>
          ${facts}
          ${q.ncertRef ? `<p class="muted" style="font-size:0.78rem;margin-top:8px;">संदर्भ: ${escapeHtml(q.ncertRef)}</p>` : ''}
          <div class="row wrap" style="margin-top:10px;gap:6px;">
            <button type="button" class="btn btn--outline btn--sm" id="askAiExplainBtn">✨ विस्तार से समझें</button>
            <button type="button" class="btn btn--secondary btn--sm" data-ai-chip="trick">⚡ याद करने की ट्रिक</button>
            <button type="button" class="btn btn--secondary btn--sm" data-ai-chip="simple">📖 सरल उदाहरण</button>
          </div>
        </div>
      `;
    }

    const ansCount = session ? getAnsweredADCount(session) : Object.values(answers).filter((v) => v && v !== OPTION_NOT_ATTEMPTED).length;
    const naCount = session ? getSkippedECount(session) : Object.values(answers).filter((v) => v === OPTION_NOT_ATTEMPTED).length;
    const blankNow = Math.max(0, questions.length - ansCount - naCount);
    const liveScore = isPractice
      ? calculateSectionScore(questions.filter((x) => checked[x.id]), answers, examMode)
      : null;

    const paletteHtml = buildPaletteHtml();

    container.innerHTML = `
      <div class="stack view-enter">
        <!-- Top Quiz Bar -->
        <div class="quiz-topbar">
          <div class="row" style="min-width:0;">
            <button type="button" class="icon-btn" id="quizExitBtn" aria-label="बाहर निकलें" title="वापस जाएँ">←</button>
            <div style="min-width:0;">
              <div style="font-size:0.88rem;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:44vw;">
                ${escapeHtml(title)}
              </div>
              <div class="muted num" style="font-size:0.74rem;">
                प्रश्न ${idx + 1}/${questions.length} • ${isPractice && liveScore ? `स्कोर: ${fmtScore(liveScore.netScore)}` : `हल: ${ansCount} • स्किप: ${naCount} • खाली: ${blankNow}`}
              </div>
            </div>
          </div>

          <div class="row">
            <button type="button" class="tts-btn" id="speakQBtn" title="प्रश्न सुनें">🔊</button>
            ${session ? `<span class="timer-pill quiz-timer-sync">⏱ --:--</span>` : `
              <button type="button" class="btn btn--primary btn--sm" id="finishPracticeBtn">परिणाम</button>
            `}
          </div>
        </div>

        <!-- CBT Split-View Layout on Tablets (≥ 980px): Left Question | Right Live OMR Palette -->
        <div class="quiz-layout">
          <div class="stack-sm">
            <article class="question-card">
              <div class="row-between wrap">
                <div class="row wrap">
                  <span class="badge ${getSubjectBadge(q.subject)}">${escapeHtml(getSubjectShort(q.subject))}</span>
                  ${q.part === 1 ? '<span class="badge badge--accent">भाग I (क्वालिफाइंग)</span>' : ''}
                  ${q.isAiGenerated ? '<span class="badge badge--info">✨ नया AI प्रश्न</span>' : ''}
                  ${isOrigE ? '<span class="badge badge--info">मूल 5-विकल्प</span>' : ''}
                  ${diffLabel ? `<span class="badge ${q.difficulty === 'hard' ? 'badge--danger' : 'badge--success'}">${diffLabel}</span>` : ''}
                </div>
                <div class="row">
                  <button type="button" class="icon-btn" id="markReviewBtn" aria-label="समीक्षा के लिए चिह्नित करें" title="समीक्षा चिह्न" style="color:${isMarked ? 'var(--info)' : 'var(--text-muted)'};">
                    ${isMarked ? '⚑' : '⚐'}
                  </button>
                  <button type="button" class="icon-btn" id="bookmarkQBtn" aria-label="बुकमार्क करें" title="बुकमार्क" style="color:${isBookmarked ? 'var(--accent)' : 'var(--text-muted)'};">
                    ${isBookmarked ? '★' : '☆'}
                  </button>
                </div>
              </div>

              <div>
                <p class="question-text"><span class="num" style="color:var(--accent);">Q${idx + 1}.</span> ${escapeHtml(q.question)}</p>
                ${q.examYear ? `<p class="muted" style="font-size:0.75rem;margin-top:6px;">${escapeHtml(q.examYear)}${q.subtopic ? ` • ${escapeHtml(q.subtopic)}` : ''}</p>` : ''}
              </div>

              <div class="options-list">
                ${optionsHtml}
                ${skipHtml}
              </div>

              ${picked && !isRevealed ? `
                <button type="button" class="muted" id="clearChoiceBtn" style="font-size:0.82rem;align-self:flex-start;text-decoration:underline;">
                  चयन हटाएँ (खाली करें)
                </button>
              ` : ''}

              ${feedbackHtml}
            </article>

            <!-- Footer Bar (Sticky on Mobile, Inline on Tablet Split-View) -->
            <div class="quiz-footer">
              <button type="button" class="btn btn--secondary btn--sm" id="prevQBtn" ${idx === 0 ? 'disabled' : ''}>← पिछला</button>
              <button type="button" class="btn btn--secondary btn--sm quiz-palette-mobile-only" id="paletteBtn">पैलेट (${ansCount + naCount}/${questions.length})</button>
              <span class="muted num" style="text-align:center;font-size:0.8rem;display:none;" id="splitStatusHint">प्रश्न ${idx + 1}/${questions.length}</span>
              ${idx < questions.length - 1
                ? `<button type="button" class="btn btn--primary btn--sm" id="nextQBtn">अगला →</button>`
                : `<button type="button" class="btn btn--primary btn--sm" id="submitQBtn">सबमिट ✓</button>`}
            </div>
          </div>

          <!-- Tablet Live OMR Side Panel -->
          <aside class="quiz-side-panel" aria-label="लाइव OMR प्रश्न पैलेट">
            <div class="row-between">
              <strong style="font-size:0.9rem;">OMR पैलेट (${questions.length})</strong>
              ${session ? `<span class="timer-pill quiz-timer-sync">⏱ --:--</span>` : ''}
            </div>

            <div class="stat-grid-4" style="grid-template-columns:repeat(3,1fr);gap:6px;">
              <div class="stat-box" style="padding:8px;">
                <span class="stat-box__val" style="font-size:1rem;color:var(--success);">${ansCount}</span>
                <span class="stat-box__lbl" style="font-size:0.68rem;">उत्तर दिए</span>
              </div>
              <div class="stat-box" style="padding:8px;">
                <span class="stat-box__val" style="font-size:1rem;color:var(--amber);">${naCount}</span>
                <span class="stat-box__lbl" style="font-size:0.68rem;">स्किप E (0)</span>
              </div>
              <div class="stat-box" style="padding:8px;">
                <span class="stat-box__val" style="font-size:1rem;color:${blankNow > 0 && examMode === 'tre4' ? 'var(--danger)' : 'var(--text-primary)'};">${blankNow}</span>
                <span class="stat-box__lbl" style="font-size:0.68rem;">खाली</span>
              </div>
            </div>

            <div class="palette-legend">
              <span><i class="legend-dot" style="background:var(--success)"></i>हल</span>
              <span><i class="legend-dot" style="background:var(--amber)"></i>स्किप E</span>
              <span><i class="legend-dot" style="border:1px solid var(--border-strong);background:var(--bg-surface)"></i>खाली</span>
              <span><i class="legend-dot" style="background:var(--info)"></i>समीक्षा</span>
            </div>

            <div class="palette-grid" id="sidePaletteGrid">${paletteHtml}</div>

            <button type="button" class="btn btn--primary btn--sm btn--full" id="sideSubmitBtn">
              टेस्ट सबमिट करें व विश्लेषण देखें ✓
            </button>
          </aside>
        </div>
      </div>
    `;

    updateTimerDisplay();

    // Event bindings
    container.querySelector('#quizExitBtn')?.addEventListener('click', () => {
      commitQuestionTime();
      if (session) {
        persistIfMock();
        actions.toast('आपका टेस्ट सेव हो गया है — होम से कभी भी जारी रखें।');
      }
      stopQuizTimer();
      actions.exitQuiz();
    });

    container.querySelector('#speakQBtn')?.addEventListener('click', (e) => {
      const optSpeech = keys.map((k) => `विकल्प ${k}: ${q.options[k]}`).join('। ');
      toggleSpeak(`q-${q.id}`, `प्रश्न ${idx + 1}: ${q.question}। ${optSpeech}`, e.currentTarget, 'hi-IN');
    });

    container.querySelector('#speakExpBtn')?.addEventListener('click', (e) => {
      toggleSpeak(`exp-${q.id}`, `सही उत्तर ${q.answer}: ${q.options[q.answer]}। व्याख्या: ${q.explanation || ''}`, e.currentTarget, 'hi-IN');
    });

    container.querySelector('#bookmarkQBtn')?.addEventListener('click', () => {
      const added = store.toggleBookmark(q.id);
      actions.toast(added ? 'प्रश्न बुकमार्क में सेव किया गया।' : 'बुकमार्क हटा दिया गया।');
      draw();
    });

    container.querySelector('#markReviewBtn')?.addEventListener('click', () => {
      if (marked[q.id]) delete marked[q.id];
      else marked[q.id] = true;
      persistIfMock();
      draw();
    });

    container.querySelector('#clearChoiceBtn')?.addEventListener('click', () => {
      delete answers[q.id];
      persistIfMock();
      draw();
    });

    container.querySelectorAll('[data-opt]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const val = btn.dataset.opt;
        answers[q.id] = val;
        persistIfMock();

        if (isPractice) {
          checked[q.id] = true;
          if (val !== OPTION_NOT_ATTEMPTED) {
            const isCorrect = val === q.answer;
            store.recordAttempt(q, isCorrect, val, false);
          }
        }
        draw();
      });
    });

    container.querySelector('#prevQBtn')?.addEventListener('click', () => {
      if (idx > 0) {
        commitQuestionTime();
        stopSpeaking();
        idx -= 1;
        persistIfMock();
        draw();
        window.scrollTo({ top: 0, behavior: 'smooth' });
      }
    });

    container.querySelector('#nextQBtn')?.addEventListener('click', () => {
      if (idx < questions.length - 1) {
        commitQuestionTime();
        stopSpeaking();
        idx += 1;
        persistIfMock();
        draw();
        window.scrollTo({ top: 0, behavior: 'smooth' });
      }
    });

    // Side palette jump buttons (tablet split-view)
    container.querySelectorAll('#sidePaletteGrid [data-jump]').forEach((b) => {
      b.addEventListener('click', () => {
        commitQuestionTime();
        stopSpeaking();
        idx = Number(b.dataset.jump);
        persistIfMock();
        draw();
        window.scrollTo({ top: 0, behavior: 'smooth' });
      });
    });

    container.querySelector('#paletteBtn')?.addEventListener('click', openPaletteModal);
    container.querySelector('#submitQBtn')?.addEventListener('click', () => {
      if (session || !isPractice) openSubmitModal();
      else submitTest(false);
    });
    container.querySelector('#sideSubmitBtn')?.addEventListener('click', () => {
      if (session || !isPractice) openSubmitModal();
      else submitTest(false);
    });
    container.querySelector('#finishPracticeBtn')?.addEventListener('click', () => {
      submitTest(false);
    });
    container.querySelector('#askAiExplainBtn')?.addEventListener('click', () => {
      actions.askAiForQuestion(q);
    });
    container.querySelectorAll('[data-ai-chip]').forEach((b) => {
      b.addEventListener('click', () => {
        const mode = b.dataset.aiChip;
        const prompt = mode === 'trick'
          ? `इस प्रश्न के तथ्य और सही उत्तर को हमेशा याद रखने की 1 मज़ेदार हिंदी Memory Trick बताएँ:\nप्रश्न: ${q.question}\nसही उत्तर: ${q.answer}: ${q.options[q.answer]}`
          : `इस प्रश्न की अवधारणा को बिल्कुल सरल रोज़मर्रा के उदाहरण से समझाइए:\nप्रश्न: ${q.question}\nसही उत्तर: ${q.answer}: ${q.options[q.answer]}`;
        actions.askAiPrompt(prompt);
      });
    });
  }

  draw();
  if (session) {
    activeTimer = setInterval(updateTimerDisplay, 1000);
  }
}

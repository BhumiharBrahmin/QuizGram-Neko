/**
 * रिवीज़न हब — 23 ऑफलाइन PDF नोट्स | Spaced Repetition गलती कॉपी | बुकमार्क | TTS फ़्लैशकार्ड | सिलेबस
 */

import { store } from '../store.js';
import { getQuestionsByIds, getSubjectShort, getSubjectBadge, escapeHtml } from '../data/repository.js';
import { FLASHCARDS } from '../data/notes.js';
import { HISTORY_PDF_NOTES } from '../data/pdf-notes.js';
import { SYLLABUS_SECTIONS } from '../data/syllabus.js';
import { toggleSpeak, stopSpeaking } from '../services/voice.js';

let subTab = 'pdfs'; // 'pdfs' | 'mistakes' | 'bookmarks' | 'notes' | 'syllabus'
let pdfFilter = 'all';
let mistakeFilter = 'all';
let cardIndex = 0;
let cardFlipped = false;

export function setRevisionTab(tab) {
  subTab = tab;
}

export function renderRevision(container, actions) {
  const mistakeIds = Object.keys(store.state.mistakes);
  const dueIds = store.getDueReviewIds();
  const bookmarkIds = store.state.bookmarks;

  function renderPdfs() {
    const groups = [
      ['all', `सभी (${HISTORY_PDF_NOTES.length})`],
      ['त्वरित सार', 'त्वरित सार'],
      ['MCQ सेट', 'MCQ सेट'],
      ['प्राचीन भारत', 'प्राचीन'],
      ['मध्यकालीन', 'मध्यकालीन'],
      ['आधुनिक भारत', 'आधुनिक'],
      ['विश्व इतिहास', 'विश्व इतिहास'],
      ['राजनीति विज्ञान', 'राजनीति विज्ञान'],
    ];
    const items = HISTORY_PDF_NOTES.filter((p) => pdfFilter === 'all' || p.badge === pdfFilter);

    return `
      <div class="stack-sm">
        <div class="info-box">
          <strong>ऑफलाइन PDF नोट्स एवं MCQ सेट:</strong> सभी <strong>${HISTORY_PDF_NOTES.length} PDF</strong> (17 इतिहास + 6 राजनीति विज्ञान) ऐप के अंदर सुरक्षित हैं — बिना इंटरनेट के ज़ूम व पेज स्लाइडर सहित पढ़ें। (AI से बने PDF अलग से <em>AI गुरु → AI PDF संग्रह</em> में रहते हैं।)
          <br/><span style="font-size:0.78rem;opacity:0.9;">नोट: इतिहास अध्याय 1–5 और 7–16 शामिल हैं (अध्याय 6 मिलने पर जोड़ा जा सकता है)।</span>
        </div>

        <div class="chips">
          ${groups.map(([id, lbl]) => `
            <button type="button" class="chip ${pdfFilter === id ? 'active' : ''}" data-pf="${escapeHtml(id)}">${escapeHtml(lbl)}</button>
          `).join('')}
        </div>

        <div class="grid-cards-2 grid-chapters">
          ${items.map((p) => `
            <div class="card stack-sm" style="display:flex;flex-direction:column;">
              <div class="row-between wrap">
                <span class="badge ${p.badgeClass}">${escapeHtml(p.badge)}</span>
                <span class="muted num" style="font-size:0.75rem;">PDF • ${p.sizeKb} KB</span>
              </div>
              <h2 style="font-size:0.96rem;font-weight:700;line-height:1.42;">${escapeHtml(p.title)}</h2>
              <p class="secondary" style="font-size:0.81rem;line-height:1.5;flex:1;">${escapeHtml(p.subtitle)}</p>
              <div class="row-between">
                <span class="muted" style="font-size:0.75rem;">बिल्ट-इन ऑफलाइन रीडर</span>
                <button type="button" class="btn btn--primary btn--sm" data-open-pdf="${escapeHtml(p.file)}" data-pdf-title="${escapeHtml(p.title)}">
                  पढ़ें →
                </button>
              </div>
            </div>
          `).join('')}
        </div>
      </div>
    `;
  }

  function renderMistakes() {
    const entries = mistakeIds
      .map((id) => ({ id, meta: store.state.mistakes[id] }))
      .filter((x) => {
        if (mistakeFilter === 'due') return dueIds.includes(x.id);
        return mistakeFilter === 'all' || x.meta?.subject === mistakeFilter;
      });
    const qs = getQuestionsByIds(entries.map((e) => e.id));

    return `
      <div class="stack-sm">
        <div class="info-box" style="font-size:0.82rem;">
          <strong>स्मार्ट दोहराव (Spaced Repetition):</strong> गलत प्रश्न तुरंत देय होते हैं; सही दोहराने पर वे 1 दिन → 3 दिन बाद फिर पूछे जाते हैं और 3 बार सही होने पर अपने-आप ग्रेजुएट हो जाते हैं। आज देय: <strong>${dueIds.length} प्रश्न</strong>।
        </div>
        <div class="chips">
          ${[
            ['all', `सभी (${mistakeIds.length})`],
            ['due', `आज देय (${dueIds.length})`],
            ['history', 'इतिहास'],
            ['polity', 'राजनीति विज्ञान'],
            ['gs', 'सामान्य अध्ययन'],
            ['lang_hi', 'हिंदी'],
            ['lang_en', 'English'],
          ].map(([id, lbl]) => `
            <button type="button" class="chip ${mistakeFilter === id ? 'active' : ''}" data-mf="${id}">${lbl}</button>
          `).join('')}
        </div>

        ${qs.length === 0 ? `
          <div class="empty-state">
            <div class="empty-state__icon">✨</div>
            <p>यहाँ अभी कोई गलत या खाली छूटा प्रश्न नहीं है।</p>
            <p class="muted" style="font-size:0.8rem;">क्विज़/मॉक में गलत होने वाले प्रश्न अपने-आप यहाँ सेव हो जाएँगे।</p>
          </div>
        ` : `
          <div class="quick-grid">
            <button type="button" class="btn btn--primary btn--sm" id="retryMistakesBtn">इन ${qs.length} को फिर हल करें</button>
            <button type="button" class="btn btn--danger btn--sm" id="clearMistakesBtn">कॉपी साफ़ करें</button>
          </div>
          <div class="grid-cards-2">
            ${qs.slice(0, 60).map((q) => {
              const m = store.state.mistakes[q.id];
              return `
                <div class="card stack-sm" style="display:flex;flex-direction:column;">
                  <div class="row-between wrap">
                    <span class="badge ${getSubjectBadge(q.subject)}">${escapeHtml(getSubjectShort(q.subject))}</span>
                    <span class="badge ${m?.reason === 'blank' ? 'badge--amber' : 'badge--danger'}">
                      ${m?.reason === 'blank' ? 'खाली छूटा' : `गलत (${m?.picked || '-'})`} • स्तर ${m?.reviewLevel || 0}/3
                    </span>
                  </div>
                  <p style="font-size:0.9rem;font-weight:600;line-height:1.5;">${escapeHtml(q.question)}</p>
                  <p class="secondary" style="font-size:0.82rem;">
                    सही उत्तर: <strong style="color:var(--success);">${q.answer}: ${escapeHtml(q.options?.[q.answer] || '')}</strong>
                  </p>
                  ${q.explanation ? `<p class="muted" style="font-size:0.8rem;flex:1;">${escapeHtml(q.explanation)}</p>` : ''}
                  <div class="row wrap" style="gap:8px;">
                    <button type="button" class="btn btn--outline btn--sm" data-ai-mistake="${escapeHtml(q.id)}">✨ AI से समझें</button>
                    <button type="button" class="btn btn--secondary btn--sm" data-rm-mistake="${escapeHtml(q.id)}">हटाएँ (याद ✓)</button>
                  </div>
                </div>
              `;
            }).join('')}
          </div>
        `}
      </div>
    `;
  }

  function renderBookmarks() {
    const qs = getQuestionsByIds(bookmarkIds);
    if (qs.length === 0) {
      return `
        <div class="empty-state">
          <div class="empty-state__icon">★</div>
          <p>अभी कोई प्रश्न बुकमार्क नहीं किया गया है।</p>
          <p class="muted" style="font-size:0.8rem;">क्विज़ में ऊपर ☆ बटन दबाकर महत्वपूर्ण प्रश्न सेव करें।</p>
        </div>
      `;
    }
    return `
      <div class="stack-sm">
        <button type="button" class="btn btn--primary" id="practiceBookmarksBtn" style="align-self:flex-start;">
          सभी ${qs.length} बुकमार्क प्रश्नों का अभ्यास करें →
        </button>
        <div class="grid-cards-2">
          ${qs.map((q) => `
            <div class="card stack-sm">
              <div class="row-between">
                <span class="badge ${getSubjectBadge(q.subject)}">${escapeHtml(getSubjectShort(q.subject))}</span>
                <button type="button" class="muted" style="font-size:0.78rem;" data-unbm="${escapeHtml(q.id)}">हटाएँ ✕</button>
              </div>
              <p style="font-size:0.9rem;font-weight:600;line-height:1.5;">${escapeHtml(q.question)}</p>
              <p class="secondary" style="font-size:0.82rem;">उत्तर: <strong style="color:var(--success);">${q.answer}: ${escapeHtml(q.options?.[q.answer] || '')}</strong></p>
            </div>
          `).join('')}
        </div>
      </div>
    `;
  }

  function renderFlashcards() {
    const card = FLASHCARDS[cardIndex % FLASHCARDS.length];
    const known = store.state.knownFlashcards.includes(card.id);
    const knownCount = store.state.knownFlashcards.length;

    return `
      <div class="stack" style="max-width:720px;margin:0 auto;width:100%;">
        <div class="row-between wrap">
          <span class="badge badge--accent">${escapeHtml(card.category)}</span>
          <div class="row">
            <button type="button" class="tts-btn" id="fcSpeakBtn">🔊 सुनें</button>
            <span class="muted num" style="font-size:0.8rem;">कार्ड ${cardIndex + 1}/${FLASHCARDS.length} • याद: ${knownCount}</span>
          </div>
        </div>

        <button type="button" class="flashcard ${cardFlipped ? 'flashcard--back' : ''}" id="flashcardBox" style="min-height:260px;">
          <span class="muted" style="font-size:0.76rem;font-weight:600;letter-spacing:0.03em;">
            ${cardFlipped ? 'उत्तर / महत्वपूर्ण सूत्र (पलटने हेतु टैप करें)' : 'प्रश्न (उत्तर देखने हेतु टैप करें)'}
          </span>
          <div class="${cardFlipped ? 'flashcard__a' : 'flashcard__q'}" style="white-space:pre-line;">
            ${escapeHtml(cardFlipped ? card.a : card.q)}
          </div>
        </button>

        <div class="quick-grid">
          <button type="button" class="btn btn--secondary" id="fcPrevBtn">← पिछला</button>
          <button type="button" class="btn btn--primary" id="fcNextBtn">अगला →</button>
        </div>

        <button type="button" class="btn ${known ? 'btn--secondary' : 'btn--outline'} btn--full" id="fcKnownBtn">
          ${known ? '✓ याद किया हुआ (हटाएँ)' : 'इसे "याद हो गया" चिह्नित करें'}
        </button>
      </div>
    `;
  }

  function renderSyllabus() {
    const doneMap = store.state.syllabusDone;
    let totalTopics = 0;
    let doneTopics = 0;
    SYLLABUS_SECTIONS.forEach((sec) => {
      sec.topics.forEach((t) => {
        totalTopics += 1;
        if (doneMap[t.id]) doneTopics += 1;
      });
    });
    const pct = totalTopics > 0 ? Math.round((doneTopics / totalTopics) * 100) : 0;

    return `
      <div class="stack-sm">
        <div class="card stack-sm">
          <div class="row-between">
            <span class="section-title">कक्षा 9–10 TGT सिलेबस प्रगति</span>
            <span class="badge badge--accent num">${doneTopics}/${totalTopics} (${pct}%)</span>
          </div>
          <div class="progress-track">
            <div class="progress-fill progress-fill--success" style="width:${pct}%"></div>
          </div>
        </div>

        <div class="grid-cards-2">
          ${SYLLABUS_SECTIONS.map((sec, idx) => {
            const secDone = sec.topics.filter((t) => doneMap[t.id]).length;
            return `
              <details class="accordion" ${idx < 4 ? 'open' : ''}>
                <summary>
                  <span>${escapeHtml(sec.title)}</span>
                  <span class="badge num">${secDone}/${sec.topics.length}</span>
                </summary>
                <div class="accordion-body">
                  <p class="muted" style="font-size:0.76rem;margin-bottom:6px;">${escapeHtml(sec.levelNote)}</p>
                  ${sec.topics.map((t) => {
                    const isDone = !!doneMap[t.id];
                    return `
                      <label class="checklist-item ${isDone ? 'done' : ''}">
                        <input type="checkbox" data-syl="${escapeHtml(t.id)}" ${isDone ? 'checked' : ''} />
                        <span class="checklist-item__text" style="font-size:0.86rem;line-height:1.5;">${escapeHtml(t.text)}</span>
                      </label>
                    `;
                  }).join('')}
                </div>
              </details>
            `;
          }).join('')}
        </div>
      </div>
    `;
  }

  let bodyHtml = '';
  if (subTab === 'pdfs') bodyHtml = renderPdfs();
  else if (subTab === 'mistakes') bodyHtml = renderMistakes();
  else if (subTab === 'bookmarks') bodyHtml = renderBookmarks();
  else if (subTab === 'notes') bodyHtml = renderFlashcards();
  else bodyHtml = renderSyllabus();

  container.innerHTML = `
    <div class="stack view-enter">
      <div>
        <h1 class="page-title">रिवीज़न एवं नोट्स</h1>
        <p class="page-lead">23 ऑफलाइन PDF नोट्स, स्मार्ट दोहराव गलती कॉपी, बुकमार्क, बोलने वाले फ़्लैशकार्ड्स और सिलेबस।</p>
      </div>

      <div class="seg-tabs" role="tablist">
        <button type="button" class="seg-tab ${subTab === 'pdfs' ? 'active' : ''}" data-st="pdfs">PDF नोट्स (${HISTORY_PDF_NOTES.length})</button>
        <button type="button" class="seg-tab ${subTab === 'mistakes' ? 'active' : ''}" data-st="mistakes">गलतियाँ (${mistakeIds.length})</button>
        <button type="button" class="seg-tab ${subTab === 'bookmarks' ? 'active' : ''}" data-st="bookmarks">सेव (${bookmarkIds.length})</button>
        <button type="button" class="seg-tab ${subTab === 'notes' ? 'active' : ''}" data-st="notes">फ़्लैशकार्ड</button>
        <button type="button" class="seg-tab ${subTab === 'syllabus' ? 'active' : ''}" data-st="syllabus">सिलेबस</button>
      </div>

      ${bodyHtml}
    </div>
  `;

  container.querySelectorAll('[data-st]').forEach((b) => {
    b.addEventListener('click', () => {
      stopSpeaking();
      subTab = b.dataset.st;
      renderRevision(container, actions);
    });
  });

  // PDF Notes handlers
  container.querySelectorAll('[data-pf]').forEach((b) => {
    b.addEventListener('click', () => {
      pdfFilter = b.dataset.pf;
      renderRevision(container, actions);
    });
  });
  container.querySelectorAll('[data-open-pdf]').forEach((b) => {
    b.addEventListener('click', () => {
      const file = b.dataset.openPdf;
      const title = b.dataset.pdfTitle;
      if (window.AndroidBridge && typeof window.AndroidBridge.openPdf === 'function') {
        window.AndroidBridge.openPdf(file, title);
      } else {
        window.open(`./assets/notes_pdf/${file}`, '_blank', 'noopener');
      }
    });
  });

  // Mistake handlers
  container.querySelectorAll('[data-mf]').forEach((b) => {
    b.addEventListener('click', () => {
      mistakeFilter = b.dataset.mf;
      renderRevision(container, actions);
    });
  });
  container.querySelector('#retryMistakesBtn')?.addEventListener('click', () => {
    const ids = mistakeIds.filter((id) => {
      if (mistakeFilter === 'due') return dueIds.includes(id);
      return mistakeFilter === 'all' || store.state.mistakes[id]?.subject === mistakeFilter;
    });
    actions.startCustomQuiz('गलती कॉपी पुनर्अभ्यास', getQuestionsByIds(ids), 'practice');
  });
  container.querySelector('#clearMistakesBtn')?.addEventListener('click', () => {
    store.clearAllMistakes();
    renderRevision(container, actions);
    actions.toast('गलती कॉपी साफ़ हो गई।');
  });
  container.querySelectorAll('[data-rm-mistake]').forEach((b) => {
    b.addEventListener('click', () => {
      store.removeMistake(b.dataset.rmMistake);
      renderRevision(container, actions);
    });
  });
  container.querySelectorAll('[data-ai-mistake]').forEach((b) => {
    b.addEventListener('click', () => {
      const q = getQuestionsByIds([b.dataset.aiMistake])[0];
      if (q) actions.askAiForQuestion(q);
    });
  });

  // Bookmark handlers
  container.querySelector('#practiceBookmarksBtn')?.addEventListener('click', () => {
    actions.startCustomQuiz('बुकमार्क प्रश्न अभ्यास', getQuestionsByIds(bookmarkIds), 'practice');
  });
  container.querySelectorAll('[data-unbm]').forEach((b) => {
    b.addEventListener('click', () => {
      store.toggleBookmark(b.dataset.unbm);
      renderRevision(container, actions);
    });
  });

  // Flashcard handlers
  container.querySelector('#fcSpeakBtn')?.addEventListener('click', (e) => {
    const card = FLASHCARDS[cardIndex % FLASHCARDS.length];
    toggleSpeak(`fc-${card.id}`, cardFlipped ? card.a : card.q, e.currentTarget, 'hi-IN');
  });
  container.querySelector('#flashcardBox')?.addEventListener('click', () => {
    stopSpeaking();
    cardFlipped = !cardFlipped;
    renderRevision(container, actions);
  });
  container.querySelector('#fcPrevBtn')?.addEventListener('click', () => {
    stopSpeaking();
    cardIndex = (cardIndex - 1 + FLASHCARDS.length) % FLASHCARDS.length;
    cardFlipped = false;
    renderRevision(container, actions);
  });
  container.querySelector('#fcNextBtn')?.addEventListener('click', () => {
    stopSpeaking();
    cardIndex = (cardIndex + 1) % FLASHCARDS.length;
    cardFlipped = false;
    renderRevision(container, actions);
  });
  container.querySelector('#fcKnownBtn')?.addEventListener('click', () => {
    store.toggleFlashcardKnown(FLASHCARDS[cardIndex].id);
    renderRevision(container, actions);
  });

  // Syllabus handlers
  container.querySelectorAll('[data-syl]').forEach((chk) => {
    chk.addEventListener('change', () => {
      store.toggleSyllabusTopic(chk.dataset.syl);
      renderRevision(container, actions);
    });
  });
}

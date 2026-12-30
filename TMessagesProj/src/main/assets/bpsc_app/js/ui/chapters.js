/**
 * अध्याय सूची एवं वॉइस प्रश्न खोज (टैबलेट पर 2–3 कॉलम प्रो ग्रिड)
 */

import { store } from '../store.js';
import {
  getChapters,
  searchQuestions,
  getSubjectShort,
  getSubjectBadge,
  escapeHtml,
} from '../data/repository.js';
import { MIC_SVG, startVoiceInput, stopVoiceInput } from '../services/voice.js';

let activeFilter = 'all';
let searchText = '';
let searchMicActive = false;

const FILTERS = [
  { id: 'all', label: 'सभी' },
  { id: 'language', label: 'भाषा (भाग I)' },
  { id: 'tre_pyq', label: 'TRE 1–3 PYQ' },
  { id: 'scert', label: 'SCERT 9–10' },
  { id: 'stet', label: 'STET 2023' },
  { id: 'history', label: 'इतिहास' },
  { id: 'polity', label: 'राजनीति विज्ञान' },
  { id: 'gs', label: 'सामान्य अध्ययन' },
  { id: 'bonus', label: 'गणित/विज्ञान/हिंदी' },
];

export function renderChapters(container, actions) {
  const allChapters = getChapters();

  const filtered = allChapters.filter((ch) => {
    if (activeFilter === 'all') return true;
    if (['history', 'polity', 'gs'].includes(activeFilter)) return ch.subject === activeFilter;
    return ch.group === activeFilter;
  });

  const searchResults = searchText.trim().length >= 2 ? searchQuestions(searchText, 40) : null;

  container.innerHTML = `
    <div class="stack view-enter">
      <div>
        <h1 class="page-title">अध्याय सूची एवं खोज</h1>
        <p class="page-lead">कुल ${allChapters.length} अध्याय • बोलकर या लिखकर तुरंत प्रश्न खोजें व अभ्यास करें।</p>
      </div>

      <!-- Search Input + Voice Mic -->
      <div class="field">
        <label for="chapterSearchInput" class="sr-only">प्रश्न या अध्याय खोजें</label>
        <div class="input-with-mic">
          <input
            type="search"
            id="chapterSearchInput"
            class="input"
            placeholder="प्रश्न, टॉपिक या वर्ष खोजें (उदा. चंपारण, संविधान, 1942)..."
            value="${escapeHtml(searchText)}"
          />
          <button type="button" class="mic-btn ${searchMicActive ? 'listening' : ''}" id="chapterMicBtn" title="बोलकर खोजें" aria-label="वॉइस सर्च">
            ${MIC_SVG}
          </button>
        </div>
      </div>

      <!-- Filter Chips -->
      <div class="chips" role="tablist" aria-label="अध्याय फ़िल्टर">
        ${FILTERS.map((f) => `
          <button type="button" class="chip ${activeFilter === f.id ? 'active' : ''}" data-filter="${f.id}">
            ${escapeHtml(f.label)}
          </button>
        `).join('')}
      </div>

      ${searchResults !== null ? `
        <section class="stack-sm">
          <div class="row-between">
            <h2 class="section-title">खोज परिणाम (${searchResults.length}${searchResults.length >= 40 ? '+' : ''})</h2>
            <button type="button" class="btn btn--secondary btn--sm" id="clearSearchBtn">साफ़ करें</button>
          </div>
          ${searchResults.length === 0 ? `
            <div class="empty-state">
              <div class="empty-state__icon">🔍</div>
              <p>"${escapeHtml(searchText)}" के लिए कोई प्रश्न नहीं मिला।</p>
            </div>
          ` : `
            <div class="grid-cards-2">
              ${searchResults.map((q) => `
                <button type="button" class="card card--interactive stack-sm" data-open-qid="${escapeHtml(q.id)}">
                  <div class="row-between wrap">
                    <span class="badge ${getSubjectBadge(q.subject)}">${escapeHtml(getSubjectShort(q.subject))}</span>
                    <span class="muted" style="font-size:0.72rem;">${escapeHtml(q.examYear || q.chapter)}</span>
                  </div>
                  <p style="font-size:0.9rem;font-weight:600;line-height:1.5;">${escapeHtml(q.question)}</p>
                </button>
              `).join('')}
            </div>
            <button type="button" class="btn btn--primary" id="practiceSearchResultsBtn" style="align-self:flex-start;">
              इन ${searchResults.length} प्रश्नों का अभ्यास करें →
            </button>
          `}
        </section>
      ` : `
        <section class="grid-cards-2 grid-chapters">
          ${filtered.map((ch) => {
            const prog = store.state.chapterProgress[ch.chapter] || {};
            const total = ch.questions.length;
            let done = 0;
            let right = 0;
            for (const q of ch.questions) {
              const picked = prog[q.id];
              if (picked) {
                done += 1;
                if (picked === q.answer) right += 1;
              }
            }
            const pct = total > 0 ? Math.round((done / total) * 100) : 0;
            const acc = done > 0 ? Math.round((right / done) * 100) : 0;

            return `
              <div class="card stack-sm" style="display:flex;flex-direction:column;">
                <div class="row-between wrap">
                  <span class="badge ${getSubjectBadge(ch.subject)}">${escapeHtml(getSubjectShort(ch.subject))}</span>
                  <span class="muted num" style="font-size:0.76rem;">
                    ${total} प्रश्न ${done > 0 ? `• सही ${acc}%` : ''}
                  </span>
                </div>
                <h2 style="font-size:0.95rem;font-weight:700;line-height:1.45;flex:1;">
                  ${escapeHtml(ch.chapter)}
                </h2>
                <div class="progress-track" aria-label="प्रगति ${pct}%">
                  <div class="progress-fill ${pct === 100 ? 'progress-fill--success' : ''}" style="width:${pct}%"></div>
                </div>
                <div class="row-between">
                  <span class="muted num" style="font-size:0.75rem;">${done}/${total} हल (${pct}%)</span>
                  <div class="row">
                    <button type="button" class="btn btn--secondary btn--sm" data-exam-ch="${escapeHtml(ch.chapter)}">
                      मॉक
                    </button>
                    <button type="button" class="btn btn--primary btn--sm" data-prac-ch="${escapeHtml(ch.chapter)}">
                      अभ्यास →
                    </button>
                  </div>
                </div>
              </div>
            `;
          }).join('')}
        </section>
      `}
    </div>
  `;

  const input = container.querySelector('#chapterSearchInput');
  let timer;
  input?.addEventListener('input', (e) => {
    clearTimeout(timer);
    searchText = e.target.value;
    timer = setTimeout(() => {
      renderChapters(container, actions);
      const nextInput = container.querySelector('#chapterSearchInput');
      if (nextInput) {
        nextInput.focus();
        const len = nextInput.value.length;
        nextInput.setSelectionRange(len, len);
      }
    }, 220);
  });

  container.querySelector('#chapterMicBtn')?.addEventListener('click', () => {
    if (searchMicActive) {
      stopVoiceInput();
      searchMicActive = false;
      renderChapters(container, actions);
      return;
    }
    startVoiceInput({
      lang: 'hi-IN',
      prompt: 'खोजने के लिए शब्द बोलें...',
      onStart: () => {
        searchMicActive = true;
        container.querySelector('#chapterMicBtn')?.classList.add('listening');
      },
      onInterim: (txt) => {
        const inp = container.querySelector('#chapterSearchInput');
        if (inp) inp.value = txt;
      },
      onResult: (txt) => {
        searchText = txt;
        renderChapters(container, actions);
      },
      onError: (msg) => actions.toast(msg),
      onEnd: () => {
        searchMicActive = false;
        container.querySelector('#chapterMicBtn')?.classList.remove('listening');
      },
    });
  });

  container.querySelector('#clearSearchBtn')?.addEventListener('click', () => {
    searchText = '';
    renderChapters(container, actions);
  });

  container.querySelector('#practiceSearchResultsBtn')?.addEventListener('click', () => {
    if (searchResults && searchResults.length > 0) {
      actions.startCustomQuiz(`खोज: "${searchText}"`, searchResults, 'practice');
    }
  });

  container.querySelectorAll('[data-open-qid]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const qid = btn.dataset.openQid;
      const idx = searchResults.findIndex((x) => x.id === qid);
      actions.startCustomQuiz(`खोज परिणाम`, searchResults, 'practice', Math.max(0, idx));
    });
  });

  container.querySelectorAll('[data-filter]').forEach((btn) => {
    btn.addEventListener('click', () => {
      activeFilter = btn.dataset.filter;
      searchText = '';
      renderChapters(container, actions);
    });
  });

  container.querySelectorAll('[data-prac-ch]').forEach((btn) => {
    btn.addEventListener('click', () => actions.openChapter(btn.dataset.pracCh, 'practice'));
  });

  container.querySelectorAll('[data-exam-ch]').forEach((btn) => {
    btn.addEventListener('click', () => actions.openChapter(btn.dataset.examCh, 'exam'));
  });
}

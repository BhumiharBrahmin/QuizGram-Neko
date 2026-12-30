/**
 * प्रगति, विश्लेषण, AI इतिहास प्रबंधन, प्रश्न इम्पोर्ट व डेटा बैकअप स्क्रीन (Tablet 2-Column Dashboard)
 */

import { store } from '../store.js';
import { validateQuestionImport, fmtScore } from '../scoring.js';
import { getSubjectLabel, getAllQuestions, rebuildIndex, escapeHtml } from '../data/repository.js';

function triggerDownloadOrShare(filename, text) {
  if (window.AndroidBridge && typeof window.AndroidBridge.shareText === 'function') {
    window.AndroidBridge.shareText(filename, text);
    return;
  }
  const blob = new Blob([text], { type: 'application/json;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

export function renderProgress(container, actions) {
  const { attemptedBySubject, mockHistory, customQuestions, aiQuestionHistory, aiPdfs } = store.state;
  const totalQ = getAllQuestions().length;

  let totalAttempted = 0;
  let totalCorrect = 0;
  Object.values(attemptedBySubject).forEach((s) => {
    totalAttempted += s.total || 0;
    totalCorrect += s.correct || 0;
  });
  const overallAcc = totalAttempted > 0 ? Math.round((totalCorrect / totalAttempted) * 100) : 0;

  let negWrongLoss = 0;
  let negBlankLoss = 0;
  mockHistory.forEach((m) => {
    negWrongLoss += Number(m.wrongPenalty || 0);
    negBlankLoss += Number(m.blankPenalty || 0);
  });

  const subjectRows = Object.entries(attemptedBySubject)
    .filter(([, v]) => v.total > 0)
    .sort((a, b) => b[1].total - a[1].total);

  container.innerHTML = `
    <div class="stack-lg view-enter">
      <div>
        <h1 class="page-title">प्रगति एवं डेटा प्रबंधन</h1>
        <p class="page-lead">विषयवार दक्षता, 7-दिन चार्ट, नेगेटिव मार्किंग विश्लेषण, AI दोहराव-रोधी रजिस्ट्री और बैकअप।</p>
      </div>

      <!-- Overall Stats -->
      <section class="card stack-sm">
        <h2 class="section-title">कुल अध्ययन आँकड़े</h2>
        <div class="stat-grid-4">
          <div class="stat-box">
            <span class="stat-box__val">${totalAttempted}</span>
            <span class="stat-box__lbl">हल किए प्रश्न</span>
          </div>
          <div class="stat-box">
            <span class="stat-box__val" style="color:var(--success);">${overallAcc}%</span>
            <span class="stat-box__lbl">कुल एक्यूरेसी</span>
          </div>
          <div class="stat-box">
            <span class="stat-box__val" style="color:var(--danger);">−${fmtScore(negWrongLoss)}</span>
            <span class="stat-box__lbl">गलत उत्तर से कटौती</span>
          </div>
          <div class="stat-box">
            <span class="stat-box__val" style="color:var(--amber);">−${fmtScore(negBlankLoss)}</span>
            <span class="stat-box__lbl">खाली छोड़ने से कटौती</span>
          </div>
        </div>
      </section>

      <!-- 2-Column Tablet Dashboard -->
      <div class="grid-bento-2">
        <!-- 7-Day Activity Chart -->
        <section class="card stack-sm">
          ${(() => {
            const days = store.getLast7DaysActivity();
            const goal = Math.max(5, Number(store.state.profile.dailyGoal) || 40);
            const maxVal = Math.max(goal, ...days.map((d) => d.count));
            const focus = store.getTodayFocusStats();
            return `
              <div class="row-between wrap">
                <h2 class="section-title">पिछले 7 दिनों की तैयारी</h2>
                <span class="badge badge--info num">आज फोकस: ${focus.minutes} मि. (${focus.sessions} सत्र)</span>
              </div>
              <div class="week-chart" role="img" aria-label="पिछले 7 दिनों के हल किए गए प्रश्न">
                ${days.map((d) => {
                  const h = d.count === 0 ? 4 : Math.max(10, Math.round((d.count / maxVal) * 100));
                  const barCls = d.count === 0 ? 'week-bar week-bar--zero' : (d.count >= goal ? 'week-bar week-bar--goal' : 'week-bar');
                  return `
                    <div class="week-col">
                      <span class="week-val">${d.count}</span>
                      <div class="week-bar-wrap">
                        <div class="${barCls}" style="height:${h}%"></div>
                      </div>
                      <span class="week-lbl">${escapeHtml(d.label)}</span>
                    </div>
                  `;
                }).join('')}
              </div>
              <p class="muted" style="font-size:0.76rem;">हरा बार = दैनिक लक्ष्य (${goal} प्रश्न) पूरा</p>
            `;
          })()}
        </section>

        <!-- Subject Mastery -->
        <section class="card stack-sm">
          <h2 class="section-title">विषयवार मज़बूती</h2>
          ${subjectRows.length === 0 ? `
            <p class="muted" style="font-size:0.84rem;">अभ्यास शुरू करते ही यहाँ विषयवार ग्राफ दिखेगा।</p>
          ` : subjectRows.map(([k, v]) => {
            const pct = Math.round((v.correct / v.total) * 100);
            return `
              <div class="bar-row">
                <div class="bar-row__meta">
                  <span style="font-weight:600;">${escapeHtml(getSubjectLabel(k))}</span>
                  <span class="num muted">${v.correct}/${v.total} (${pct}%)</span>
                </div>
                <div class="progress-track">
                  <div class="progress-fill ${pct >= 65 ? 'progress-fill--success' : (pct >= 40 ? 'progress-fill--amber' : 'progress-fill--danger')}" style="width:${pct}%"></div>
                </div>
              </div>
            `;
          }).join('')}
        </section>
      </div>

      <!-- AI History Registry + Mock History -->
      <div class="grid-bento-2">
        <section class="card stack-sm">
          <div class="row-between wrap">
            <h2 class="section-title">हाल के मॉक टेस्ट (${mockHistory.length})</h2>
          </div>
          ${mockHistory.length === 0 ? `
            <p class="muted" style="font-size:0.84rem;">अभी कोई मॉक टेस्ट सबमिट नहीं हुआ है।</p>
          ` : mockHistory.slice(0, 10).map((m) => `
            <div style="border-bottom:1px solid var(--border-subtle);padding:8px 0;">
              <div class="row-between wrap">
                <strong style="font-size:0.88rem;">${m.isAiMock ? '✨ ' : ''}${escapeHtml(m.title)}</strong>
                <span class="badge badge--accent num">${fmtScore(m.score)}/${m.max}</span>
              </div>
              <p class="muted num" style="font-size:0.75rem;margin-top:2px;">
                सही ${m.correct} • गलत ${m.wrong} • खाली ${m.blank} • एक्यूरेसी ${m.accuracy}%
                • ${new Date(m.date).toLocaleDateString('hi-IN')}
              </p>
            </div>
          `).join('')}
        </section>

        <section class="card stack-sm" style="justify-content:space-between;">
          <div class="stack-sm">
            <div class="row-between wrap">
              <h2 class="section-title">AI दोहराव-रोधी इतिहास</h2>
              <span class="badge badge--info num">${aiQuestionHistory.length} अनूठे प्रश्न</span>
            </div>
            <p class="secondary" style="font-size:0.82rem;line-height:1.55;">
              जब भी आप Gemini से नया मॉक टेस्ट बनाते हैं, ऐप सभी <strong>${totalQ} पुस्तक प्रश्नों</strong> और इन <strong>${aiQuestionHistory.length} पहले पूछे गए AI प्रश्नों</strong> से मिलान करके दोहराव रोकता है।
            </p>
            <p class="muted" style="font-size:0.78rem;">अलग AI PDF संग्रह: <strong>${aiPdfs.length} फ़ाइलें</strong></p>
          </div>
          <button type="button" class="btn btn--danger btn--sm" id="clearAiHistoryBtn" ${aiQuestionHistory.length === 0 ? 'disabled' : ''}>
            AI प्रश्न इतिहास रीसेट करें
          </button>
        </section>
      </div>

      <!-- Custom Question JSON Import & Backup -->
      <div class="grid-bento-2">
        <section class="card stack-sm">
          <div class="row-between">
            <h2 class="section-title">नए प्रश्न जोड़ें (JSON Import)</h2>
            <span class="badge num">${totalQ} कुल • ${customQuestions.length} कस्टम</span>
          </div>
          <textarea id="importJsonArea" class="textarea" placeholder='[{"question":"प्रश्न?","options":{"A":"...","B":"...","C":"...","D":"..."},"answer":"A","chapter":"नया सेट","explanation":"व्याख्या"}]'></textarea>
          <div class="quick-grid">
            <button type="button" class="btn btn--primary btn--sm" id="importJsonBtn">प्रश्न जोड़ें</button>
            <button type="button" class="btn btn--secondary btn--sm" id="clearCustomQBtn" ${customQuestions.length === 0 ? 'disabled' : ''}>कस्टम हटाएँ</button>
          </div>
          <p id="importMsg" class="muted" style="font-size:0.8rem;"></p>
        </section>

        <section class="card stack-sm" style="justify-content:space-between;">
          <div class="stack-sm">
            <h2 class="section-title">डेटा बैकअप व रिस्टोर</h2>
            <p class="muted" style="font-size:0.8rem;">इसमें आपकी प्रगति, बुकमार्क, गलती कॉपी, AI प्रश्न इतिहास एवं AI PDF मेटाडेटा सुरक्षित रहता है।</p>
            <div class="quick-grid">
              <button type="button" class="btn btn--secondary btn--sm" id="exportBackupBtn">बैकअप शेयर/सेव</button>
              <label class="btn btn--secondary btn--sm" style="cursor:pointer;">
                बैकअप लोड करें
                <input type="file" id="importBackupFile" accept=".json,application/json" hidden />
              </label>
            </div>
          </div>
          <button type="button" class="btn btn--danger btn--sm btn--full" id="resetAllBtn">
            सभी प्रगति रीसेट करें
          </button>
        </section>
      </div>
    </div>
  `;

  container.querySelector('#clearAiHistoryBtn')?.addEventListener('click', () => {
    store.clearAiQuestionHistory();
    actions.toast('AI प्रश्न इतिहास रीसेट हो गया।');
    renderProgress(container, actions);
  });

  container.querySelector('#importJsonBtn')?.addEventListener('click', () => {
    const raw = container.querySelector('#importJsonArea').value.trim();
    const msg = container.querySelector('#importMsg');
    if (!raw) {
      msg.textContent = 'कृपया पहले JSON टेक्स्ट पेस्ट करें।';
      msg.style.color = 'var(--danger)';
      return;
    }
    try {
      const cleaned = validateQuestionImport(raw);
      const added = store.addCustomQuestions(cleaned);
      rebuildIndex();
      msg.textContent = `✓ ${added} नए प्रश्न सफलतापूर्वक जुड़ गए!`;
      msg.style.color = 'var(--success)';
      container.querySelector('#importJsonArea').value = '';
      actions.toast(`${added} कस्टम प्रश्न जोड़े गए।`);
      renderProgress(container, actions);
    } catch (err) {
      msg.textContent = `त्रुटि: ${err.message}`;
      msg.style.color = 'var(--danger)';
    }
  });

  container.querySelector('#clearCustomQBtn')?.addEventListener('click', () => {
    store.clearCustomQuestions();
    rebuildIndex();
    actions.toast('कस्टम प्रश्न हटा दिए गए।');
    renderProgress(container, actions);
  });

  container.querySelector('#exportBackupBtn')?.addEventListener('click', () => {
    const json = store.exportBackupJSON();
    triggerDownloadOrShare('bpsc-tre-keshav-backup.json', json);
    actions.toast('बैकअप तैयार किया गया।');
  });

  container.querySelector('#importBackupFile')?.addEventListener('change', (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      try {
        store.importBackupJSON(String(reader.result));
        rebuildIndex();
        actions.toast('बैकअप सफलतापूर्वक रिस्टोर हो गया!');
        renderProgress(container, actions);
      } catch (err) {
        actions.toast(`बैकअप त्रुटि: ${err.message}`);
      }
    };
    reader.readAsText(file);
  });

  container.querySelector('#resetAllBtn')?.addEventListener('click', () => {
    actions.openModal(`
      <div class="stack">
        <h2 class="section-title">क्या आप सभी प्रगति मिटाना चाहते हैं?</h2>
        <p class="secondary" style="font-size:0.86rem;">
          बुकमार्क, गलती कॉपी, मॉक इतिहास और सिलेबस टिक रीसेट हो जाएँगे। (आपका 1,986 प्रश्नों का बैंक, AI PDF संग्रह एवं AI दोहराव-रोधी इतिहास सुरक्षित रहेगा।)
        </p>
        <div class="quick-grid">
          <button type="button" class="btn btn--secondary" data-close-modal>रद्द करें</button>
          <button type="button" class="btn btn--danger" id="confirmResetBtn">हाँ, रीसेट करें</button>
        </div>
      </div>
    `, (modalEl) => {
      modalEl.querySelector('#confirmResetBtn')?.addEventListener('click', () => {
        store.resetAll();
        rebuildIndex();
        actions.closeModal();
        actions.toast('प्रगति रीसेट कर दी गई।');
        renderProgress(container, actions);
      });
    });
  });
}

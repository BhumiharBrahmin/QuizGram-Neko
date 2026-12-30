/**
 * मॉक टेस्ट सेंटर — AI नॉन-रिपीटिंग फुल मॉक टेस्ट (Gemini API) + ऑफलाइन मॉक टेस्ट पैक
 */

import { store } from '../store.js';
import { DEFAULT_GEMINI_MODEL } from '../data/meta.js';
import { getAllQuestions, escapeHtml, rebuildIndex } from '../data/repository.js';
import { hasApiKey } from '../services/gemini.js';
import { AI_MOCK_PRESETS, generateNonRepeatingAiMock } from '../services/ai-mock.js';
import { MIC_SVG, startVoiceInput, stopVoiceInput } from '../services/voice.js';

let aiPresetId = 'full150';
let aiOptionPattern = '4opt';
let aiDifficultyMix = 'balanced';
let aiCustomTopic = '';
let isGenerating = false;
let genAbortCtrl = null;
let genProgress = null;
let genError = '';
let partialOffer = null; // { questions, preset, rejectedDuplicates }
let micActive = false;

export function renderMock(container, actions) {
  const allQ = getAllQuestions();
  const { profile, activeSession, aiSettings, aiQuestionHistory } = store.state;
  const keyReady = hasApiKey();
  const activeModel = aiSettings.model || DEFAULT_GEMINI_MODEL;

  const cntHistory = allQ.filter((q) => q.subject === 'history').length;
  const cntPolity = allQ.filter((q) => q.subject === 'polity').length;
  const cntGs = allQ.filter((q) => q.subject === 'gs').length;
  const cntLang = allQ.filter((q) => q.group === 'language').length;
  const cntPyq = allQ.filter((q) => q.group === 'tre_pyq').length;
  const cntScert = allQ.filter((q) => q.group === 'scert').length;

  async function runAiMockGeneration() {
    if (!hasApiKey()) {
      actions.toast('पहले AI गुरु से अपनी Gemini API Key सेट करें।');
      actions.navigate('ai');
      return;
    }
    if (!navigator.onLine) {
      genError = 'नए AI प्रश्न बनाने के लिए इंटरनेट कनेक्शन आवश्यक है। ऑफलाइन होने पर नीचे के 1,986 प्रश्नों वाले मॉक दें।';
      renderMock(container, actions);
      return;
    }
    if (isGenerating) return;

    genError = '';
    partialOffer = null;
    isGenerating = true;
    genAbortCtrl = new AbortController();
    genProgress = {
      batchIndex: 1,
      totalBatches: AI_MOCK_PRESETS.find((p) => p.id === aiPresetId)?.plan.length || 1,
      collectedCount: 0,
      targetCount: AI_MOCK_PRESETS.find((p) => p.id === aiPresetId)?.totalCount || 30,
      rejectedDuplicates: 0,
      statusText: 'दोहराव-रोधी इंडेक्स तैयार हो रहा है...',
    };
    renderMock(container, actions);

    try {
      const result = await generateNonRepeatingAiMock({
        presetId: aiPresetId,
        optionPattern: aiOptionPattern,
        difficultyMix: aiDifficultyMix,
        customTopic: aiCustomTopic,
        model: activeModel,
        signal: genAbortCtrl.signal,
        onProgress: (info) => {
          genProgress = info;
          const statusEl = container.querySelector('#genStatusText');
          const barEl = container.querySelector('#genProgressBar');
          const metaEl = container.querySelector('#genMetaCounts');
          const pct = Math.min(100, Math.round((info.collectedCount / Math.max(1, info.targetCount)) * 100));
          if (statusEl) statusEl.textContent = info.statusText;
          if (barEl) barEl.style.width = `${pct}%`;
          if (metaEl) {
            metaEl.textContent = `${info.collectedCount}/${info.targetCount} नए प्रश्न तैयार • दोहराव रोके गए: ${info.rejectedDuplicates}`;
          }
        },
      });
      rebuildIndex();
      isGenerating = false;
      genAbortCtrl = null;
      genProgress = null;
      actions.toast(`✓ ${result.questions.length} बिल्कुल नए प्रश्न तैयार! (दोहराव रोके: ${result.stats.rejectedDuplicates})`);
      actions.startGeneratedMock(result);
    } catch (err) {
      isGenerating = false;
      genAbortCtrl = null;
      if (err.partialQuestions && err.partialQuestions.length > 0) {
        rebuildIndex();
        partialOffer = {
          questions: err.partialQuestions,
          preset: err.preset,
          rejectedDuplicates: err.rejectedDuplicates || 0,
        };
      }
      if (err.name === 'AbortError') {
        genError = 'निर्माण रोक दिया गया।';
      } else {
        genError = err.message || 'AI मॉक टेस्ट तैयार करने में त्रुटि हुई।';
      }
      renderMock(container, actions);
    }
  }

  container.innerHTML = `
    <div class="stack-lg view-enter">
      <div class="row-between wrap">
        <div>
          <h1 class="page-title">मॉक टेस्ट सेंटर</h1>
          <p class="page-lead">
            ${profile.examMode === 'tre4'
              ? 'सक्रिय नियम: TRE 4.0 (+1 सही, −1/3 गलत, −1/3 खाली, NA सुरक्षित 0 अंक)'
              : 'सक्रिय नियम: TRE 3.0 अभ्यास (+1 सही, कोई नेगेटिव मार्किंग नहीं)'}
          </p>
        </div>
        <span class="badge badge--accent num">AI इतिहास जाँच: ${aiQuestionHistory.length} अनूठे प्रश्न</span>
      </div>

      ${activeSession ? `
        <section class="card" style="border-color:var(--accent);background:var(--accent-soft);">
          <div class="row-between wrap">
            <div>
              <span class="badge badge--accent">चल रहा मॉक</span>
              <h2 class="section-title" style="margin-top:4px;">${escapeHtml(activeSession.title)}</h2>
              <p class="secondary" style="font-size:0.8rem;">${Object.keys(activeSession.answers || {}).length}/${activeSession.questionIds.length} चिह्नित</p>
            </div>
            <button type="button" class="btn btn--primary btn--sm" id="mockResumeBtn">जारी रखें →</button>
          </div>
        </section>
      ` : ''}

      <!-- ======== GEMINI AI NON-REPEATING FULL MOCK GENERATOR ======== -->
      <section class="ai-mock-hero stack">
        <div class="row-between wrap">
          <span class="badge" style="background:rgba(255,255,255,0.2);color:#fff;">✨ Gemini AI • हर बार 100% नए प्रश्न</span>
          <span class="badge num" style="background:rgba(255,255,255,0.16);color:#fff;">मॉडल: ${escapeHtml(activeModel)}</span>
        </div>
        <div>
          <h2 style="font-size:1.22rem;font-weight:800;line-height:1.3;">AI नॉन-रिपीटिंग फुल मॉक टेस्ट जनरेटर</h2>
          <p class="muted" style="font-size:0.84rem;margin-top:4px;line-height:1.55;">
            हर टेस्ट <strong>BPSC TRE 4.0</strong> मापदंड के अनुसार बिल्कुल नए प्रश्नों से बनता है। सभी <strong>${allQ.length.toLocaleString('en-IN')} पुस्तक प्रश्नों</strong> और पिछले <strong>${aiQuestionHistory.length} AI प्रश्नों</strong> से स्वतः दोहराव हटाया जाता है — तथा हर प्रश्न के साथ <strong>विस्तृत व्याख्या</strong> और अंत में <strong>गहरा विश्लेषण</strong> मिलता है।
          </p>
        </div>

        <div class="grid-cards-2" style="gap:10px;">
          <div class="field">
            <label for="aiMockPresetSel" style="color:#e2e8f0;">टेस्ट प्रकार (पैटर्न चुनें)</label>
            <select id="aiMockPresetSel" class="select" style="color:#1e293b;background:#fff;">
              ${AI_MOCK_PRESETS.map((p) => `
                <option value="${p.id}" ${aiPresetId === p.id ? 'selected' : ''}>${escapeHtml(p.title)}</option>
              `).join('')}
            </select>
          </div>

          <div class="field">
            <label for="aiMockOptSel" style="color:#e2e8f0;">विकल्प प्रारूप</label>
            <select id="aiMockOptSel" class="select" style="color:#1e293b;background:#fff;">
              <option value="4opt" ${aiOptionPattern === '4opt' ? 'selected' : ''}>आधुनिक TRE 4.0 (A–D + सुरक्षित स्किप E)</option>
              <option value="5opt" ${aiOptionPattern === '5opt' ? 'selected' : ''}>BPSC 5-विकल्प (A–E + अलग सुरक्षित स्किप)</option>
            </select>
          </div>

          <div class="field">
            <label for="aiMockDiffSel" style="color:#e2e8f0;">कठिनाई स्तर</label>
            <select id="aiMockDiffSel" class="select" style="color:#1e293b;background:#fff;">
              <option value="balanced" ${aiDifficultyMix === 'balanced' ? 'selected' : ''}>संतुलित (25% सरल • 50% मध्यम • 25% कठिन)</option>
              <option value="hard" ${aiDifficultyMix === 'hard' ? 'selected' : ''}>उच्च स्तरीय BPSC (कथन व मिलान विशेष)</option>
              <option value="easy" ${aiDifficultyMix === 'easy' ? 'selected' : ''}>नींव मज़बूत करें (सरल व मध्यम)</option>
            </select>
          </div>

          <div class="field">
            <label for="aiMockTopicInp" style="color:#e2e8f0;">विशेष फोकस टॉपिक (वैकल्पिक — बोलकर लिखें)</label>
            <div class="input-with-mic">
              <input id="aiMockTopicInp" class="input" type="text" style="color:#1e293b;background:#fff;" placeholder="उदा. गांधी युग, संविधान संशोधन..." value="${escapeHtml(aiCustomTopic)}" />
              <button type="button" class="mic-btn ${micActive ? 'listening' : ''}" id="aiMockMicBtn" title="बोलकर टॉपिक लिखें" aria-label="वॉइस इनपुट" style="background:#fff;color:#1e293b;">
                ${MIC_SVG}
              </button>
            </div>
          </div>
        </div>

        <div class="row wrap" style="gap:10px;">
          ${isGenerating ? `
            <button type="button" class="btn btn--danger" id="cancelAiGenBtn">रोकें (Cancel)</button>
          ` : `
            <button type="button" class="btn" id="startAiMockBtn" style="background:#fff;color:#0f172a;font-weight:800;flex:1;min-width:220px;">
              ✨ नया बिना-दोहराव AI मॉक तैयार करें →
            </button>
            ${!keyReady ? `<button type="button" class="btn btn--ghost-light btn--sm" id="mockSetupKeyBtn">API Key जोड़ें</button>` : ''}
          `}
        </div>
      </section>

      ${isGenerating && genProgress ? `
        <section class="gen-progress-box stack-sm">
          <div class="row-between wrap">
            <div class="row">
              <span class="spin-dot"></span>
              <strong id="genStatusText">${escapeHtml(genProgress.statusText)}</strong>
            </div>
            <span class="badge badge--accent num" id="genMetaCounts">
              ${genProgress.collectedCount}/${genProgress.targetCount} नए प्रश्न तैयार • दोहराव रोके गए: ${genProgress.rejectedDuplicates}
            </span>
          </div>
          <div class="progress-track" style="height:10px;">
            <div class="progress-fill" id="genProgressBar" style="width:${Math.min(100, Math.round((genProgress.collectedCount / Math.max(1, genProgress.targetCount)) * 100))}%"></div>
          </div>
          <p class="muted" style="font-size:0.78rem;">
            बड़े 150-प्रश्न टेस्ट को 8 सुरक्षित बैच में बनाया जाता है ताकि कोई प्रश्न अधूरा न रहे और व्याख्या विस्तृत आए। कृपया टैब खुला रखें।
          </p>
        </section>
      ` : ''}

      ${genError ? `
        <div class="notice-box" style="background:var(--danger-soft);border-color:var(--danger-border);color:var(--danger);">
          <span class="notice-box__icon">⚠</span>
          <div>${escapeHtml(genError)}</div>
        </div>
      ` : ''}

      ${partialOffer ? `
        <section class="card stack-sm" style="border-color:var(--success);background:var(--success-soft);">
          <div class="row-between wrap">
            <span class="badge badge--success">✓ ${partialOffer.questions.length} अनूठे प्रश्न तैयार हैं</span>
            <button type="button" class="btn btn--primary btn--sm" id="startPartialAiMockBtn">
              इन ${partialOffer.questions.length} प्रश्नों से टेस्ट शुरू करें →
            </button>
          </div>
        </section>
      ` : ''}

      <!-- ======== OFFLINE BUNDLED MOCK PACKS ======== -->
      <section class="stack-sm">
        <h2 class="section-title">ऑफलाइन तैयार मॉक पैक (1,986 प्रश्नों के बैंक से)</h2>
        <div class="grid-cards-3">
          <div class="card stack-sm">
            <div class="row-between wrap">
              <span class="badge badge--accent">पूर्ण परीक्षा पैटर्न</span>
              <span class="muted num" style="font-size:0.76rem;">150 Q • 150 मि.</span>
            </div>
            <h3 style="font-size:1rem;font-weight:700;">पूर्ण BPSC TRE 4.0 मॉक</h3>
            <p class="secondary" style="font-size:0.82rem;flex:1;">
              भाग I भाषा (30 Q) + भाग II GS (40 Q) + इतिहास (40 Q) + राजनीति विज्ञान (40 Q)।
            </p>
            <button type="button" class="btn btn--primary btn--sm btn--full" data-preset="full150">शुरू करें (150 Q)</button>
          </div>

          <div class="card stack-sm">
            <div class="row-between wrap">
              <span class="badge badge--amber">मेरिट पैक</span>
              <span class="muted num" style="font-size:0.76rem;">120 Q • 120 मि.</span>
            </div>
            <h3 style="font-size:1rem;font-weight:700;">TGT मुख्य मॉक</h3>
            <p class="secondary" style="font-size:0.82rem;flex:1;">40 GS + 40 इतिहास + 40 राजनीति विज्ञान • शुद्ध मेरिट स्कोर।</p>
            <button type="button" class="btn btn--secondary btn--sm btn--full" data-preset="merit120">शुरू करें (120 Q)</button>
          </div>

          <div class="card stack-sm">
            <div class="row-between wrap">
              <span class="badge badge--info">पिछले प्रश्न</span>
              <span class="muted num" style="font-size:0.76rem;">80 Q • 80 मि.</span>
            </div>
            <h3 style="font-size:1rem;font-weight:700;">TRE 1–3 PYQ मॉक</h3>
            <p class="secondary" style="font-size:0.82rem;flex:1;">${cntPyq} असली हल पेपरों से मिश्रित 5-विकल्प अभ्यास।</p>
            <button type="button" class="btn btn--secondary btn--sm btn--full" data-preset="pyq80">शुरू करें (80 Q)</button>
          </div>
        </div>
      </section>

      <!-- Custom Offline Mock Builder -->
      <section class="card stack">
        <div class="row-between wrap">
          <h2 class="section-title">कस्टम ऑफलाइन मॉक टेस्ट बनाएँ</h2>
          <span class="badge">इंटरनेट आवश्यक नहीं</span>
        </div>

        <div class="grid-cards-3" style="gap:12px;">
          <div class="field">
            <label for="mockSourceSelect">विषय / स्रोत चुनें</label>
            <select id="mockSourceSelect" class="select">
              <option value="all_sst">मिश्रित TGT (इतिहास + राजनीति + GS)</option>
              <option value="history">केवल इतिहास (${cntHistory} प्रश्न)</option>
              <option value="polity">केवल राजनीति विज्ञान (${cntPolity} प्रश्न)</option>
              <option value="gs">केवल सामान्य अध्ययन (${cntGs} प्रश्न)</option>
              <option value="scert">केवल SCERT कक्षा 9–10 (${cntScert} प्रश्न)</option>
              <option value="tre_pyq">केवल TRE 1–3 सॉल्व्ड पेपर (${cntPyq} प्रश्न)</option>
              <option value="language">भाग I भाषा: Eng + हिंदी (${cntLang} प्रश्न)</option>
            </select>
          </div>

          <div class="field">
            <label for="mockCountSelect">प्रश्नों की संख्या</label>
            <select id="mockCountSelect" class="select">
              <option value="20">20 प्रश्न</option>
              <option value="30">30 प्रश्न</option>
              <option value="40" selected>40 प्रश्न</option>
              <option value="60">60 प्रश्न</option>
              <option value="80">80 प्रश्न</option>
              <option value="120">120 प्रश्न</option>
            </select>
          </div>

          <div class="field">
            <label for="mockTimeSelect">समय सीमा</label>
            <select id="mockTimeSelect" class="select">
              <option value="20">20 मिनट</option>
              <option value="30">30 मिनट</option>
              <option value="40" selected>40 मिनट</option>
              <option value="60">60 मिनट</option>
              <option value="80">80 मिनट</option>
              <option value="120">120 मिनट</option>
            </select>
          </div>
        </div>

        <button type="button" class="btn btn--primary" id="startCustomMockBtn" style="align-self:flex-start;">
          कस्टम ऑफलाइन मॉक शुरू करें →
        </button>
      </section>
    </div>
  `;

  container.querySelector('#mockResumeBtn')?.addEventListener('click', () => actions.resumeActiveSession());
  container.querySelector('#mockSetupKeyBtn')?.addEventListener('click', () => actions.navigate('ai'));

  container.querySelector('#aiMockPresetSel')?.addEventListener('change', (e) => { aiPresetId = e.target.value; });
  container.querySelector('#aiMockOptSel')?.addEventListener('change', (e) => { aiOptionPattern = e.target.value; });
  container.querySelector('#aiMockDiffSel')?.addEventListener('change', (e) => { aiDifficultyMix = e.target.value; });
  container.querySelector('#aiMockTopicInp')?.addEventListener('input', (e) => { aiCustomTopic = e.target.value; });

  container.querySelector('#aiMockMicBtn')?.addEventListener('click', () => {
    if (micActive) {
      stopVoiceInput();
      micActive = false;
      renderMock(container, actions);
      return;
    }
    startVoiceInput({
      lang: 'hi-IN',
      prompt: 'मॉक टेस्ट का टॉपिक बोलें...',
      onStart: () => {
        micActive = true;
        container.querySelector('#aiMockMicBtn')?.classList.add('listening');
      },
      onInterim: (txt) => {
        const inp = container.querySelector('#aiMockTopicInp');
        if (inp) inp.value = txt;
      },
      onResult: (txt) => {
        aiCustomTopic = txt;
        const inp = container.querySelector('#aiMockTopicInp');
        if (inp) inp.value = txt;
        actions.toast(`टॉपिक जोड़ा गया: ${txt}`);
      },
      onError: (msg) => actions.toast(msg),
      onEnd: () => {
        micActive = false;
        container.querySelector('#aiMockMicBtn')?.classList.remove('listening');
      },
    });
  });

  container.querySelector('#startAiMockBtn')?.addEventListener('click', runAiMockGeneration);
  container.querySelector('#cancelAiGenBtn')?.addEventListener('click', () => {
    genAbortCtrl?.abort();
  });
  container.querySelector('#startPartialAiMockBtn')?.addEventListener('click', () => {
    if (!partialOffer) return;
    const { questions, preset, rejectedDuplicates } = partialOffer;
    partialOffer = null;
    actions.startGeneratedMock({
      title: `${preset?.short || 'AI'} आंशिक टेस्ट (${questions.length} Q)`,
      questions,
      durationMinutes: Math.max(10, questions.length),
      stats: {
        isAiMock: true,
        total: questions.length,
        rejectedDuplicates,
        optionPattern: aiOptionPattern,
        model: activeModel,
      },
    });
  });

  container.querySelectorAll('[data-preset]').forEach((btn) => {
    btn.addEventListener('click', () => actions.startPresetMock(btn.dataset.preset));
  });

  const countSel = container.querySelector('#mockCountSelect');
  const timeSel = container.querySelector('#mockTimeSelect');
  countSel?.addEventListener('change', () => {
    timeSel.value = countSel.value;
  });

  container.querySelector('#startCustomMockBtn')?.addEventListener('click', () => {
    const source = container.querySelector('#mockSourceSelect').value;
    const count = Number(countSel.value) || 40;
    const minutes = Number(timeSel.value) || 40;
    actions.startCustomMock(source, count, minutes);
  });
}

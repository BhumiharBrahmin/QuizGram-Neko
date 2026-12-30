/**
 * AI गुरु (Google Gemini API) — वॉइस सर्च (बोलकर पूछें) + सुनकर पढ़ें (TTS) + अलग AI PDF संग्रह
 *  1) चैट व प्रश्न (लाइव Gemini + वॉइस इनपुट + वेब सर्च + 1-टैप MCQ मेकर + PDF में सेव)
 *  2) PDF बनाएँ (टॉपिक बोलकर या लिखकर → अलग "AI PDF संग्रह" में जमा!)
 *  3) AI PDF संग्रह (23 मुख्य नोट्स से बिल्कुल अलग लाइब्रेरी!)
 */

import { store } from '../store.js';
import { GEMINI_MODELS, DEFAULT_GEMINI_MODEL, APP_META } from '../data/meta.js';
import { escapeHtml, rebuildIndex } from '../data/repository.js';
import { validateQuestionImport } from '../scoring.js';
import {
  getApiKey,
  saveApiKey,
  hasApiKey,
  callGemini,
  listAvailableGeminiModels,
  buildPdfNotePrompt,
  buildJsonMcqPrompt,
  extractJsonArrayFromText,
} from '../services/gemini.js';
import {
  formatRichText,
  createAiPdfRecord,
  openAiPdfRecord,
  shareAiPdfRecord,
  saveAiPdfToDownloads,
  isNativePdfSupported,
} from '../services/pdf-export.js';
import { MIC_SVG, startVoiceInput, stopVoiceInput, toggleSpeak, stopSpeaking } from '../services/voice.js';

let aiTab = 'chat'; // 'chat' | 'make_pdf' | 'library'
let pendingPrompt = '';
let autoSendPending = false;
let isLoading = false;
let lastError = '';
let lastGeneratedPdf = null;
let pdfTopicDraft = '';
let pdfStyleDraft = 'detailed';
let voiceLang = 'hi-IN'; // 'hi-IN' | 'en-IN'
let micListening = false;
let autoSendVoice = true;

export function setAiTab(tab) {
  aiTab = tab;
}

export function queueAiQuestion(promptText, autoSend = false) {
  aiTab = 'chat';
  pendingPrompt = promptText;
  autoSendPending = autoSend;
}

export function queuePdfTopic(topicText, style = 'detailed') {
  aiTab = 'make_pdf';
  pdfTopicDraft = topicText;
  pdfStyleDraft = style;
}

function getAllModelOptions() {
  const customSaved = store.state.aiSettings.savedModels || [];
  const baseIds = new Set(GEMINI_MODELS.map((m) => m.id));
  const out = [...GEMINI_MODELS];
  for (const id of customSaved) {
    if (!baseIds.has(id)) {
      out.push({ id, label: id, short: id });
    }
  }
  const active = store.state.aiSettings.model;
  if (active && !out.some((m) => m.id === active)) {
    out.unshift({ id: active, label: `${active} (कस्टम)`, short: active });
  }
  return out;
}

function openApiSettingsModal(actions, onDone) {
  const curKey = getApiKey();
  const curModel = store.state.aiSettings.model || DEFAULT_GEMINI_MODEL;
  const curSearch = Boolean(store.state.aiSettings.useSearch);
  const models = getAllModelOptions();

  actions.openModal(`
    <div class="stack">
      <div class="row-between">
        <h2 class="section-title">Google Gemini AI सेटिंग्स</h2>
        <button type="button" class="icon-btn" data-close-modal aria-label="बंद करें">✕</button>
      </div>

      <div class="info-box" style="font-size:0.82rem;">
        आपकी API Key केवल आपके फ़ोन/टैबलेट में सुरक्षित रहती है और सीधे Google के सर्वर (<code>generativelanguage.googleapis.com</code>) से जुड़ती है।
        <br/><a href="https://aistudio.google.com/apikey" target="_blank" rel="noopener" style="color:var(--accent-text);font-weight:700;text-decoration:underline;">Google AI Studio से मुफ़्त API Key प्राप्त करें →</a>
      </div>

      <div class="field">
        <label for="aiKeyInput">Gemini API Key</label>
        <input id="aiKeyInput" class="input" type="password" placeholder="AIza..." value="${escapeHtml(curKey)}" autocomplete="off" />
      </div>

      <div class="field">
        <label for="aiModelSelect">Gemini मॉडल (नवीनतम अनुशंसित)</label>
        <select id="aiModelSelect" class="select">
          ${models.map((m) => `<option value="${escapeHtml(m.id)}" ${m.id === curModel ? 'selected' : ''}>${escapeHtml(m.label)}</option>`).join('')}
        </select>
      </div>

      <div class="quick-grid">
        <button type="button" class="btn btn--secondary btn--sm" id="refreshModelsBtn">मॉडल रिफ्रेश करें</button>
        <button type="button" class="btn btn--secondary btn--sm" id="toggleKeyVisBtn">Key दिखाएँ</button>
      </div>

      <div class="field">
        <label for="aiCustomModelInput">या कस्टम मॉडल ID लिखें (वैकल्पिक)</label>
        <input id="aiCustomModelInput" class="input" type="text" placeholder="उदा. gemini-4-hydrogen" value="" />
      </div>

      <label class="checklist-item" style="border:none;padding:4px 0;">
        <input type="checkbox" id="aiSearchChk" ${curSearch ? 'checked' : ''} />
        <span style="font-size:0.86rem;"><strong>Google वेब सर्च ग्राउंडिंग</strong> चालू रखें (ताज़ा करेंट अफेयर्स और सत्यापित स्रोत लिंक के लिए)</span>
      </label>

      <p id="aiModalMsg" class="muted" style="font-size:0.78rem;"></p>

      <div class="quick-grid">
        <button type="button" class="btn btn--danger btn--sm" id="clearApiKeyBtn" ${curKey ? '' : 'disabled'}>Key हटाएँ</button>
        <button type="button" class="btn btn--primary btn--sm" id="saveAiCfgBtn">सेव करें ✓</button>
      </div>
    </div>
  `, (modalEl) => {
    const keyInp = modalEl.querySelector('#aiKeyInput');
    const modelSel = modalEl.querySelector('#aiModelSelect');
    const customInp = modalEl.querySelector('#aiCustomModelInput');
    const searchChk = modalEl.querySelector('#aiSearchChk');
    const msg = modalEl.querySelector('#aiModalMsg');

    modalEl.querySelector('#toggleKeyVisBtn')?.addEventListener('click', (e) => {
      const show = keyInp.type === 'password';
      keyInp.type = show ? 'text' : 'password';
      e.target.textContent = show ? 'Key छिपाएँ' : 'Key दिखाएँ';
    });

    modalEl.querySelector('#refreshModelsBtn')?.addEventListener('click', async () => {
      const k = keyInp.value.trim();
      msg.textContent = 'Google से उपलब्ध नवीनतम मॉडल लाए जा रहे हैं...';
      msg.style.color = 'var(--text-secondary)';
      try {
        const fetched = await listAvailableGeminiModels(k);
        if (fetched.length === 0) throw new Error('कोई टेक्स्ट मॉडल नहीं मिला।');
        store.updateAiSettings({ savedModels: fetched });
        modelSel.innerHTML = fetched.map((id) => `<option value="${escapeHtml(id)}" ${id === modelSel.value ? 'selected' : ''}>${escapeHtml(id)}</option>`).join('');
        msg.textContent = `✓ ${fetched.length} लाइव मॉडल लोड हुए! नवीनतम: ${fetched[0]}`;
        msg.style.color = 'var(--success)';
      } catch (err) {
        msg.textContent = `त्रुटि: ${err.message}`;
        msg.style.color = 'var(--danger)';
      }
    });

    modalEl.querySelector('#clearApiKeyBtn')?.addEventListener('click', () => {
      saveApiKey('');
      actions.toast('API Key हटा दी गई।');
      actions.closeModal();
      if (onDone) onDone();
    });

    modalEl.querySelector('#saveAiCfgBtn')?.addEventListener('click', () => {
      saveApiKey(keyInp.value.trim());
      const chosen = customInp.value.trim() || modelSel.value || DEFAULT_GEMINI_MODEL;
      store.updateAiSettings({ model: chosen, useSearch: searchChk.checked });
      actions.toast(`Gemini सेटिंग्स सेव हुईं (${chosen})`);
      actions.closeModal();
      if (onDone) onDone();
    });
  });
}

function renderSourcesHtml(sources) {
  if (!Array.isArray(sources) || sources.length === 0) return '';
  return `
    <div class="ai-sources">
      <span class="muted" style="font-size:0.72rem;font-weight:700;">वेब स्रोत:</span>
      <div class="row wrap" style="margin-top:4px;gap:6px;">
        ${sources.slice(0, 5).map((s) => `
          <a class="badge badge--info" style="text-decoration:none;max-width:100%;overflow:hidden;text-overflow:ellipsis;" href="${escapeHtml(s.uri)}" target="_blank" rel="noopener">
            ↗ ${escapeHtml(String(s.title).slice(0, 32))}
          </a>
        `).join('')}
      </div>
    </div>
  `;
}

export function renderAi(container, actions) {
  const { aiSettings, aiChat, aiPdfs } = store.state;
  const keyReady = hasApiKey();
  const isOnline = navigator.onLine;
  const activeModel = aiSettings.model || DEFAULT_GEMINI_MODEL;

  async function sendChatPrompt(textOverride = '') {
    const inp = container.querySelector('#aiPromptInput');
    const q = (textOverride || inp?.value || '').trim();
    if (!q || isLoading) return;
    if (!hasApiKey()) {
      openApiSettingsModal(actions, () => renderAi(container, actions));
      return;
    }

    stopSpeaking();
    lastError = '';
    pendingPrompt = '';
    store.addAiChatMessage({ role: 'user', text: q });
    isLoading = true;
    renderAi(container, actions);

    try {
      const history = store.state.aiChat.slice(-9, -1);
      const res = await callGemini({
        prompt: q,
        history,
        model: aiSettings.model || DEFAULT_GEMINI_MODEL,
        useSearch: Boolean(aiSettings.useSearch),
      });
      store.addAiChatMessage({
        role: 'model',
        text: res.text,
        sources: res.sources,
        model: res.model,
      });
    } catch (err) {
      lastError = err.message;
    } finally {
      isLoading = false;
      renderAi(container, actions);
      const scroller = container.querySelector('#aiChatScroll');
      if (scroller) scroller.scrollTop = scroller.scrollHeight;
    }
  }

  async function generateMcqsFromTopic() {
    const topicInp = container.querySelector('#aiPromptInput');
    const topic = (topicInp?.value || '').trim() || 'भारत छोड़ो आंदोलन एवं बिहार';
    if (!hasApiKey()) {
      openApiSettingsModal(actions, () => renderAi(container, actions));
      return;
    }
    if (isLoading) return;
    lastError = '';
    isLoading = true;
    renderAi(container, actions);

    try {
      const res = await callGemini({
        prompt: buildJsonMcqPrompt(topic, 5),
        model: aiSettings.model || DEFAULT_GEMINI_MODEL,
        useSearch: false,
        responseMimeType: 'application/json',
        temperature: 0.35,
      });
      const jsonStr = extractJsonArrayFromText(res.text);
      const cleaned = validateQuestionImport(jsonStr).map((q) => ({
        ...q,
        chapter: `AI सेट: ${topic.slice(0, 32)}`,
      }));
      const added = store.addCustomQuestions(cleaned);
      rebuildIndex();
      store.addAiChatMessage({
        role: 'model',
        text: `✓ विषय **"${topic}"** पर **${added} नए BPSC TRE 4.0 MCQs** विस्तृत व्याख्या सहित तैयार करके क्विज़ बैंक में जोड़े गए हैं!`,
        model: res.model,
      });
      actions.toast(`${added} AI प्रश्न क्विज़ में जोड़े गए!`);
      actions.startCustomQuiz(`AI सेट: ${topic}`, cleaned, 'practice');
    } catch (err) {
      lastError = `MCQ निर्माण त्रुटि: ${err.message}`;
    } finally {
      isLoading = false;
      renderAi(container, actions);
    }
  }

  async function generateTopicPdf() {
    const topic = (container.querySelector('#pdfTopicInput')?.value || pdfTopicDraft).trim();
    const style = container.querySelector('#pdfStyleSelect')?.value || pdfStyleDraft;
    const useSearch = Boolean(container.querySelector('#pdfSearchChk')?.checked);

    if (!topic) {
      actions.toast('कृपया पहले टॉपिक का नाम लिखें या माइक से बोलें।');
      return;
    }
    if (!hasApiKey()) {
      openApiSettingsModal(actions, () => renderAi(container, actions));
      return;
    }
    if (isLoading) return;

    pdfTopicDraft = topic;
    pdfStyleDraft = style;
    lastError = '';
    lastGeneratedPdf = null;
    isLoading = true;
    renderAi(container, actions);

    const styleLabels = {
      detailed: 'विस्तृत नोट्स + 10 MCQ',
      quick: 'त्वरित रिवीज़न सार',
      mcq20: '20 BPSC 5-विकल्प MCQ',
    };

    try {
      const res = await callGemini({
        prompt: buildPdfNotePrompt(topic, style),
        model: aiSettings.model || DEFAULT_GEMINI_MODEL,
        useSearch,
        maxOutputTokens: 6144,
        temperature: 0.35,
      });

      const rec = createAiPdfRecord({
        topic,
        title: topic,
        style,
        styleLabel: styleLabels[style] || 'AI नोट्स',
        model: res.model,
        content: res.text,
        sources: res.sources,
      });
      store.addAiPdf(rec);
      lastGeneratedPdf = rec;
      pdfTopicDraft = '';
      actions.toast(rec.savedNatively ? 'असली PDF आपके "AI PDF संग्रह" में सेव हो गया!' : 'नोट्स "AI PDF संग्रह" में सेव हो गए!');
    } catch (err) {
      lastError = err.message;
    } finally {
      isLoading = false;
      renderAi(container, actions);
    }
  }

  function saveMessageAsPdf(msg) {
    const firstLine = String(msg.text || '').split('\n')[0].replace(/[#*`]/g, '').trim();
    const title = firstLine.slice(0, 48) || 'Gemini AI उत्तर नोट्स';
    const rec = createAiPdfRecord({
      topic: title,
      title,
      style: 'chat',
      styleLabel: 'AI चैट नोट्स',
      model: msg.model || activeModel,
      content: msg.text,
      sources: msg.sources || [],
    });
    store.addAiPdf(rec);
    actions.toast('अलग "AI PDF संग्रह" सेक्शन में PDF सेव हो गया!');
    renderAi(container, actions);
  }

  function renderChatTab() {
    const quickPrompts = [
      'चंपारण और खेड़ा सत्याग्रह में अंतर',
      '1857 की क्रांति और बिहार के प्रमुख तथ्य',
      'मौलिक अधिकार (अनु. 12–35) याद करने की ट्रिक',
      'आज के ताज़ा बिहार करेंट अफेयर्स बताइए',
      'फ्रांसीसी क्रांति बनाम रूसी क्रांति',
    ];

    return `
      <div class="stack-sm">
        ${!keyReady ? `
          <div class="notice-box">
            <span class="notice-box__icon">🔑</span>
            <div style="flex:1;">
              <strong>Gemini AI कनेक्ट करने के लिए अपनी API Key जोड़ें</strong><br/>
              <span style="font-size:0.8rem;">Google AI Studio से मुफ़्त Key लेकर सेट करें — वॉइस सर्च, AI मॉक टेस्ट और टॉपिक-PDF तुरंत चालू हो जाएँगे।</span>
              <div style="margin-top:8px;">
                <button type="button" class="btn btn--primary btn--sm" id="setupApiKeyBannerBtn">API Key सेट करें →</button>
              </div>
            </div>
          </div>
        ` : ''}

        <!-- Quick Status Row -->
        <div class="card card--flat row-between wrap" style="padding:10px 12px;">
          <div class="row wrap" style="gap:6px;">
            <span class="badge ${isOnline ? 'badge--success' : 'badge--danger'}">${isOnline ? '● ऑनलाइन' : '○ ऑफलाइन'}</span>
            <span class="badge badge--accent num">${escapeHtml(activeModel)}</span>
            <label class="row" style="font-size:0.78rem;gap:4px;cursor:pointer;">
              <input type="checkbox" id="quickSearchToggle" ${aiSettings.useSearch ? 'checked' : ''} />
              वेब सर्च
            </label>
            <button type="button" class="badge badge--info" id="toggleVoiceLangBtn" title="वॉइस भाषा बदलें">
              🎤 ${voiceLang === 'hi-IN' ? 'हिंदी' : 'English'}
            </button>
          </div>
          <div class="row">
            <button type="button" class="btn btn--secondary btn--sm" id="openAiCfgBtn">AI सेटिंग्स</button>
            ${aiChat.length > 0 ? `<button type="button" class="btn btn--danger btn--sm" id="clearAiChatBtn">साफ़</button>` : ''}
          </div>
        </div>

        <!-- Prompt Chips -->
        <div class="chips">
          ${quickPrompts.map((p) => `
            <button type="button" class="chip" data-qp="${escapeHtml(p)}">${escapeHtml(p)}</button>
          `).join('')}
        </div>

        <!-- Chat Messages -->
        <div class="ai-chat-box" id="aiChatScroll">
          ${aiChat.length === 0 ? `
            <div class="empty-state" style="padding:30px 12px;">
              <div class="empty-state__icon">🎙️</div>
              <p style="font-weight:700;">बोलकर या लिखकर सीधे Google Gemini से पूछें!</p>
              <p class="muted" style="font-size:0.84rem;max-width:540px;">माइक 🎤 बटन दबाकर हिंदी या English में प्रश्न पूछें, 🔊 सुनें बटन से उत्तर सुनें, या किसी भी उत्तर को 1 टैप में <strong>AI PDF संग्रह</strong> में सेव करें।</p>
            </div>
          ` : aiChat.map((m) => `
            <div class="ai-msg ${m.role === 'user' ? 'ai-msg--user' : 'ai-msg--model'}">
              ${m.role === 'user'
                ? `<p style="white-space:pre-wrap;font-size:0.92rem;">${escapeHtml(m.text)}</p>`
                : `
                  <div class="row-between wrap" style="margin-bottom:4px;">
                    <span class="badge badge--accent" style="font-size:0.7rem;">Gemini • ${escapeHtml(m.model || activeModel)}</span>
                    <button type="button" class="tts-btn" data-speak-msg="${escapeHtml(m.id)}">🔊 सुनें</button>
                  </div>
                  <div class="ai-rich">${formatRichText(m.text)}</div>
                  ${renderSourcesHtml(m.sources)}
                  <div class="row wrap" style="margin-top:8px;gap:6px;">
                    <button type="button" class="btn btn--secondary btn--sm" data-copy-msg="${escapeHtml(m.id)}">कॉपी</button>
                    <button type="button" class="btn btn--outline btn--sm" data-pdf-msg="${escapeHtml(m.id)}">PDF में सेव करें</button>
                  </div>
                `}
            </div>
          `).join('')}
          ${isLoading ? `<div class="ai-msg ai-msg--model"><p class="muted">✨ Gemini सोच रहा है और उत्तर तैयार कर रहा है...</p></div>` : ''}
        </div>

        ${lastError ? `<div class="notice-box" style="background:var(--danger-soft);border-color:var(--danger-border);color:var(--danger);">${escapeHtml(lastError)}</div>` : ''}

        <!-- Composer with Voice Search Mic -->
        <div class="card stack-sm" style="padding:12px;">
          <div class="input-with-mic">
            <textarea id="aiPromptInput" class="input" rows="2" style="min-height:60px;resize:vertical;" placeholder="बोलकर (माइक दबाएँ) या लिखकर प्रश्न पूछें...">${escapeHtml(pendingPrompt)}</textarea>
            <button type="button" class="mic-btn ${micListening ? 'listening' : ''}" id="aiVoiceMicBtn" title="वॉइस सर्च — बोलकर पूछें" aria-label="माइक्रोफ़ोन से प्रश्न पूछें" style="height:auto;">
              ${MIC_SVG}
            </button>
          </div>
          <div class="row-between wrap" style="gap:8px;">
            <label class="row muted" style="font-size:0.76rem;gap:5px;cursor:pointer;">
              <input type="checkbox" id="autoSendVoiceChk" ${autoSendVoice ? 'checked' : ''} />
              बोलते ही अपने-आप भेजें
            </label>
            <div class="row" style="gap:8px;flex:1;justify-content:flex-end;">
              <button type="button" class="btn btn--outline btn--sm" id="aiMakeMcqBtn" ${isLoading ? 'disabled' : ''}>5 नए MCQ बनाएँ</button>
              <button type="button" class="btn btn--primary btn--sm" id="aiSendBtn" ${isLoading ? 'disabled' : ''}>${isLoading ? 'भेज रहे हैं...' : 'Gemini से पूछें →'}</button>
            </div>
          </div>
        </div>
      </div>
    `;
  }

  function renderMakePdfTab() {
    return `
      <div class="stack-sm">
        <div class="info-box" style="font-size:0.84rem;">
          <strong>अलग टॉपिक → PDF जनरेटर:</strong> यहाँ बोलकर या लिखकर किसी भी विषय का नाम दें। Gemini AI उस पर पूरा नोट्स बनाकर एक <strong>अलग सेक्शन ("AI PDF संग्रह")</strong> में असली <strong>PDF फ़ाइल</strong> के रूप में जमा कर देगा — आपके 23 मुख्य नोट्स इससे बिल्कुल अलग रहेंगे।
        </div>

        ${!keyReady ? `
          <button type="button" class="btn btn--primary btn--full" id="setupApiKeyBannerBtn">पहले Gemini API Key सेट करें →</button>
        ` : ''}

        <div class="card stack">
          <div class="field">
            <label for="pdfTopicInput">किस टॉपिक पर PDF बनाना है? (माइक से बोलें या लिखें)</label>
            <div class="input-with-mic">
              <input id="pdfTopicInput" class="input" type="text" placeholder="उदा. भारत छोड़ो आंदोलन और बिहार की भूमिका" value="${escapeHtml(pdfTopicDraft)}" />
              <button type="button" class="mic-btn ${micListening ? 'listening' : ''}" id="pdfTopicMicBtn" title="बोलकर टॉपिक बताएँ" aria-label="PDF टॉपिक बोलें">
                ${MIC_SVG}
              </button>
            </div>
          </div>

          <div class="grid-cards-2" style="gap:12px;">
            <div class="field">
              <label for="pdfStyleSelect">PDF का प्रारूप चुनें</label>
              <select id="pdfStyleSelect" class="select">
                <option value="detailed" ${pdfStyleDraft === 'detailed' ? 'selected' : ''}>विस्तृत नोट्स + 10 MCQ (अध्याय शैली)</option>
                <option value="quick" ${pdfStyleDraft === 'quick' ? 'selected' : ''}>त्वरित रिवीज़न सार + ट्रिक्स</option>
                <option value="mcq20" ${pdfStyleDraft === 'mcq20' ? 'selected' : ''}>20 BPSC 5-विकल्प (A–E) MCQ सेट</option>
              </select>
            </div>

            <div class="field" style="justify-content:flex-end;">
              <label class="checklist-item" style="border:1px solid var(--border-subtle);border-radius:10px;padding:10px 12px;">
                <input type="checkbox" id="pdfSearchChk" ${aiSettings.useSearch ? 'checked' : ''} />
                <span style="font-size:0.84rem;">Google वेब सर्च शामिल करें</span>
              </label>
            </div>
          </div>

          <button type="button" class="btn btn--primary btn--full" id="generatePdfBtn" ${isLoading ? 'disabled' : ''}>
            ${isLoading ? '⏳ Gemini से नोट्स व PDF तैयार हो रहा है...' : '✨ PDF तैयार करके संग्रह में जमा करें'}
          </button>

          ${lastError ? `<div class="notice-box" style="background:var(--danger-soft);border-color:var(--danger-border);color:var(--danger);">${escapeHtml(lastError)}</div>` : ''}
        </div>

        ${lastGeneratedPdf ? `
          <div class="card stack-sm" style="border-color:var(--success);background:var(--success-soft);">
            <div class="row-between wrap">
              <span class="badge badge--success">✓ PDF तैयार व अलग संग्रह में सेव</span>
              <span class="muted num" style="font-size:0.74rem;">${lastGeneratedPdf.sizeBytes ? `${Math.round(lastGeneratedPdf.sizeBytes / 1024)} KB` : 'वेब PDF'}</span>
            </div>
            <h3 style="font-size:0.98rem;font-weight:700;">${escapeHtml(lastGeneratedPdf.title)}</h3>
            <div class="quick-grid">
              <button type="button" class="btn btn--primary btn--sm" id="openNewPdfBtn">PDF पढ़ें →</button>
              <button type="button" class="btn btn--secondary btn--sm" id="goLibraryBtn">संग्रह देखें (${aiPdfs.length})</button>
            </div>
          </div>
        ` : ''}

        <p class="muted" style="font-size:0.76rem;text-align:center;">
          ${isNativePdfSupported() ? 'Android बिल्ट-इन PdfDocument इंजन सक्रिय (फुटर: ' + escapeHtml(APP_META.creatorCredit) + ')' : 'ब्राउज़र मोड: संग्रह में सेव होगा एवं A4 Print-to-PDF उपलब्ध रहेगा।'}
        </p>
      </div>
    `;
  }

  function renderLibraryTab() {
    return `
      <div class="stack-sm">
        <div class="info-box" style="font-size:0.84rem;">
          <strong>अलग AI PDF संग्रह (${aiPdfs.length}):</strong> यहाँ <strong>केवल</strong> वे PDF जमा होते हैं जो आपने Gemini AI से बनाए हैं (नोट्स, कमज़ोर विषय गाइड, एवं टेस्ट विश्लेषण रिपोर्ट)। आपके मुख्य 23 पुस्तक/अध्याय PDF अलग से <em>रिवीज़न → PDF नोट्स</em> में सुरक्षित हैं।
        </div>

        ${aiPdfs.length === 0 ? `
          <div class="empty-state">
            <div class="empty-state__icon">📄</div>
            <p style="font-weight:700;">अभी कोई AI PDF नहीं बना है</p>
            <p class="muted" style="font-size:0.82rem;">"PDF बनाएँ" टैब में बोलकर या लिखकर टॉपिक दें — वह सीधे यहाँ PDF बनकर जमा हो जाएगा।</p>
            <button type="button" class="btn btn--primary btn--sm" id="jumpToMakePdfBtn">पहला AI PDF बनाएँ →</button>
          </div>
        ` : `
          <div class="grid-cards-2">
            ${aiPdfs.map((rec) => `
              <div class="card stack-sm">
                <div class="row-between wrap">
                  <span class="badge badge--accent">${escapeHtml(rec.styleLabel || 'AI PDF')}</span>
                  <span class="muted num" style="font-size:0.74rem;">
                    ${rec.sizeBytes ? `${Math.round(rec.sizeBytes / 1024)} KB • ` : ''}${new Date(rec.createdAt).toLocaleDateString('hi-IN')}
                  </span>
                </div>
                <h2 style="font-size:0.96rem;font-weight:700;line-height:1.4;flex:1;">${escapeHtml(rec.title)}</h2>
                <p class="muted" style="font-size:0.74rem;">मॉडल: ${escapeHtml(rec.model || 'Gemini')} • ${escapeHtml(APP_META.creatorCredit)}</p>
                <div class="row wrap" style="gap:6px;">
                  <button type="button" class="btn btn--primary btn--sm" data-open-aipdf="${escapeHtml(rec.id)}">PDF पढ़ें →</button>
                  <button type="button" class="btn btn--secondary btn--sm" data-share-aipdf="${escapeHtml(rec.id)}">शेयर</button>
                  <button type="button" class="btn btn--secondary btn--sm" data-dl-aipdf="${escapeHtml(rec.id)}">सेव</button>
                  <button type="button" class="btn btn--danger btn--sm" data-del-aipdf="${escapeHtml(rec.id)}">हटाएँ</button>
                </div>
              </div>
            `).join('')}
          </div>
        `}
      </div>
    `;
  }

  let bodyHtml = '';
  if (aiTab === 'chat') bodyHtml = renderChatTab();
  else if (aiTab === 'make_pdf') bodyHtml = renderMakePdfTab();
  else bodyHtml = renderLibraryTab();

  container.innerHTML = `
    <div class="stack view-enter">
      <div class="row-between wrap">
        <div>
          <h1 class="page-title">AI गुरु (Gemini + वॉइस सर्च)</h1>
          <p class="page-lead">बोलकर प्रश्न पूछें, उत्तर सुनें, वेब सर्च करें और अलग टॉपिक-PDF संग्रह बनाएँ।</p>
        </div>
        <div class="row">
          <button type="button" class="btn btn--outline btn--sm" id="aiToMockBtn">AI मॉक टेस्ट →</button>
          <button type="button" class="btn btn--secondary btn--sm" id="headerAiCfgBtn">⚙ API</button>
        </div>
      </div>

      <div class="seg-tabs" role="tablist">
        <button type="button" class="seg-tab ${aiTab === 'chat' ? 'active' : ''}" data-at="chat">चैट व वॉइस</button>
        <button type="button" class="seg-tab ${aiTab === 'make_pdf' ? 'active' : ''}" data-at="make_pdf">PDF बनाएँ</button>
        <button type="button" class="seg-tab ${aiTab === 'library' ? 'active' : ''}" data-at="library">AI PDF संग्रह (${aiPdfs.length})</button>
      </div>

      ${bodyHtml}
    </div>
  `;

  // Bind common handlers
  container.querySelector('#aiToMockBtn')?.addEventListener('click', () => actions.navigate('mock'));
  container.querySelector('#headerAiCfgBtn')?.addEventListener('click', () => openApiSettingsModal(actions, () => renderAi(container, actions)));
  container.querySelector('#openAiCfgBtn')?.addEventListener('click', () => openApiSettingsModal(actions, () => renderAi(container, actions)));
  container.querySelector('#setupApiKeyBannerBtn')?.addEventListener('click', () => openApiSettingsModal(actions, () => renderAi(container, actions)));

  container.querySelectorAll('[data-at]').forEach((b) => {
    b.addEventListener('click', () => {
      stopVoiceInput();
      stopSpeaking();
      micListening = false;
      aiTab = b.dataset.at;
      lastError = '';
      renderAi(container, actions);
    });
  });

  // Chat handlers
  container.querySelector('#quickSearchToggle')?.addEventListener('change', (e) => {
    store.updateAiSettings({ useSearch: e.target.checked });
  });
  container.querySelector('#toggleVoiceLangBtn')?.addEventListener('click', () => {
    voiceLang = voiceLang === 'hi-IN' ? 'en-IN' : 'hi-IN';
    renderAi(container, actions);
    actions.toast(`वॉइस भाषा: ${voiceLang === 'hi-IN' ? 'हिंदी' : 'English'}`);
  });
  container.querySelector('#autoSendVoiceChk')?.addEventListener('change', (e) => {
    autoSendVoice = e.target.checked;
  });
  container.querySelector('#clearAiChatBtn')?.addEventListener('click', () => {
    stopSpeaking();
    store.clearAiChat();
    renderAi(container, actions);
  });
  container.querySelectorAll('[data-qp]').forEach((b) => {
    b.addEventListener('click', () => sendChatPrompt(b.dataset.qp));
  });
  container.querySelector('#aiSendBtn')?.addEventListener('click', () => sendChatPrompt());
  container.querySelector('#aiMakeMcqBtn')?.addEventListener('click', generateMcqsFromTopic);
  container.querySelector('#aiPromptInput')?.addEventListener('input', (e) => {
    pendingPrompt = e.target.value;
  });

  // Voice Search Mic (Chat)
  container.querySelector('#aiVoiceMicBtn')?.addEventListener('click', () => {
    if (micListening) {
      stopVoiceInput();
      micListening = false;
      container.querySelector('#aiVoiceMicBtn')?.classList.remove('listening');
      return;
    }
    startVoiceInput({
      lang: voiceLang,
      prompt: voiceLang === 'hi-IN' ? 'अपना प्रश्न हिंदी में बोलें...' : 'Speak your question in English...',
      onStart: () => {
        micListening = true;
        container.querySelector('#aiVoiceMicBtn')?.classList.add('listening');
        actions.toast('सुन रहे हैं... अपना प्रश्न बोलें');
      },
      onInterim: (txt) => {
        const inp = container.querySelector('#aiPromptInput');
        if (inp) inp.value = txt;
      },
      onResult: (txt) => {
        pendingPrompt = txt;
        const inp = container.querySelector('#aiPromptInput');
        if (inp) inp.value = txt;
        if (autoSendVoice && hasApiKey()) {
          sendChatPrompt(txt);
        } else {
          actions.toast('बोलकर प्रश्न लिख लिया गया!');
        }
      },
      onError: (msg) => actions.toast(msg),
      onEnd: () => {
        micListening = false;
        container.querySelector('#aiVoiceMicBtn')?.classList.remove('listening');
      },
    });
  });

  // Read-Aloud TTS buttons on Gemini messages
  container.querySelectorAll('[data-speak-msg]').forEach((b) => {
    b.addEventListener('click', () => {
      const m = store.state.aiChat.find((x) => x.id === b.dataset.speakMsg);
      if (m) toggleSpeak(`chat-${m.id}`, m.text, b, 'hi-IN');
    });
  });

  container.querySelectorAll('[data-copy-msg]').forEach((b) => {
    b.addEventListener('click', async () => {
      const m = store.state.aiChat.find((x) => x.id === b.dataset.copyMsg);
      if (!m) return;
      try {
        await navigator.clipboard.writeText(m.text);
        actions.toast('उत्तर कॉपी हो गया।');
      } catch {
        actions.toast('कॉपी उपलब्ध नहीं हुआ।');
      }
    });
  });
  container.querySelectorAll('[data-pdf-msg]').forEach((b) => {
    b.addEventListener('click', () => {
      const m = store.state.aiChat.find((x) => x.id === b.dataset.pdfMsg);
      if (m) saveMessageAsPdf(m);
    });
  });

  // Make PDF handlers
  container.querySelector('#pdfTopicInput')?.addEventListener('input', (e) => { pdfTopicDraft = e.target.value; });
  container.querySelector('#pdfStyleSelect')?.addEventListener('change', (e) => { pdfStyleDraft = e.target.value; });
  container.querySelector('#pdfTopicMicBtn')?.addEventListener('click', () => {
    if (micListening) {
      stopVoiceInput();
      micListening = false;
      container.querySelector('#pdfTopicMicBtn')?.classList.remove('listening');
      return;
    }
    startVoiceInput({
      lang: voiceLang,
      prompt: 'PDF का टॉपिक बोलें...',
      onStart: () => {
        micListening = true;
        container.querySelector('#pdfTopicMicBtn')?.classList.add('listening');
      },
      onInterim: (txt) => {
        const inp = container.querySelector('#pdfTopicInput');
        if (inp) inp.value = txt;
      },
      onResult: (txt) => {
        pdfTopicDraft = txt;
        const inp = container.querySelector('#pdfTopicInput');
        if (inp) inp.value = txt;
        actions.toast(`टॉपिक तैयार: ${txt}`);
      },
      onError: (msg) => actions.toast(msg),
      onEnd: () => {
        micListening = false;
        container.querySelector('#pdfTopicMicBtn')?.classList.remove('listening');
      },
    });
  });
  container.querySelector('#generatePdfBtn')?.addEventListener('click', generateTopicPdf);
  container.querySelector('#openNewPdfBtn')?.addEventListener('click', () => {
    if (lastGeneratedPdf) openAiPdfRecord(lastGeneratedPdf);
  });
  container.querySelector('#goLibraryBtn')?.addEventListener('click', () => {
    aiTab = 'library';
    renderAi(container, actions);
  });

  // Library handlers
  container.querySelector('#jumpToMakePdfBtn')?.addEventListener('click', () => {
    aiTab = 'make_pdf';
    renderAi(container, actions);
  });
  container.querySelectorAll('[data-open-aipdf]').forEach((b) => {
    b.addEventListener('click', () => {
      const rec = store.state.aiPdfs.find((x) => x.id === b.dataset.openAipdf);
      if (rec) openAiPdfRecord(rec);
    });
  });
  container.querySelectorAll('[data-share-aipdf]').forEach((b) => {
    b.addEventListener('click', () => {
      const rec = store.state.aiPdfs.find((x) => x.id === b.dataset.shareAipdf);
      if (rec) shareAiPdfRecord(rec);
    });
  });
  container.querySelectorAll('[data-dl-aipdf]').forEach((b) => {
    b.addEventListener('click', () => {
      const rec = store.state.aiPdfs.find((x) => x.id === b.dataset.dlAipdf);
      if (!rec) return;
      const saved = saveAiPdfToDownloads(rec);
      if (saved) actions.toast('Downloads/BPSC_TRE_AI_PDFs में PDF सेव हुआ!');
    });
  });
  container.querySelectorAll('[data-del-aipdf]').forEach((b) => {
    b.addEventListener('click', () => {
      const rec = store.state.aiPdfs.find((x) => x.id === b.dataset.delAipdf);
      if (!rec) return;
      if (rec.savedNatively && window.AndroidBridge && typeof window.AndroidBridge.deleteLocalPdf === 'function') {
        window.AndroidBridge.deleteLocalPdf(rec.fileName);
      }
      store.removeAiPdf(rec.id);
      actions.toast('AI PDF हटा दिया गया।');
      renderAi(container, actions);
    });
  });

  if (autoSendPending && pendingPrompt) {
    const toSend = pendingPrompt;
    autoSendPending = false;
    pendingPrompt = '';
    setTimeout(() => sendChatPrompt(toSend), 60);
  }
}

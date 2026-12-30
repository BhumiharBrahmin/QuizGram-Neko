/**
 * Google Gemini AI REST क्लाइंट (Direct Client-Side — API Key केवल यूज़र के डिवाइस में रहती है)
 * - नवीनतम Gemini 4 / 3.8 / 3.5 मॉडल सपोर्ट
 * - Google Search Grounding (ताज़ा वेब जानकारी व स्रोत लिंक्स)
 * - Live Model List रिफ्रेश (/v1beta/models)
 * - AbortSignal कैंसल सपोर्ट, रिपेयर JSON पार्सर एवं विस्तृत व्याख्या वाले Mock Batch Prompts
 */

import { DEFAULT_GEMINI_MODEL } from '../data/meta.js';

const API_BASE = 'https://generativelanguage.googleapis.com/v1beta';

const SYSTEM_TUTOR = [
  'आप बिहार लोक सेवा आयोग (BPSC) शिक्षक भर्ती परीक्षा TRE 4.0 (वर्ग 9–10 TGT — सामाजिक विज्ञान: इतिहास, राजनीति विज्ञान एवं सामान्य अध्ययन) के अनुभवी विशेषज्ञ शिक्षक हैं।',
  'सदैव स्पष्ट, शुद्ध और आसान हिंदी (देवनागरी) में उत्तर दें। महत्वपूर्ण अंग्रेजी शब्द कोष्ठक में लिख सकते हैं।',
  'जहाँ संभव हो, NCERT / SCERT कक्षा 9–10 और "बिहार विशेष" तथ्यों को जोड़कर समझाएँ तथा याद रखने की छोटी ट्रिक (Memory Trick) दें।',
  'तथ्यात्मक सटीकता रखें; यदि किसी समसामयिक तिथि या नए नियम में संदेह हो तो स्पष्ट बताएं और bpsc.bihar.gov.in देखने की सलाह दें।',
  'TRE 4.0 (विज्ञापन सं. 15/2026) नियम: 150 प्रश्न, 2 घंटे 30 मिनट, सही +1, गलत −1/3, खाली −1/3, विकल्प E/NA ("प्रयास नहीं किया गया") = 0 अंक।',
].join(' ');

export function getApiKey() {
  if (window.AndroidBridge && typeof window.AndroidBridge.getSecretKey === 'function') {
    const nativeKey = String(window.AndroidBridge.getSecretKey() || '').trim();
    if (nativeKey) return nativeKey;
  }
  try {
    return String(localStorage.getItem('bpsc_gemini_api_key_v1') || '').trim();
  } catch {
    return '';
  }
}

export function saveApiKey(key) {
  const clean = String(key || '').trim();
  if (window.AndroidBridge && typeof window.AndroidBridge.setSecretKey === 'function') {
    window.AndroidBridge.setSecretKey(clean);
  }
  try {
    if (clean) localStorage.setItem('bpsc_gemini_api_key_v1', clean);
    else localStorage.removeItem('bpsc_gemini_api_key_v1');
  } catch {
    // Ignore storage error
  }
}

export function hasApiKey() {
  return getApiKey().length >= 10;
}

export function extractGroundingSources(json) {
  const sources = [];
  const seen = new Set();
  const cand = json?.candidates?.[0];
  const chunks = cand?.groundingMetadata?.groundingChunks || [];
  for (const ch of chunks) {
    const uri = ch?.web?.uri;
    const title = ch?.web?.title || uri;
    if (uri && !seen.has(uri)) {
      seen.add(uri);
      sources.push({ uri, title });
    }
  }
  return sources;
}

export async function listAvailableGeminiModels(apiKeyOverride = '') {
  const key = (apiKeyOverride || getApiKey()).trim();
  if (!key) throw new Error('पहले अपनी Gemini API Key दर्ज करें।');

  const res = await fetch(`${API_BASE}/models`, {
    method: 'GET',
    headers: { 'x-goog-api-key': key },
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(data?.error?.message || `मॉडल सूची लोड नहीं हुई (HTTP ${res.status})`);
  }

  const models = (data.models || [])
    .filter((m) => Array.isArray(m.supportedGenerationMethods) && m.supportedGenerationMethods.includes('generateContent'))
    .map((m) => String(m.name || '').replace(/^models\//, ''))
    .filter((id) => id.startsWith('gemini-') && !/tts|image|transcribe|live|embedding|audio|omni|banana/i.test(id));

  models.sort((a, b) => {
    const score = (id) => {
      if (id === 'gemini-4-hydrogen') return 100;
      if (id === 'gemini-4-neon') return 95;
      if (id === 'gemini-4-carbon') return 92;
      if (id === 'gemini-helium') return 90;
      if (id.startsWith('gemini-4')) return 85;
      if (id.startsWith('gemini-3.8')) return 80;
      if (id.startsWith('gemini-3.5')) return 75;
      if (id.startsWith('gemini-3')) return 70;
      return 10;
    };
    return score(b) - score(a) || a.localeCompare(b);
  });

  return models;
}

export async function callGemini({
  prompt,
  history = [],
  model = DEFAULT_GEMINI_MODEL,
  useSearch = false,
  systemInstruction = SYSTEM_TUTOR,
  temperature = 0.45,
  maxOutputTokens = 4096,
  responseMimeType = null,
  signal = undefined,
}) {
  const key = getApiKey();
  if (!key) {
    throw new Error('कृपया पहले "AI सेटिंग्स" में अपनी Google Gemini API Key जोड़ें।');
  }
  if (!navigator.onLine) {
    throw new Error('इंटरनेट कनेक्शन उपलब्ध नहीं है। ऑनलाइन होकर पुनः प्रयास करें।');
  }

  const modelId = String(model || DEFAULT_GEMINI_MODEL).replace(/^models\//, '').trim();
  const contents = [];

  for (const turn of history.slice(-8)) {
    contents.push({
      role: turn.role === 'model' ? 'model' : 'user',
      parts: [{ text: String(turn.text || '') }],
    });
  }
  contents.push({
    role: 'user',
    parts: [{ text: String(prompt || '') }],
  });

  const generationConfig = {
    temperature,
    maxOutputTokens,
  };
  if (responseMimeType && !useSearch) {
    generationConfig.responseMimeType = responseMimeType;
  }

  const payload = {
    system_instruction: { parts: [{ text: systemInstruction }] },
    contents,
    generationConfig,
  };
  if (useSearch) {
    payload.tools = [{ google_search: {} }];
  }

  const res = await fetch(`${API_BASE}/models/${encodeURIComponent(modelId)}:generateContent`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'x-goog-api-key': key,
    },
    body: JSON.stringify(payload),
    signal,
  });

  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const errMsg = data?.error?.message || `HTTP ${res.status}`;
    const err = new Error(
      res.status === 400 && /api.?key/i.test(errMsg)
        ? 'API Key अमान्य है। कृपया Google AI Studio से सही Key डालें।'
        : res.status === 429
          ? 'API कोटा/सीमा पूरी हो गई है। कुछ देर बाद प्रयास करें या दूसरा मॉडल चुनें।'
          : res.status === 404
            ? `मॉडल "${modelId}" उपलब्ध नहीं है। AI सेटिंग्स से मॉडल बदलें या रिफ्रेश करें।`
            : `Gemini API त्रुटि: ${errMsg}`
    );
    err.status = res.status;
    throw err;
  }

  const parts = data?.candidates?.[0]?.content?.parts || [];
  const text = parts
    .filter((p) => typeof p.text === 'string' && !p.thought)
    .map((p) => p.text)
    .join('\n')
    .trim();

  if (!text) {
    const finish = data?.candidates?.[0]?.finishReason || 'EMPTY';
    throw new Error(`Gemini से कोई उत्तर प्राप्त नहीं हुआ (${finish})।`);
  }

  return {
    text,
    model: modelId,
    sources: extractGroundingSources(data),
  };
}

export function buildPdfNotePrompt(topic, style = 'detailed') {
  const cleanTopic = String(topic || '').trim();
  if (style === 'quick') {
    return [
      `विषय: "${cleanTopic}"`,
      'BPSC TRE 4.0 (वर्ग 9–10 TGT — सामाजिक विज्ञान) के लिए इस विषय पर एक सटीक और परीक्षा-उपयोगी "त्वरित रिवीज़न नोट्स (PDF)" हिंदी में तैयार करें।',
      'प्रारूप नियम (साफ़ टेक्स्ट, बिना Markdown तालिका | या HTML के):',
      '# मुख्य शीर्षक',
      '## 1. परिचय एवं मुख्य कालखंड',
      '## 2. प्रमुख बिंदु एवं तथ्य (बुलेट "•" से)',
      '## 3. बिहार विशेष संदर्भ (यदि लागू हो)',
      '## 4. याद रखने की आसान ट्रिक्स (Memory Tricks)',
      '## 5. 10 महत्वपूर्ण वन-लाइनर प्रश्न और उत्तर',
      'प्रत्येक प्रश्न के उत्तर को अलग लाइन में "उत्तर: ..." लिखकर दें।',
    ].join('\n');
  }
  if (style === 'mcq20') {
    return [
      `विषय: "${cleanTopic}"`,
      'BPSC TRE 4.0 (वर्ग 9–10 TGT) के लिए इस विषय पर **20 उच्च-स्तरीय 5-विकल्प (A, B, C, D, E) अभ्यास MCQs** व्याख्या सहित हिंदी में बनाएँ।',
      'प्रारूप नियम (साफ़ टेक्स्ट, बिना HTML के):',
      '# मुख्य शीर्षक',
      'प्रत्येक प्रश्न के लिए:',
      '## प्रश्न 1: ...',
      '(A) ...',
      '(B) ...',
      '(C) ...',
      '(D) उपर्युक्त में से एक से अधिक',
      '(E) उपर्युक्त में से कोई नहीं',
      'उत्तर: (सही विकल्प) — संक्षिप्त व्याख्या।',
      'अंत में "## त्वरित उत्तर कुंजी" दें।',
    ].join('\n');
  }
  return [
    `विषय: "${cleanTopic}"`,
    'BPSC TRE 4.0 (वर्ग 9–10 TGT — सामाजिक विज्ञान) के लिए NCERT/SCERT आधारित **विस्तृत अध्याय नोट्स (PDF)** शुद्ध हिंदी में तैयार करें।',
    'प्रारूप नियम (साफ़ टेक्स्ट, बिना Markdown तालिका | या HTML टैग के ताकि PDF रेंडरर में साफ़ दिखे):',
    '# मुख्य शीर्षक',
    '## 1. परिचय एवं ऐतिहासिक/संवैधानिक महत्व',
    '## 2. प्रमुख चरण, घटनाएँ एवं मुख्य विशेषताएँ',
    '## 3. महत्वपूर्ण तिथियाँ, अनुच्छेद, व्यक्तित्व एवं ग्रंथ',
    '## 4. बिहार विशेष तथ्य (परीक्षा हेतु अनिवार्य)',
    '## 5. तुलनात्मक एवं भ्रामक बिंदु (जहाँ छात्र गलती करते हैं)',
    '## 6. 10 अति-महत्वपूर्ण BPSC पैटर्न संभावित प्रश्न',
    'प्रत्येक बिंदु "•" से शुरू करें और प्रत्येक उत्तर की लाइन "उत्तर: ..." से लिखें।',
  ].join('\n');
}

export function buildJsonMcqPrompt(topic, count = 5) {
  return [
    `विषय: "${String(topic || '').trim()}"`,
    `BPSC TRE 4.0 (कक्षा 9–10 TGT) परीक्षा के लिए ठीक ${count} उच्च-स्तरीय, मौलिक और बिना-दोहराव वस्तुनिष्ठ MCQs तैयार करें।`,
    'केवल और केवल एक वैध JSON array लौटाएँ — कोई अतिरिक्त भूमिका, Markdown बैक-टिक्स या टिप्पणी नहीं।',
    'प्रत्येक ऑब्जेक्ट का सटीक स्कीमा:',
    '[{"question":"हिंदी प्रश्न?","options":{"A":"...","B":"...","C":"...","D":"..."},"answer":"A","subject":"history|polity|gs","chapter":"AI प्रैक्टिस सेट","subtopic":"उप-विषय","ncertRef":"NCERT/SCERT कक्षा","difficulty":"easy|medium|hard","explanation":"3 से 4 वाक्यों में विस्तृत हिंदी व्याख्या (सही उत्तर का कारण + अन्य विकल्प क्यों गलत हैं + परीक्षा ट्रिक)","keyFacts":["मुख्य तथ्य 1","मुख्य तथ्य 2"]}]',
    'answer केवल A, B, C या D हो और options में वही सही विकल्प हो।',
  ].join('\n');
}

/**
 * Rich, strict BPSC TRE 4.0 mock test batch prompt with anti-repetition constraints
 */
export function buildMockBatchPrompt({
  sectionLabel,
  subject,
  part,
  count,
  optionPattern = '4opt',
  difficultyMix = 'balanced',
  focusAngle = '',
  forbiddenDigest = [],
  seedTag = '',
}) {
  const is5Opt = optionPattern === '5opt';
  const optSchema = is5Opt
    ? '{"A":"विकल्प 1","B":"विकल्प 2","C":"विकल्प 3","D":"उपर्युक्त में से एक से अधिक","E":"उपर्युक्त में से कोई नहीं"}'
    : '{"A":"...","B":"...","C":"...","D":"..."}';
  const ansRule = is5Opt
    ? 'answer "A","B","C","D" या "E" हो सकता है — कम से कम 20% प्रश्नों का सही उत्तर D या E (उपर्युक्त में से एक से अधिक / कोई नहीं) रखें ताकि असली BPSC स्तर बना रहे।'
    : 'answer केवल "A","B","C" या "D" हो (समान रूप से वितरित रखें — केवल A/B नहीं!)।';
  const langNote = subject === 'lang_en'
    ? 'सभी प्रश्न शुद्ध English व्याकरण, बोध, synonyms/antonyms, prepositions, voice/narration के हों, पर explanation हिंदी में लिखें।'
    : subject === 'lang_hi'
      ? 'सभी प्रश्न शुद्ध हिंदी व्याकरण, संधि, समास, मुहावरे, रस/अलंकार, शुद्ध वर्तनी, पर्यायवाची, अपठित अर्थ के हों।'
      : 'सभी प्रश्न स्पष्ट और सटीक हिंदी (देवनागरी) में हों।';

  const diffRule = difficultyMix === 'hard'
    ? 'कठिनाई स्तर: 20% medium, 80% hard (कथन-आधारित, कालक्रम, मिलान, वैचारिक विश्लेषण)।'
    : difficultyMix === 'easy'
      ? 'कठिनाई स्तर: 50% easy, 40% medium, 10% hard।'
      : 'कठिनाई स्तर: 25% easy, 50% medium, 25% hard (असली BPSC TRE 4.0 संतुलन)।';

  const forbiddenBlock = forbiddenDigest.length > 0
    ? [
      'अति-महत्वपूर्ण (दोहराव सख़्त मना है): नीचे दिए गए पहले पूछे जा चुके प्रश्नों या मिलते-जुलते तथ्यों को बिल्कुल न दोहराएँ — बिल्कुल नए प्रश्न व नए कोण बनाएँ:',
      ...forbiddenDigest.slice(0, 45).map((s, i) => `${i + 1}. ${s}`),
    ].join('\n')
    : 'हर प्रश्न मौलिक, नया और अलग उप-टॉपिक से हो।';

  return [
    `सत्र कोड: ${seedTag || Date.now()} | खंड: ${sectionLabel} (भाग ${part}, विषय कोड: ${subject})`,
    `BPSC TRE 4.0 (कक्षा 9–10 TGT) परीक्षा मापदंड के अनुसार ठीक ${count} बिल्कुल नए और अनूठे (100% Non-Repeating) MCQ तैयार करें।`,
    focusAngle ? `विशेष फोकस क्षेत्र: ${focusAngle}` : '',
    langNote,
    diffRule,
    'विविध प्रश्न शैलियाँ मिलाएँ: सीधे तथ्य, कालानुक्रम, कथन I एवं II सत्यता, कारण-कथन (Assertion-Reason), युग्म मिलान एवं बिहार विशेष संदर्भ।',
    ansRule,
    'प्रत्येक प्रश्न की explanation **अच्छा-खासा विस्तृत व्याख्यान (3–5 वाक्य)** होनी चाहिए: (1) सही उत्तर क्यों सही है, (2) 1–2 प्रमुख गलत विकल्प किससे जुड़े हैं/क्यों गलत हैं, (3) परीक्षा हेतु स्मरण सूत्र या बिहार/NCERT तथ्य।',
    forbiddenBlock,
    'केवल और केवल वैध JSON array लौटाएँ — कोई Markdown, भूमिका या अतिरिक्त वाक्य नहीं।',
    `सटीक JSON ऑब्जेक्ट स्कीमा: [{"question":"...","options":${optSchema},"answer":"A","subject":"${subject}","part":${part},"chapter":"${sectionLabel}","subtopic":"सटीक उप-टॉपिक नाम (2-4 शब्द)","ncertRef":"NCERT/SCERT कक्षा व अध्याय","difficulty":"easy|medium|hard","explanation":"विस्तृत 3-5 वाक्य हिंदी व्याख्या","keyFacts":["मुख्य तथ्य 1","मुख्य तथ्य 2"]}]`,
  ].filter(Boolean).join('\n');
}

/**
 * Extract JSON array robustly even if wrapped in code fences or containing trailing commas
 */
export function extractJsonArrayFromText(raw) {
  let cleaned = String(raw || '')
    .replace(/```json\s*/gi, '')
    .replace(/```\s*/g, '')
    .trim();
  const start = cleaned.indexOf('[');
  const end = cleaned.lastIndexOf(']');
  if (start === -1 || end === -1 || end <= start) {
    throw new Error('AI उत्तर से वैध JSON प्रश्न सूची नहीं मिल सकी। कृपया पुनः प्रयास करें।');
  }
  cleaned = cleaned.slice(start, end + 1);
  // Safe trailing-comma cleanup before closing brackets/braces
  cleaned = cleaned.replace(/,\s*([}\]])/g, '$1');
  return cleaned;
}

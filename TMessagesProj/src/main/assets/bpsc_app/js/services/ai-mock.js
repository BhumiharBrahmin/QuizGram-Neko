/**
 * Gemini AI नॉन-रिपीटिंग फुल मॉक टेस्ट जनरेटर (Chunked + Auto Top-Up + Anti-Duplication)
 * - 150 / 120 / 80 / 50 / 30 प्रश्न: छोटे सुरक्षित बैच (15–20 Q प्रति कॉल) ताकि आउटपुट न कटे
 * - पुस्तक के 1,986 प्रश्नों + पहले पूछे गए सभी AI प्रश्नों के खिलाफ़ लाइव Jaccard जाँच
 * - दोहराव पाए जाने पर अपने-आप रिप्लेसमेंट प्रश्न माँगता है
 * - हर प्रश्न में विस्तृत व्याख्या, NCERT संदर्भ, उप-टॉपिक एवं कठिनाई स्तर अनिवार्य
 */

import { DEFAULT_GEMINI_MODEL } from '../data/meta.js';
import { validateQuestionImport } from '../scoring.js';
import { getAllQuestions } from '../data/repository.js';
import { store } from '../store.js';
import { callGemini, buildMockBatchPrompt, extractJsonArrayFromText } from './gemini.js';
import { buildDedupIndex, filterUniqueQuestions, buildForbiddenDigest } from './dedup.js';

const ANGLES = {
  history: [
    'प्राचीन भारत (सिंधु, वैदिक, मौर्य, गुप्त, संगम एवं बिहार का प्राचीन इतिहास)',
    'मध्यकालीन भारत (दिल्ली सल्तनत, विजयनगर, भक्ति-सूफ़ी, मुग़ल, शेरशाह सूरी)',
    'आधुनिक भारत (1857 की क्रांति, सामाजिक-धार्मिक सुधार, जनजातीय एवं किसान विद्रोह)',
    'राष्ट्रीय आंदोलन (1885–1947, स्वदेशी, गांधी युग, क्रांतिकारी व बिहार की भूमिका)',
    'विश्व इतिहास NCERT 9–10 (फ्रांसीसी क्रांति, रूसी क्रांति, जर्मनी/इटली एकीकरण, नाज़ीवाद, विश्व युद्ध, शीत युद्ध)',
  ],
  polity: [
    'संविधान निर्माण, प्रस्तावना, संघवाद एवं शक्ति-विभाजन (NCERT कक्षा 9–10)',
    'मौलिक अधिकार, नीति निदेशक तत्व, मौलिक कर्तव्य व महत्वपूर्ण संवैधानिक संशोधन',
    'संसद, राष्ट्रपति, प्रधानमंत्री, न्यायपालिका एवं संस्थाओं का कार्य (Working of Institutions)',
    'चुनावी राजनीति, राजनीतिक दल, पंचायती राज (बिहार विशेष), लैंगिक/जाति मुद्दे व जन-संघर्ष',
  ],
  gs: [
    'बिहार स्पेशल भूगोल, नदियाँ, कृषि, खनिज, जनगणना 2011 व बिहार आधुनिक सामान्य ज्ञान',
    'भारतीय भूगोल, पर्यावरण, जलवायु परिवर्तन एवं दैनिक विज्ञान (भौतिक/रसायन/जीव)',
    'भारतीय अर्थव्यवस्था, समसामयिक राष्ट्रीय घटनाएँ, प्राथमिक गणित एवं तार्किक योग्यता',
  ],
  lang_hi: ['संधि, समास, उपसर्ग-प्रत्यय, विलोम-पर्यायवाची, मुहावरे, शुद्ध वर्तनी, वाच्य एवं रस-अलंकार'],
  lang_en: ['Articles, prepositions, subject-verb agreement, tenses, synonyms/antonyms, idioms, active-passive & error spotting'],
};

export const AI_MOCK_PRESETS = Object.freeze([
  {
    id: 'full150',
    title: 'AI पूर्ण BPSC TRE 4.0 मॉक (150 Q)',
    short: 'पूर्ण 150 Q',
    desc: 'भाग I भाषा (30) + भाग II GS (40) + इतिहास (40) + राजनीति (40) • 8 बैच',
    durationMinutes: 150,
    totalCount: 150,
    plan: [
      { label: 'भाग I: English भाषा', subject: 'lang_en', part: 1, count: 8 },
      { label: 'भाग I: हिंदी भाषा', subject: 'lang_hi', part: 1, count: 22 },
      { label: 'भाग II: सामान्य अध्ययन (सेट 1)', subject: 'gs', part: 2, count: 20 },
      { label: 'भाग II: सामान्य अध्ययन (सेट 2)', subject: 'gs', part: 2, count: 20 },
      { label: 'भाग III: इतिहास (सेट 1)', subject: 'history', part: 3, count: 20 },
      { label: 'भाग III: इतिहास (सेट 2)', subject: 'history', part: 3, count: 20 },
      { label: 'भाग III: राजनीति विज्ञान (सेट 1)', subject: 'polity', part: 3, count: 20 },
      { label: 'भाग III: राजनीति विज्ञान (सेट 2)', subject: 'polity', part: 3, count: 20 },
    ],
  },
  {
    id: 'merit120',
    title: 'AI TGT मुख्य मेरिट मॉक (120 Q)',
    short: 'मुख्य 120 Q',
    desc: '40 GS + 40 इतिहास + 40 राजनीति विज्ञान • 6 बैच',
    durationMinutes: 120,
    totalCount: 120,
    plan: [
      { label: 'भाग II: सामान्य अध्ययन (सेट 1)', subject: 'gs', part: 2, count: 20 },
      { label: 'भाग II: सामान्य अध्ययन (सेट 2)', subject: 'gs', part: 2, count: 20 },
      { label: 'भाग III: इतिहास (सेट 1)', subject: 'history', part: 3, count: 20 },
      { label: 'भाग III: इतिहास (सेट 2)', subject: 'history', part: 3, count: 20 },
      { label: 'भाग III: राजनीति विज्ञान (सेट 1)', subject: 'polity', part: 3, count: 20 },
      { label: 'भाग III: राजनीति विज्ञान (सेट 2)', subject: 'polity', part: 3, count: 20 },
    ],
  },
  {
    id: 'subject80',
    title: 'AI TGT विषय मॉक (80 Q)',
    short: 'विषय 80 Q',
    desc: '40 इतिहास + 40 राजनीति विज्ञान (NCERT/SCERT स्तर) • 4 बैच',
    durationMinutes: 80,
    totalCount: 80,
    plan: [
      { label: 'भाग III: इतिहास (सेट 1)', subject: 'history', part: 3, count: 20 },
      { label: 'भाग III: इतिहास (सेट 2)', subject: 'history', part: 3, count: 20 },
      { label: 'भाग III: राजनीति विज्ञान (सेट 1)', subject: 'polity', part: 3, count: 20 },
      { label: 'भाग III: राजनीति विज्ञान (सेट 2)', subject: 'polity', part: 3, count: 20 },
    ],
  },
  {
    id: 'mini50',
    title: 'AI मिनी फुल-पैटर्न टेस्ट (50 Q)',
    short: 'मिनी 50 Q',
    desc: '10 भाषा + 15 GS + 13 इतिहास + 12 राजनीति • तेज़ 3 बैच',
    durationMinutes: 50,
    totalCount: 50,
    plan: [
      { label: 'भाग I: हिंदी+English भाषा', subject: 'lang_hi', part: 1, count: 10 },
      { label: 'भाग II: सामान्य अध्ययन', subject: 'gs', part: 2, count: 15 },
      { label: 'भाग III: इतिहास', subject: 'history', part: 3, count: 13 },
      { label: 'भाग III: राजनीति विज्ञान', subject: 'polity', part: 3, count: 12 },
    ],
  },
  {
    id: 'quick30',
    title: 'AI त्वरित मिश्रित टेस्ट (30 Q)',
    short: 'तेज़ 30 Q',
    desc: '10 इतिहास + 10 राजनीति + 10 GS • सिर्फ 2 बैच',
    durationMinutes: 30,
    totalCount: 30,
    plan: [
      { label: 'भाग III: इतिहास + राजनीति', subject: 'history', part: 3, count: 15 },
      { label: 'भाग II/III: राजनीति + GS', subject: 'polity', part: 3, count: 15 },
    ],
  },
  {
    id: 'history40',
    title: 'AI इतिहास विशेष टेस्ट (40 Q)',
    short: 'इतिहास 40 Q',
    desc: 'प्राचीन, मध्यकालीन, आधुनिक, बिहार व विश्व इतिहास',
    durationMinutes: 40,
    totalCount: 40,
    plan: [
      { label: 'इतिहास (प्राचीन व मध्यकालीन)', subject: 'history', part: 3, count: 20 },
      { label: 'इतिहास (आधुनिक व विश्व)', subject: 'history', part: 3, count: 20 },
    ],
  },
  {
    id: 'polity40',
    title: 'AI राजनीति विज्ञान टेस्ट (40 Q)',
    short: 'राजनीति 40 Q',
    desc: 'संविधान, मौलिक अधिकार, संसद, संघवाद व लोकतंत्र',
    durationMinutes: 40,
    totalCount: 40,
    plan: [
      { label: 'राजनीति विज्ञान (सेट 1)', subject: 'polity', part: 3, count: 20 },
      { label: 'राजनीति विज्ञान (सेट 2)', subject: 'polity', part: 3, count: 20 },
    ],
  },
  {
    id: 'gs40',
    title: 'AI सामान्य अध्ययन टेस्ट (40 Q)',
    short: 'GS 40 Q',
    desc: 'बिहार विशेष, भूगोल, विज्ञान, करेंट व रीजनिंग',
    durationMinutes: 40,
    totalCount: 40,
    plan: [
      { label: 'सामान्य अध्ययन (सेट 1)', subject: 'gs', part: 2, count: 20 },
      { label: 'सामान्य अध्ययन (सेट 2)', subject: 'gs', part: 2, count: 20 },
    ],
  },
]);

function pickAngle(subject, batchIdx) {
  const list = ANGLES[subject] || ANGLES.gs;
  const offset = (store.state.mockHistory.length + batchIdx + Math.floor(Math.random() * list.length)) % list.length;
  return list[offset];
}

function waitMs(ms, signal) {
  return new Promise((resolve, reject) => {
    const id = setTimeout(resolve, ms);
    if (signal) {
      signal.addEventListener('abort', () => {
        clearTimeout(id);
        reject(new DOMException('Cancelled', 'AbortError'));
      }, { once: true });
    }
  });
}

function sanitizeBatchItems(rawArray, slot, runId, baseIdx) {
  const valid = [];
  for (let i = 0; i < rawArray.length; i++) {
    try {
      const one = validateQuestionImport([{
        ...rawArray[i],
        id: `aimock-${runId}-${baseIdx + i}`,
        part: slot.part,
        subject: slot.subject,
        chapter: rawArray[i]?.chapter || slot.label,
        topic: rawArray[i]?.subtopic || rawArray[i]?.topic || slot.label,
        examYear: '✨ Gemini AI नया प्रश्न (बिना दोहराव)',
      }])[0];
      one.isAiGenerated = true;
      one.subtopic = String(rawArray[i]?.subtopic || rawArray[i]?.topic || slot.label).trim().slice(0, 42);
      const diff = String(rawArray[i]?.difficulty || 'medium').toLowerCase();
      one.difficulty = ['easy', 'medium', 'hard'].includes(diff) ? diff : 'medium';
      valid.push(one);
    } catch {
      // Skip malformed item so one glitch never fails the whole test
    }
  }
  return valid;
}

export async function generateNonRepeatingAiMock({
  presetId = 'full150',
  optionPattern = '4opt',
  difficultyMix = 'balanced',
  customTopic = '',
  model = DEFAULT_GEMINI_MODEL,
  onProgress = () => {},
  signal,
}) {
  const preset = AI_MOCK_PRESETS.find((p) => p.id === presetId) || AI_MOCK_PRESETS[0];
  const runId = Date.now().toString(36);
  const seenHistory = store.state.aiQuestionHistory || [];
  const bundled = getAllQuestions();
  const dedupIndex = buildDedupIndex(bundled, seenHistory);

  const collected = [];
  const sessionStems = [];
  let rejectedDuplicates = 0;
  let globalIdx = 0;
  let completedBatches = 0;

  try {
    for (let b = 0; b < preset.plan.length; b++) {
      if (signal?.aborted) throw new DOMException('Cancelled', 'AbortError');
      const slot = preset.plan[b];
      let needed = slot.count;
      let attempts = 0;

      while (needed > 0 && attempts < 3) {
        attempts += 1;
        onProgress({
          batchIndex: b + 1,
          totalBatches: preset.plan.length,
          slotLabel: slot.label,
          collectedCount: collected.length,
          targetCount: preset.totalCount,
          rejectedDuplicates,
          attempt: attempts,
          statusText: attempts === 1
            ? `बैच ${b + 1}/${preset.plan.length}: ${slot.label} (${needed} नए प्रश्न)...`
            : `दोहराव हटने पर ${needed} प्रतिस्थापन प्रश्न लाए जा रहे हैं...`,
        });

        const forbiddenDigest = buildForbiddenDigest(seenHistory, sessionStems, 60);
        const focusAngle = customTopic.trim()
          ? `${customTopic.trim()} — ${pickAngle(slot.subject, b)}`
          : pickAngle(slot.subject, b);

        const prompt = buildMockBatchPrompt({
          sectionLabel: slot.label,
          subject: slot.subject,
          part: slot.part,
          count: needed,
          optionPattern,
          difficultyMix,
          focusAngle,
          forbiddenDigest,
          seedTag: `${runId}-b${b}-a${attempts}`,
        });

        let res;
        try {
          res = await callGemini({
            prompt,
            model,
            useSearch: false,
            responseMimeType: 'application/json',
            temperature: attempts > 1 ? 0.85 : 0.65,
            maxOutputTokens: 8192,
            signal,
          });
        } catch (err) {
          if (err.name === 'AbortError') throw err;
          if ((err.status === 429 || err.status >= 500) && attempts < 3) {
            onProgress({
              batchIndex: b + 1,
              totalBatches: preset.plan.length,
              slotLabel: slot.label,
              collectedCount: collected.length,
              targetCount: preset.totalCount,
              rejectedDuplicates,
              attempt: attempts,
              statusText: 'API व्यस्त है — 3 सेकंड में पुनः प्रयास हो रहा है...',
            });
            await waitMs(3200, signal);
            continue;
          }
          throw err;
        }

        let parsed = [];
        try {
          parsed = JSON.parse(extractJsonArrayFromText(res.text));
          if (!Array.isArray(parsed)) parsed = [];
        } catch {
          if (attempts < 3) continue;
          break;
        }

        const sanitized = sanitizeBatchItems(parsed, slot, runId, globalIdx);
        globalIdx += parsed.length + 5;

        const { accepted, rejected } = filterUniqueQuestions(sanitized, dedupIndex);
        rejectedDuplicates += rejected;

        for (const q of accepted) {
          if (collected.length >= preset.totalCount) break;
          collected.push(q);
          sessionStems.push(q.question);
          needed -= 1;
          if (needed <= 0) break;
        }
      }
      completedBatches += 1;
    }
  } catch (err) {
    if (collected.length > 0) {
      store.recordAiGeneratedQuestions(collected);
      store.saveAiActivePool(collected);
      err.partialQuestions = collected;
      err.rejectedDuplicates = rejectedDuplicates;
      err.preset = preset;
    }
    throw err;
  }

  if (collected.length === 0) {
    throw new Error('Gemini से कोई नया प्रश्न प्राप्त नहीं हुआ। कृपया API Key या मॉडल जाँचकर पुनः प्रयास करें।');
  }

  store.recordAiGeneratedQuestions(collected);
  store.saveAiActivePool(collected);

  return {
    title: `${preset.title} • ${optionPattern === '5opt' ? '5-विकल्प' : 'TRE 4.0'}`,
    questions: collected,
    durationMinutes: Math.max(15, Math.round((collected.length / preset.totalCount) * preset.durationMinutes)),
    stats: {
      isAiMock: true,
      total: collected.length,
      target: preset.totalCount,
      rejectedDuplicates,
      checkedAgainst: bundled.length + seenHistory.length,
      optionPattern,
      difficultyMix,
      model,
      batchesCompleted: completedBatches,
      batchesTotal: preset.plan.length,
    },
  };
}

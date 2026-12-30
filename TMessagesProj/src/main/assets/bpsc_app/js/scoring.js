/**
 * BPSC TRE 4.0 (आधुनिक 2026 पैटर्न — Advt. No. 15/2026) स्कोरिंग इंजन
 * Pure logic — shared by app UI & Node unit tests.
 *
 * महत्वपूर्ण विकल्प नियम (दोनों प्रकार के प्रश्नों हेतु सटीक):
 *  - आंतरिक स्किप संकेत: OPTION_NOT_ATTEMPTED = 'NA' ("प्रयास नहीं किया गया / Not Attempted")
 *  - 4-विकल्प प्रश्न (A–D): यूज़र को 5वाँ विकल्प E ("प्रयास नहीं किया गया") दिखेगा, जिसका मान 'NA' होगा।
 *  - 5-विकल्प पुराने TRE 1–3 प्रश्न (जिनमें E = "उपर्युक्त में से कोई नहीं" वास्तविक उत्तर हो सकता है):
 *      A–E सभी वास्तविक उत्तर विकल्पों के रूप में दिखेंगे, और अलग से सुरक्षित स्किप बटन ('NA') मिलेगा।
 *
 * mode:
 *  - 'tre4': सही = +1, गलत = −1/3, 'NA' (प्रयास नहीं किया गया) = 0, बिल्कुल खाली (null/'') = −1/3
 *  - 'tre3': सही = +1, गलत / 'NA' / खाली = 0 (बिना नेगेटिव मार्किंग अभ्यास)
 */

export const OPTION_NOT_ATTEMPTED = 'NA';
export const PENALTY = 1 / 3;

export const EXAM_LEVELS = {
  tgt: {
    id: 'tgt',
    label: 'TGT (कक्षा 9–10 • सामाजिक विज्ञान)',
    shortLabel: 'TGT 9–10 • इतिहास + राजनीति',
    part1Count: 30,
    part2Count: 40,
    part3Count: 80,
    meritMax: 120,
    totalQuestions: 150,
    durationMinutes: 150,
  },
  middle: {
    id: 'middle',
    label: 'Middle (कक्षा 6–8)',
    shortLabel: 'Middle • कक्षा 6–8',
    part1Count: 30,
    part2Count: 40,
    part3Count: 80,
    meritMax: 120,
    totalQuestions: 150,
    durationMinutes: 150,
  },
  pgt: {
    id: 'pgt',
    label: 'PGT (कक्षा 11–12)',
    shortLabel: 'PGT • कक्षा 11–12',
    part1Count: 30,
    part2Count: 40,
    part3Count: 80,
    meritMax: 120,
    totalQuestions: 150,
    durationMinutes: 150,
  },
  prt: {
    id: 'prt',
    label: 'PRT (कक्षा 1–5)',
    shortLabel: 'PRT • कक्षा 1–5',
    part1Count: 30,
    part2Count: 120,
    part3Count: 0,
    meritMax: 120,
    totalQuestions: 150,
    durationMinutes: 150,
  },
};

export const CATEGORY_CUTOFFS = {
  UR: { label: 'सामान्य (UR)', percent: 40 },
  BC: { label: 'पिछड़ा वर्ग (BC)', percent: 36.5 },
  EBC: { label: 'अत्यंत पिछड़ा वर्ग (EBC)', percent: 34 },
  SC_ST_W_PWD: { label: 'SC / ST / महिला / दिव्यांग', percent: 32 },
};

export const PART1_QUALIFYING_PERCENT = 30;

export function round2(val) {
  return Math.round((val + Number.EPSILON) * 100) / 100;
}

export function fmtScore(num) {
  return Number(num).toFixed(2).replace(/\.00$/, '');
}

/**
 * Normalize legacy 'E' skip sentinel vs real 'E' answer option
 */
export function hasOriginalOptionE(q) {
  return Boolean(q && q.options && Object.prototype.hasOwnProperty.call(q.options, 'E') && q.options.E);
}

export function calculateSectionScore(questions, answers = {}, mode = 'tre4') {
  let correct = 0;
  let wrong = 0;
  let skippedE = 0;
  let blank = 0;
  const wrongIds = [];
  const blankIds = [];

  for (const q of questions) {
    const picked = answers[q.id] ?? null;
    if (picked === null || picked === '') {
      blank += 1;
      blankIds.push(q.id);
    } else if (picked === OPTION_NOT_ATTEMPTED) {
      skippedE += 1;
    } else if (picked === 'E' && !hasOriginalOptionE(q)) {
      // Backwards compatibility when a 4-option question stores 'E' for Not Attempted
      skippedE += 1;
    } else if (picked === q.answer) {
      correct += 1;
    } else {
      wrong += 1;
      wrongIds.push(q.id);
    }
  }

  const wrongPenalty = mode === 'tre4' ? wrong * PENALTY : 0;
  const blankPenalty = mode === 'tre4' ? blank * PENALTY : 0;
  const netScore = round2(correct - wrongPenalty - blankPenalty);
  const attempted = correct + wrong;
  const accuracy = attempted > 0 ? Math.round((correct / attempted) * 100) : 0;
  const maxScore = questions.length;
  const percent = maxScore > 0 ? round2((netScore / maxScore) * 100) : 0;

  return {
    total: maxScore,
    correct,
    wrong,
    skippedE,
    blank,
    attempted,
    wrongPenalty: round2(wrongPenalty),
    blankPenalty: round2(blankPenalty),
    netScore,
    percent,
    accuracy,
    wrongIds,
    blankIds,
  };
}

export function evaluateMockTest(questions, answers = {}, options = {}) {
  const { mode = 'tre4', category = 'UR' } = options;

  const part1Questions = questions.filter((q) => q.part === 1);
  const meritQuestions = questions.filter((q) => q.part !== 1);

  const part1 = part1Questions.length > 0
    ? calculateSectionScore(part1Questions, answers, mode)
    : null;
  const merit = meritQuestions.length > 0
    ? calculateSectionScore(meritQuestions, answers, mode)
    : null;
  const overall = calculateSectionScore(questions, answers, mode);

  const cutoffInfo = CATEGORY_CUTOFFS[category] || CATEGORY_CUTOFFS.UR;

  const part1QualifyingMarks = part1
    ? round2((part1.total * PART1_QUALIFYING_PERCENT) / 100)
    : 0;
  const part1Qualified = part1 ? part1.netScore >= part1QualifyingMarks : true;

  const meritMinMarks = merit
    ? round2((merit.total * cutoffInfo.percent) / 100)
    : round2((overall.total * cutoffInfo.percent) / 100);
  const meritQualified = merit
    ? merit.netScore >= meritMinMarks
    : overall.netScore >= meritMinMarks;

  return {
    mode,
    category,
    cutoffInfo,
    part1,
    part1QualifyingMarks,
    part1Qualified,
    merit,
    meritMinMarks,
    meritQualified,
    overall,
  };
}

/**
 * Validate imported custom questions JSON array (supports both A-D and A-E book format)
 */
export function validateQuestionImport(raw) {
  let list = raw;
  if (typeof raw === 'string') {
    list = JSON.parse(raw);
  }
  if (!Array.isArray(list)) {
    throw new Error('JSON एक array [...] होना चाहिए।');
  }

  const validAnswers = new Set(['A', 'B', 'C', 'D', 'E']);
  const cleaned = [];

  for (let i = 0; i < list.length; i++) {
    const item = list[i];
    if (!item || typeof item !== 'object') {
      throw new Error(`प्रश्न #${i + 1}: अमान्य ऑब्जेक्ट।`);
    }
    if (!item.question || typeof item.question !== 'string') {
      throw new Error(`प्रश्न #${i + 1}: "question" टेक्स्ट आवश्यक है।`);
    }
    if (!item.options || typeof item.options !== 'object') {
      throw new Error(`प्रश्न #${i + 1}: "options" आवश्यक हैं।`);
    }
    const opts = {};
    for (const k of ['A', 'B', 'C', 'D', 'E']) {
      if (item.options[k] && typeof item.options[k] === 'string' && item.options[k].trim()) {
        opts[k] = item.options[k].trim();
      }
    }
    if (Object.keys(opts).length < 2) {
      throw new Error(`प्रश्न #${i + 1}: कम से कम 2 विकल्प आवश्यक हैं।`);
    }
    const ans = String(item.answer || '').toUpperCase().trim();
    if (!validAnswers.has(ans) || !opts[ans]) {
      throw new Error(`प्रश्न #${i + 1}: "answer" (${ans}) दिए गए विकल्पों में से एक होना चाहिए।`);
    }

    const ch = item.chapter ? String(item.chapter).trim() : 'कस्टम / इम्पोर्टेड अध्याय';
    let subj = item.subject ? String(item.subject).trim() : '';
    if (!subj) {
      if (ch.includes('राजनीति') || ch.includes('लोकतांत्रिक')) subj = 'polity';
      else if (ch.includes('इतिहास')) subj = 'history';
      else if (ch.includes('सामान्य अध्ययन')) subj = 'gs';
      else subj = 'custom';
    }

    cleaned.push({
      id: item.id ? String(item.id) : `custom-${Date.now()}-${i}`,
      part: [1, 2, 3].includes(Number(item.part)) ? Number(item.part) : (subj === 'gs' ? 2 : 3),
      subject: subj,
      group: 'custom',
      chapter: ch,
      topic: item.topic ? String(item.topic).trim() : ch,
      subtopic: item.subtopic ? String(item.subtopic).trim() : (item.topic ? String(item.topic).trim() : ch),
      difficulty: ['easy', 'medium', 'hard'].includes(String(item.difficulty || '').toLowerCase())
        ? String(item.difficulty).toLowerCase()
        : 'medium',
      sectionOrder: Number.isFinite(Number(item.sectionOrder)) ? Number(item.sectionOrder) : 900,
      order: Number.isFinite(Number(item.order)) ? Number(item.order) : i + 1,
      examYear: item.examYear ? String(item.examYear).trim() : '',
      ncertRef: item.ncertRef ? String(item.ncertRef).trim() : '',
      question: item.question.trim(),
      options: opts,
      answer: ans,
      explanation: item.explanation ? String(item.explanation).trim() : 'व्याख्या उपलब्ध नहीं है।',
      keyFacts: Array.isArray(item.keyFacts) ? item.keyFacts : [],
      isCustom: true,
    });
  }

  return cleaned;
}

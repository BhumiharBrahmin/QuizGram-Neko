/**
 * बिना-दोहराव (Anti-Repetition / Deduplication) इंजन
 * हिंदी (देवनागरी) व English प्रश्नों को फ़िंगरप्रिंट + Jaccard समानता से जाँचता है
 * ताकि पुस्तक के 1,986 प्रश्नों और पहले बने AI टेस्ट प्रश्नों में से कोई भी दोबारा न आए।
 */

const STOPWORDS = new Set([
  'का', 'की', 'के', 'को', 'में', 'से', 'पर', 'और', 'या', 'तथा', 'एवं', 'है', 'हैं', 'था', 'थी', 'थे',
  'होता', 'होती', 'होते', 'गया', 'गई', 'गए', 'किया', 'किए', 'कि', 'जो', 'इस', 'उस', 'ये', 'वे', 'यह', 'वह',
  'एक', 'ने', 'भी', 'ही', 'नहीं', 'कौन', 'क्या', 'कब', 'कहाँ', 'क्यों', 'किस', 'किसने', 'किसके', 'कितने',
  'निम्न', 'निम्नलिखित', 'नीचे', 'दिए', 'सही', 'गलत', 'कथन', 'उत्तर', 'चुनिए', 'चुनें', 'बताइए', 'अनुसार',
  'संदर्भ', 'कौनसा', 'कौनसी', 'द्वारा', 'लिए', 'साथ', 'बाद', 'पहले', 'बीपीएससी', 'प्रश्न', 'विकल्प',
  'the', 'is', 'are', 'was', 'were', 'of', 'in', 'to', 'for', 'and', 'or', 'on', 'at', 'by', 'with',
  'which', 'what', 'who', 'when', 'where', 'following', 'correct', 'statement', 'from', 'that', 'this',
  'an', 'a', 'as', 'be', 'it', 'its', 'not',
]);

export function normalizeQuestionText(raw) {
  return String(raw || '')
    .toLowerCase()
    .replace(/^\s*(q\.?\s*\d+[\.\):\-]?|\d+[\.\):\-])\s*/i, '')
    .replace(/[।॥,;:!?'"“”‘’()\[\]{}\-–—_/\\|`~@#$%^&*+=<>•·]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export function hashText(str) {
  const s = normalizeQuestionText(str);
  let h = 0x811c9dc5;
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  return (h >>> 0).toString(16).padStart(8, '0');
}

export function extractTokens(raw) {
  const norm = normalizeQuestionText(raw);
  if (!norm) return new Set();
  const out = new Set();
  for (const part of norm.split(' ')) {
    if (part.length < 2) continue;
    if (STOPWORDS.has(part)) continue;
    out.add(part);
  }
  return out;
}

export function jaccardSimilarity(setA, setB) {
  if (!setA.size || !setB.size) return 0;
  let inter = 0;
  const [small, large] = setA.size <= setB.size ? [setA, setB] : [setB, setA];
  for (const tok of small) {
    if (large.has(tok)) inter += 1;
  }
  const union = setA.size + setB.size - inter;
  return union === 0 ? 0 : inter / union;
}

export function overlapRatio(setA, setB) {
  if (!setA.size || !setB.size) return 0;
  let inter = 0;
  const [small, large] = setA.size <= setB.size ? [setA, setB] : [setB, setA];
  for (const tok of small) {
    if (large.has(tok)) inter += 1;
  }
  return { ratio: inter / small.size, inter };
}

/**
 * Create a fast deduplication index from bundled questions + previously generated AI history
 */
export function buildDedupIndex(existingQuestions = [], seenHistory = []) {
  const hashes = new Set();
  const norms = new Set();
  const tokenLists = [];

  const addRaw = (text, knownHash = '') => {
    const norm = normalizeQuestionText(text);
    if (!norm || norm.length < 6) return;
    const h = knownHash || hashText(norm);
    hashes.add(h);
    norms.add(norm);
    const toks = extractTokens(norm);
    if (toks.size >= 3) tokenLists.push(toks);
  };

  for (const q of existingQuestions) {
    if (q && q.question) addRaw(q.question);
  }
  for (const item of seenHistory) {
    if (!item) continue;
    if (typeof item === 'string') addRaw(item);
    else addRaw(item.stem || item.question || '', item.h || '');
  }

  return { hashes, norms, tokenLists };
}

export function isDuplicateQuestion(questionText, index) {
  const norm = normalizeQuestionText(questionText);
  if (!norm || norm.length < 6) return true;
  const h = hashText(norm);
  if (index.hashes.has(h) || index.norms.has(norm)) return true;

  const toks = extractTokens(norm);
  if (toks.size < 3) return false;

  for (let i = 0; i < index.tokenLists.length; i++) {
    const existing = index.tokenLists[i];
    // Fast size bound skip: Jaccard cannot reach 0.62 if size ratios differ too much
    const minSz = Math.min(toks.size, existing.size);
    const maxSz = Math.max(toks.size, existing.size);
    if (minSz / maxSz >= 0.48) {
      if (jaccardSimilarity(toks, existing) >= 0.62) return true;
    }
    const { ratio, inter } = overlapRatio(toks, existing);
    if (inter >= 5 && ratio >= 0.82) return true;
  }
  return false;
}

export function registerQuestionInIndex(questionText, index) {
  const norm = normalizeQuestionText(questionText);
  if (!norm) return;
  index.hashes.add(hashText(norm));
  index.norms.add(norm);
  const toks = extractTokens(norm);
  if (toks.size >= 3) index.tokenLists.push(toks);
}

/**
 * Filter candidate questions against dedupIndex and intra-batch duplicates.
 */
export function filterUniqueQuestions(candidates, index) {
  const accepted = [];
  let rejected = 0;

  for (const q of candidates || []) {
    if (!q || !q.question || isDuplicateQuestion(q.question, index)) {
      rejected += 1;
      continue;
    }
    registerQuestionInIndex(q.question, index);
    accepted.push(q);
  }
  return { accepted, rejected };
}

/**
 * Compact digest of recent stems & subtopics sent inside Gemini prompt so the LLM proactively avoids repeats
 */
export function buildForbiddenDigest(seenHistory = [], sessionStems = [], maxItems = 60) {
  const recent = [];
  for (let i = sessionStems.length - 1; i >= 0 && recent.length < 25; i--) {
    recent.push(String(sessionStems[i]).slice(0, 68));
  }
  for (let i = 0; i < seenHistory.length && recent.length < maxItems; i++) {
    const item = seenHistory[i];
    const txt = typeof item === 'string' ? item : (item?.stem || item?.subtopic || '');
    if (txt) recent.push(String(txt).slice(0, 68));
  }
  return [...new Set(recent)].slice(0, maxItems);
}

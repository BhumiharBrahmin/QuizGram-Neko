/**
 * परिणाम एवं गहरा विश्लेषण स्क्रीन — हर प्रश्न की विस्तृत व्याख्या, उप-विषय हीटमैप,
 * कठिनाई स्तर विश्लेषण, समय प्रबंधन, नेगेटिव मार्किंग ऑडिट, TTS व AI PDF रिपोर्ट एक्सपोर्ट!
 */

import { fmtScore, OPTION_NOT_ATTEMPTED, hasOriginalOptionE, round2 } from '../scoring.js';
import { getSubjectShort, getSubjectBadge, escapeHtml } from '../data/repository.js';
import { formatSeconds } from '../quiz-engine.js';
import { store } from '../store.js';
import { toggleSpeak, stopSpeaking } from '../services/voice.js';
import { createAiPdfRecord, openAiPdfRecord } from '../services/pdf-export.js';

let reviewFilter = 'all';
let reviewSubjFilter = 'all';
let reviewLimit = 50;

export function renderResult(container, ctx, actions) {
  const { title, questions, answers, evaluation, mode, timeSpent = {}, totalSec = 0, meta = null } = ctx;
  const { overall, part1, part1QualifyingMarks, part1Qualified, merit, meritMinMarks, meritQualified, cutoffInfo } = evaluation;

  // Subject breakdown + Subtopic heatmap + Difficulty breakdown
  const subjMap = new Map();
  const topicMap = new Map();
  const diffMap = {
    easy: { label: 'सरल (Easy)', total: 0, correct: 0, wrong: 0 },
    medium: { label: 'मध्यम (Medium)', total: 0, correct: 0, wrong: 0 },
    hard: { label: 'कठिन (Hard)', total: 0, correct: 0, wrong: 0 },
  };

  for (const q of questions) {
    const picked = answers[q.id];
    const isNA = picked === OPTION_NOT_ATTEMPTED || (picked === 'E' && !hasOriginalOptionE(q));
    const isBlank = !picked;
    const isCorrect = !isBlank && !isNA && picked === q.answer;
    const isWrong = !isBlank && !isNA && picked !== q.answer;

    // Subject
    const s = q.subject || 'gs';
    if (!subjMap.has(s)) subjMap.set(s, { total: 0, correct: 0, wrong: 0, skipped: 0, blank: 0, sec: 0 });
    const row = subjMap.get(s);
    row.total += 1;
    row.sec += Number(timeSpent[q.id] || 0);
    if (isBlank) row.blank += 1;
    else if (isNA) row.skipped += 1;
    else if (isCorrect) row.correct += 1;
    else row.wrong += 1;

    // Subtopic / Chapter Heatmap
    const tp = String(q.subtopic || q.topic || q.chapter || getSubjectShort(s)).slice(0, 32);
    if (!topicMap.has(tp)) topicMap.set(tp, { topic: tp, total: 0, correct: 0, wrong: 0, blank: 0 });
    const tRow = topicMap.get(tp);
    tRow.total += 1;
    if (isCorrect) tRow.correct += 1;
    else if (isWrong) tRow.wrong += 1;
    else if (isBlank) tRow.blank += 1;

    // Difficulty
    const dKey = ['easy', 'medium', 'hard'].includes(q.difficulty) ? q.difficulty : 'medium';
    diffMap[dKey].total += 1;
    if (isCorrect) diffMap[dKey].correct += 1;
    else if (isWrong) diffMap[dKey].wrong += 1;
  }

  const weakTopics = [...topicMap.values()]
    .map((t) => ({ ...t, pct: t.total > 0 ? Math.round((t.correct / t.total) * 100) : 0 }))
    .sort((a, b) => a.pct - b.pct || (b.wrong + b.blank) - (a.wrong + a.blank));

  const weakOnly = weakTopics.filter((t) => t.pct < 55 && (t.wrong + t.blank) > 0).slice(0, 6);
  const strongOnly = weakTopics.filter((t) => t.pct >= 75 && t.correct > 0).slice(-5).reverse();

  const savedBySkipE = mode === 'tre4' ? round2(overall.skippedE * (1 / 3)) : 0;
  const avgSec = questions.length > 0 && totalSec > 0 ? Math.round(totalSec / questions.length) : 0;

  let strategyInsight = 'संतुलित प्रदर्शन! नियमित मॉक व गलत प्रश्नों का दोहराव जारी रखें।';
  if (mode === 'tre4' && overall.blank >= 3) {
    strategyInsight = `सावधान: आपने ${overall.blank} प्रश्न बिल्कुल खाली छोड़े जिससे −${fmtScore(overall.blankPenalty)} अंक कटे। इन्हें "प्रयास नहीं किया गया (E)" चुनें!`;
  } else if (overall.accuracy < 60 && overall.wrong >= 5) {
    strategyInsight = `अनुमान (Tukke) कम करें: ${overall.wrong} गलत उत्तरों से −${fmtScore(overall.wrongPenalty)} अंक कटे। संदिग्ध प्रश्नों पर सुरक्षित स्किप (E) चुनें।`;
  } else if (overall.accuracy >= 80 && overall.skippedE > 0) {
    strategyInsight = `शानदार सटीकता (${overall.accuracy}%)! आपने सुरक्षित स्किप से ~${fmtScore(savedBySkipE)} अंक बचाए।`;
  }

  const wrongOrBlankQuestions = questions.filter((q) => {
    const p = answers[q.id];
    if (!p) return true;
    if (p === OPTION_NOT_ATTEMPTED || (p === 'E' && !hasOriginalOptionE(q))) return false;
    return p !== q.answer;
  });

  function buildAnalysisReportText() {
    const lines = [
      `# परीक्षा विश्लेषण रिपोर्ट: ${title}`,
      `स्कोर: ${fmtScore(overall.netScore)} / ${overall.total} (${overall.percent}%) | एक्यूरेसी: ${overall.accuracy}%`,
      `सही: ${overall.correct} | गलत: ${overall.wrong} (−${fmtScore(overall.wrongPenalty)}) | सुरक्षित स्किप: ${overall.skippedE} | खाली: ${overall.blank} (−${fmtScore(overall.blankPenalty)})`,
      `समय: ${totalSec > 0 ? formatSeconds(totalSec) : 'N/A'} | औसतन: ${avgSec} सेकंड/प्रश्न`,
      `रणनीति सुझाव: ${strategyInsight}`,
      '',
      '## विषयवार प्रदर्शन',
      ...[...subjMap.entries()].map(([s, r]) => `• ${getSubjectShort(s)}: ${r.correct}/${r.total} सही (${Math.round((r.correct / Math.max(1, r.total)) * 100)}%) | गलत ${r.wrong} | खाली ${r.blank}`),
      '',
    ];
    if (weakOnly.length > 0) {
      lines.push('## कमज़ोर विषय (तुरंत दोहराएँ)');
      weakOnly.forEach((w) => lines.push(`• ${w.topic}: ${w.correct}/${w.total} सही (${w.pct}%)`));
      lines.push('');
    }
    lines.push('## गलत एवं महत्वपूर्ण प्रश्नों की विस्तृत व्याख्या');
    const detailQs = wrongOrBlankQuestions.length > 0 ? wrongOrBlankQuestions : questions.slice(0, 30);
    detailQs.slice(0, 60).forEach((q, idx) => {
      lines.push(`### प्रश्न ${idx + 1}: ${q.question}`);
      lines.push(`उत्तर: (${q.answer}) ${q.options?.[q.answer] || ''}`);
      lines.push(`व्याख्या: ${q.explanation || 'उपलब्ध नहीं'}`);
      if (q.ncertRef) lines.push(`• संदर्भ: ${q.ncertRef}`);
      lines.push('');
    });
    return lines.join('\n');
  }

  function renderReviewList() {
    const filtered = questions.filter((q) => {
      if (reviewSubjFilter !== 'all' && q.subject !== reviewSubjFilter) return false;
      const p = answers[q.id];
      const isNA = p === OPTION_NOT_ATTEMPTED || (p === 'E' && !hasOriginalOptionE(q));
      const isBlank = !p;
      const isCorrect = !isBlank && !isNA && p === q.answer;
      const isWrong = !isBlank && !isNA && p !== q.answer;

      if (reviewFilter === 'wrong') return isWrong;
      if (reviewFilter === 'blank') return isBlank;
      if (reviewFilter === 'correct') return isCorrect;
      if (reviewFilter === 'skipped') return isNA;
      return true;
    });

    if (filtered.length === 0) {
      return `<p class="muted" style="text-align:center;padding:18px 0;font-size:0.86rem;">इस फ़िल्टर में कोई प्रश्न नहीं है।</p>`;
    }

    const slice = filtered.slice(0, reviewLimit);
    const cardsHtml = slice.map((q, idx) => {
      const p = answers[q.id];
      const isNA = p === OPTION_NOT_ATTEMPTED || (p === 'E' && !hasOriginalOptionE(q));
      const isBlank = !p;
      const isCorrect = !isBlank && !isNA && p === q.answer;
      const qSec = Number(timeSpent[q.id] || 0);

      const statusBadge = isCorrect
        ? '<span class="badge badge--success">सही (+1)</span>'
        : isNA
          ? '<span class="badge badge--amber">स्किप (0)</span>'
          : isBlank
            ? `<span class="badge badge--danger">खाली (${mode === 'tre4' ? '−1/3' : '0'})</span>`
            : `<span class="badge badge--danger">गलत (${mode === 'tre4' ? '−1/3' : '0'})</span>`;

      const optKeys = ['A', 'B', 'C', 'D', 'E'].filter((k) => q.options && q.options[k]);
      const optsHtml = optKeys.map((k) => {
        const cls = ['review-opt'];
        if (k === q.answer) cls.push('review-opt--correct');
        else if (!isBlank && !isNA && p === k && k !== q.answer) cls.push('review-opt--wrong');
        return `<div class="${cls.join(' ')}"><strong class="num">${k}.</strong> <span>${escapeHtml(q.options[k])}</span></div>`;
      }).join('');

      const facts = Array.isArray(q.keyFacts) && q.keyFacts.length > 0
        ? `<ul style="margin:6px 0 0;padding-left:18px;font-size:0.8rem;">${q.keyFacts.map((f) => `<li>${escapeHtml(f)}</li>`).join('')}</ul>`
        : '';

      return `
        <div class="card stack-sm">
          <div class="row-between wrap">
            <div class="row wrap" style="gap:6px;">
              <span class="badge ${getSubjectBadge(q.subject)}">${escapeHtml(getSubjectShort(q.subject))}</span>
              ${q.difficulty ? `<span class="badge">${q.difficulty === 'hard' ? 'कठिन' : (q.difficulty === 'easy' ? 'सरल' : 'मध्यम')}</span>` : ''}
              ${qSec > 0 ? `<span class="muted num" style="font-size:0.72rem;">⏱ ${qSec} से.</span>` : ''}
            </div>
            <div class="row" style="gap:6px;">
              ${statusBadge}
            </div>
          </div>

          <p style="font-size:0.94rem;font-weight:700;line-height:1.55;">
            <span class="num" style="color:var(--accent);">Q${idx + 1}.</span> ${escapeHtml(q.question)}
          </p>

          <div class="review-opts">${optsHtml}</div>

          <p class="secondary" style="font-size:0.8rem;">
            आपका उत्तर: <strong>${isBlank ? 'बिल्कुल खाली छोड़ा' : (isNA ? 'सुरक्षित स्किप (E/NA)' : `${p}`)}</strong>
            • सही उत्तर: <strong style="color:var(--success);">${q.answer}</strong>
            ${q.ncertRef ? ` • संदर्भ: <em>${escapeHtml(q.ncertRef)}</em>` : ''}
          </p>

          <div class="explanation-box ${isCorrect ? 'explanation-box--success' : (isNA ? 'explanation-box--amber' : 'explanation-box--danger')}" style="font-size:0.85rem;">
            <div class="row-between wrap" style="margin-bottom:3px;">
              <strong>विस्तृत व्याख्या:</strong>
              <button type="button" class="tts-btn" data-speak-res="${escapeHtml(q.id)}">🔊 सुनें</button>
            </div>
            <p>${escapeHtml(q.explanation || 'व्याख्या उपलब्ध नहीं है।')}</p>
            ${facts}
          </div>

          <div class="row wrap" style="gap:6px;">
            <button type="button" class="btn btn--outline btn--sm" data-ai-res="${escapeHtml(q.id)}">✨ AI से और गहराई से समझें</button>
          </div>
        </div>
      `;
    }).join('');

    const moreBtn = filtered.length > reviewLimit
      ? `<button type="button" class="btn btn--secondary btn--full" id="showMoreReviewBtn">बाकी ${filtered.length - reviewLimit} और प्रश्न दिखाएँ ↓</button>`
      : '';

    return `<div class="stack">${cardsHtml}${moreBtn}</div>`;
  }

  function paint() {
    container.innerHTML = `
      <div class="stack-lg view-enter">
        <div class="row-between wrap">
          <div>
            <h1 class="page-title">गहन परीक्षा विश्लेषण</h1>
            <p class="page-lead">${escapeHtml(title)}</p>
          </div>
          <div class="row wrap">
            <button type="button" class="btn btn--outline btn--sm" id="resNewAiMockBtn">✨ नया बिना-दोहराव टेस्ट</button>
            <button type="button" class="btn btn--secondary btn--sm" id="resHomeBtn">होम</button>
          </div>
        </div>

        <!-- Score Hero + Strategy Insight -->
        <div class="grid-home-hero">
          <section class="score-hero stack-sm" style="display:flex;flex-direction:column;justify-content:center;">
            <div class="row wrap" style="justify-content:center;gap:6px;">
              ${meta?.isAiMock ? `<span class="badge badge--info">✓ ${meta.total} अनूठे AI प्रश्न • ${meta.rejectedDuplicates || 0} दोहराव रोके गए</span>` : ''}
              ${totalSec > 0 ? `<span class="badge num">कुल समय: ${formatSeconds(totalSec)} (${avgSec} से./प्र.)</span>` : ''}
            </div>
            <div class="score-hero__big">${fmtScore(overall.netScore)} <span style="font-size:1.15rem;color:var(--text-muted);">/ ${overall.total}</span></div>
            <p class="secondary" style="font-size:0.9rem;">
              सटीकता: <strong class="num">${overall.accuracy}%</strong> • शुद्ध प्रतिशत: <strong class="num">${overall.percent}%</strong>
            </p>
            <div class="row wrap" style="justify-content:center;margin-top:6px;">
              ${part1 ? `<span class="badge ${part1Qualified ? 'badge--success' : 'badge--danger'}">
                भाग I भाषा: ${part1Qualified ? 'उत्तीर्ण ✓' : 'अनुत्तीर्ण'} (${fmtScore(part1.netScore)}/${part1.total}, न्यून. ${fmtScore(part1QualifyingMarks)})
              </span>` : ''}
              <span class="badge ${meritQualified ? 'badge--success' : 'badge--amber'}">
                ${escapeHtml(cutoffInfo.label)} कटऑफ (${cutoffInfo.percent}%): ${meritQualified ? 'पार ✓' : `न्यून. ${fmtScore(meritMinMarks)}`}
              </span>
            </div>
          </section>

          <section class="card stack-sm" style="justify-content:center;">
            <h2 class="section-title">अंक गणित एवं रणनीति ऑडिट</h2>
            <div class="stat-grid-4" style="grid-template-columns:repeat(2,1fr);">
              <div class="stat-box">
                <span class="stat-box__val" style="color:var(--success);">+${overall.correct}</span>
                <span class="stat-box__lbl">सही उत्तर</span>
              </div>
              <div class="stat-box">
                <span class="stat-box__val" style="color:var(--danger);">−${fmtScore(overall.wrongPenalty)}</span>
                <span class="stat-box__lbl">${overall.wrong} गलत उत्तर</span>
              </div>
              <div class="stat-box">
                <span class="stat-box__val" style="color:var(--amber);">${overall.skippedE}</span>
                <span class="stat-box__lbl">स्किप E (~${fmtScore(savedBySkipE)} बचे)</span>
              </div>
              <div class="stat-box">
                <span class="stat-box__val" style="color:${overall.blank > 0 && mode === 'tre4' ? 'var(--danger)' : 'var(--text-primary)'};">−${fmtScore(overall.blankPenalty)}</span>
                <span class="stat-box__lbl">${overall.blank} बिल्कुल खाली</span>
              </div>
            </div>
            <div class="info-box" style="font-size:0.81rem;">
              <strong>स्मार्ट सुझाव:</strong> ${escapeHtml(strategyInsight)}
            </div>
          </section>
        </div>

        <!-- Smart Next Actions -->
        <div class="grid-cards-3">
          ${wrongOrBlankQuestions.length > 0 ? `
            <button type="button" class="btn btn--primary" id="retryWrongBtn">
              गलत व खाली (${wrongOrBlankQuestions.length}) फिर हल करें →
            </button>
          ` : `<button type="button" class="btn btn--primary" id="resRepeatAllBtn">पूरा टेस्ट फिर से अभ्यास करें →</button>`}
          <button type="button" class="btn btn--outline" id="saveReportPdfBtn">
            📄 विश्लेषण रिपोर्ट PDF सेव करें
          </button>
          <button type="button" class="btn btn--secondary" id="weakTopicPdfBtn">
            ✨ कमज़ोर विषयों से AI नोट्स PDF
          </button>
        </div>

        <!-- Analytics Grid: Subject Bars + Difficulty + Heatmap -->
        <div class="grid-bento-2">
          <section class="card stack-sm">
            <h2 class="section-title">विषयवार प्रदर्शन एवं समय</h2>
            ${[...subjMap.entries()].map(([subj, r]) => {
              const pct = r.total > 0 ? Math.round((r.correct / r.total) * 100) : 0;
              const avgS = r.total > 0 && r.sec > 0 ? `${Math.round(r.sec / r.total)} से./प्र.` : '';
              return `
                <div class="bar-row">
                  <div class="bar-row__meta wrap">
                    <span style="font-weight:700;">${escapeHtml(getSubjectShort(subj))}</span>
                    <span class="num muted">${r.correct}/${r.total} (${pct}%) • गलत ${r.wrong}${avgS ? ` • ${avgS}` : ''}</span>
                  </div>
                  <div class="progress-track">
                    <div class="progress-fill ${pct >= 65 ? 'progress-fill--success' : (pct >= 40 ? 'progress-fill--amber' : 'progress-fill--danger')}" style="width:${pct}%"></div>
                  </div>
                </div>
              `;
            }).join('')}
          </section>

          <section class="card stack-sm">
            <h2 class="section-title">कठिनाई स्तर विश्लेषण</h2>
            ${Object.values(diffMap).filter((d) => d.total > 0).map((d) => {
              const pct = Math.round((d.correct / d.total) * 100);
              return `
                <div class="bar-row">
                  <div class="bar-row__meta">
                    <span style="font-weight:600;">${d.label}</span>
                    <span class="num muted">${d.correct}/${d.total} सही (${pct}%)</span>
                  </div>
                  <div class="progress-track">
                    <div class="progress-fill ${pct >= 65 ? 'progress-fill--success' : (pct >= 40 ? 'progress-fill--amber' : 'progress-fill--danger')}" style="width:${pct}%"></div>
                  </div>
                </div>
              `;
            }).join('')}
          </section>
        </div>

        ${(weakOnly.length > 0 || strongOnly.length > 0) ? `
          <section class="card stack-sm">
            <h2 class="section-title">उप-विषय हीटमैप (कमज़ोर बनाम मज़बूत क्षेत्र)</h2>
            <div class="heatmap-grid">
              ${weakOnly.map((w) => `<span class="heatmap-chip heatmap-chip--weak">⚠ ${escapeHtml(w.topic)} • ${w.pct}%</span>`).join('')}
              ${strongOnly.map((s) => `<span class="heatmap-chip heatmap-chip--strong">✓ ${escapeHtml(s.topic)} • ${s.pct}%</span>`).join('')}
            </div>
          </section>
        ` : ''}

        <!-- Detailed All-Question Review -->
        <section class="stack-sm">
          <div class="row-between wrap">
            <h2 class="section-title">प्रत्येक प्रश्न की विस्तृत व्याख्या एवं समीक्षा</h2>
            <select id="reviewSubjSel" class="select" style="width:auto;min-height:36px;padding:4px 10px;font-size:0.8rem;">
              <option value="all" ${reviewSubjFilter === 'all' ? 'selected' : ''}>सभी विषय</option>
              ${[...subjMap.keys()].map((s) => `<option value="${s}" ${reviewSubjFilter === s ? 'selected' : ''}>${escapeHtml(getSubjectShort(s))}</option>`).join('')}
            </select>
          </div>
          <div class="chips">
            ${[
              ['all', `सभी (${questions.length})`],
              ['wrong', `गलत (${overall.wrong})`],
              ['blank', `खाली (${overall.blank})`],
              ['skipped', `स्किप (${overall.skippedE})`],
              ['correct', `सही (${overall.correct})`],
            ].map(([id, lbl]) => `
              <button type="button" class="chip ${reviewFilter === id ? 'active' : ''}" data-rf="${id}">${lbl}</button>
            `).join('')}
          </div>
          ${renderReviewList()}
        </section>
      </div>
    `;

    container.querySelector('#resHomeBtn')?.addEventListener('click', () => { stopSpeaking(); actions.navigate('home'); });
    container.querySelector('#resNewAiMockBtn')?.addEventListener('click', () => { stopSpeaking(); actions.navigate('mock'); });
    container.querySelector('#retryWrongBtn')?.addEventListener('click', () => {
      stopSpeaking();
      actions.startCustomQuiz('गलत व खाली प्रश्नों का पुनर्अभ्यास', wrongOrBlankQuestions, 'practice');
    });
    container.querySelector('#resRepeatAllBtn')?.addEventListener('click', () => {
      stopSpeaking();
      actions.startCustomQuiz(title, questions, 'practice');
    });
    container.querySelector('#saveReportPdfBtn')?.addEventListener('click', () => {
      const rec = createAiPdfRecord({
        topic: `रिपोर्ट: ${title.slice(0, 32)}`,
        title: `विश्लेषण रिपोर्ट — ${title.slice(0, 36)}`,
        style: 'report',
        styleLabel: 'टेस्ट विश्लेषण रिपोर्ट',
        model: meta?.model || 'Analytics',
        content: buildAnalysisReportText(),
      });
      store.addAiPdf(rec);
      actions.toast('रिपोर्ट अलग "AI PDF संग्रह" में सेव हुई!');
      openAiPdfRecord(rec);
    });
    container.querySelector('#weakTopicPdfBtn')?.addEventListener('click', () => {
      const topicsText = weakOnly.length > 0
        ? weakOnly.map((w) => w.topic).join(', ')
        : 'BPSC TRE 4.0 इतिहास व राजनीति महत्वपूर्ण संशोधन';
      actions.openAiPdfWithTopic(`कमज़ोर विषय रिवीज़न: ${topicsText}`);
    });
    container.querySelector('#reviewSubjSel')?.addEventListener('change', (e) => {
      reviewSubjFilter = e.target.value;
      reviewLimit = 50;
      paint();
    });
    container.querySelectorAll('[data-rf]').forEach((b) => {
      b.addEventListener('click', () => {
        reviewFilter = b.dataset.rf;
        reviewLimit = 50;
        paint();
      });
    });
    container.querySelector('#showMoreReviewBtn')?.addEventListener('click', () => {
      reviewLimit += 60;
      paint();
    });
    container.querySelectorAll('[data-speak-res]').forEach((b) => {
      b.addEventListener('click', () => {
        const q = questions.find((x) => x.id === b.dataset.speakRes);
        if (q) toggleSpeak(`res-${q.id}`, `सही उत्तर ${q.answer}: ${q.options?.[q.answer] || ''}। व्याख्या: ${q.explanation || ''}`, b, 'hi-IN');
      });
    });
    container.querySelectorAll('[data-ai-res]').forEach((b) => {
      b.addEventListener('click', () => {
        const q = questions.find((x) => x.id === b.dataset.aiRes);
        if (q) actions.askAiForQuestion(q);
      });
    });
  }

  paint();
}

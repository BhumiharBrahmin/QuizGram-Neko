/**
 * होम स्क्रीन — BPSC TRE 4.0 प्रो एडिशन (फ़ोन व टैबलेट बेंटो ग्रिड)
 * लॉक किया हुआ निर्माता क्रेडिट ("केशव सिंह"), AI गुरु वॉइस सर्च, AI नॉन-रिपीटिंग फुल मॉक,
 * आज का स्मार्ट रिवीज़न (Spaced Repetition) और वीक-टॉपिक कोच कार्ड।
 */

import { store } from '../store.js';
import { APP_META, OFFICIAL_LINKS } from '../data/meta.js';
import { getAllQuestions, getChapters, getQuestionsByIds, getSubjectShort, escapeHtml } from '../data/repository.js';
import { CATEGORY_CUTOFFS } from '../scoring.js';

function getDaysLeft(dateStr) {
  if (!dateStr) return null;
  const target = new Date(`${dateStr}T00:00:00`);
  const now = new Date();
  now.setHours(0, 0, 0, 0);
  return Math.ceil((target - now) / (1000 * 60 * 60 * 24));
}

export function renderHome(container, actions) {
  const { profile, mistakes, activeSession, aiPdfs, aiQuestionHistory } = store.state;
  const allQ = getAllQuestions();
  const chapters = getChapters();
  const bookCount = allQ.filter((q) => q.group !== 'bonus' && q.group !== 'language' && q.group !== 'custom').length;
  const historyCnt = allQ.filter((q) => q.subject === 'history').length;
  const polityCnt = allQ.filter((q) => q.subject === 'polity').length;
  const gsCnt = allQ.filter((q) => q.subject === 'gs').length;
  const langCnt = allQ.filter((q) => q.group === 'language').length;
  const bonusCnt = allQ.filter((q) => q.group === 'bonus').length;

  const todayCount = store.getTodayCount();
  const goal = Math.max(5, Number(profile.dailyGoal) || 40);
  const goalPct = Math.min(100, Math.round((todayCount / goal) * 100));
  const streak = store.getStreakDays();
  const mistakeCount = Object.keys(mistakes).length;
  const dueIds = store.getDueReviewIds();
  const weakest = store.getWeakestSubject();
  const daysLeft = getDaysLeft(profile.examDate);
  const cutoff = CATEGORY_CUTOFFS[profile.category] || CATEGORY_CUTOFFS.UR;
  const focus = store.getTodayFocusStats();
  const isOnline = navigator.onLine;

  const modeBadge = profile.examMode === 'tre4'
    ? 'TRE 4.0 नियम: −1/3 गलत/खाली • NA सुरक्षित'
    : 'TRE 3.0 अभ्यास: बिना नेगेटिव मार्किंग';

  container.innerHTML = `
    <div class="stack-lg view-enter">
      <!-- Top Bento Grid: Hero Welcome | Daily Progress & Focus -->
      <div class="grid-home-hero">
        <section class="hero-card" style="display:flex;flex-direction:column;justify-content:space-between;">
          <div>
            <p class="hero-card__eyebrow">नमस्ते, ${escapeHtml(profile.name)} • वर्ग 9–10 (TGT)</p>
            <h1 class="hero-card__title">BPSC TRE 4.0 सामाजिक विज्ञान तैयारी</h1>
            <div class="hero-card__meta">
              <span class="badge" style="background:rgba(255,255,255,0.2);color:#fff;">
                ${escapeHtml(allQ.length.toLocaleString('en-IN'))} प्रश्न
              </span>
              <span class="badge" style="background:rgba(255,255,255,0.2);color:#fff;">
                ${daysLeft !== null && daysLeft >= 0 ? `लक्ष्य: ${daysLeft} दिन शेष` : 'परीक्षा तिथि सेट करें'}
              </span>
              <span class="badge" style="background:rgba(255,255,255,0.2);color:#fff;">
                ${isOnline ? '● ऑनलाइन' : '○ ऑफलाइन'}
              </span>
            </div>
          </div>

          <div class="hero-stat-row">
            <div>
              <div class="hero-stat__val num">${todayCount}/${goal}</div>
              <div class="hero-stat__lbl">आज का लक्ष्य (${goalPct}%)</div>
            </div>
            <div>
              <div class="hero-stat__val num">${streak} दिन</div>
              <div class="hero-stat__lbl">लगातार स्ट्रीक</div>
            </div>
            <div>
              <div class="hero-stat__val num">${dueIds.length || mistakeCount}</div>
              <div class="hero-stat__lbl">${dueIds.length > 0 ? 'आज देय रिवीज़न' : 'गलती कॉपी'}</div>
            </div>
          </div>
        </section>

        <!-- Daily Progress + Focus Timer & Ambient Sound Card -->
        <section class="card stack-sm" style="justify-content:space-between;">
          <div class="stack-sm">
            <div class="row-between">
              <span class="section-title">आज की तैयारी व फोकस</span>
              <span class="badge badge--accent num">${goalPct}%</span>
            </div>
            <div class="progress-track" style="height:10px;">
              <div class="progress-fill ${goalPct >= 100 ? 'progress-fill--success' : ''}" style="width:${goalPct}%"></div>
            </div>
            <p class="muted" style="font-size:0.82rem;">
              कटऑफ लक्ष्य: <strong>${escapeHtml(cutoff.label)} (${cutoff.percent}%)</strong><br/>
              आज का फोकस: <strong class="num">${focus.minutes} मिनट</strong> (${focus.sessions} सत्र)
            </p>
          </div>
          <div class="quick-grid">
            <button type="button" class="btn btn--secondary btn--sm" id="openFocusTimerBtn">⏱ फोकस व साउंड</button>
            <button type="button" class="btn btn--outline btn--sm" id="homeDueRevBtn">
              ${dueIds.length > 0 ? `रिवीज़न (${dueIds.length})` : 'सिलेबस व PDF'}
            </button>
          </div>
        </section>
      </div>

      ${activeSession ? `
      <section class="card" style="border-color:var(--accent); background:var(--accent-soft);">
        <div class="row-between wrap">
          <div>
            <span class="badge badge--accent">अधूरा मॉक टेस्ट</span>
            <h2 class="section-title" style="margin-top:4px;">${escapeHtml(activeSession.title)}</h2>
            <p class="secondary" style="font-size:0.8rem;">
              ${Object.keys(activeSession.answers || {}).length}/${activeSession.questionIds.length} चिह्नित
            </p>
          </div>
          <div class="row">
            <button type="button" class="btn btn--secondary btn--sm" id="discardSessionBtn">हटाएँ</button>
            <button type="button" class="btn btn--primary btn--sm" id="resumeSessionBtn">जारी रखें →</button>
          </div>
        </div>
      </section>` : ''}

      <!-- Smart Study Coach (Weakest Subject / Spaced Repetition) -->
      ${(weakest || dueIds.length >= 3) ? `
      <section class="coach-card row-between wrap">
        <div>
          <span class="badge badge--info">🎯 स्मार्ट अध्ययन कोच</span>
          <h2 style="font-size:0.98rem;font-weight:700;margin-top:4px;">
            ${weakest
              ? `आपका सबसे कमज़ोर विषय अभी "${escapeHtml(getSubjectShort(weakest.subject))}" (${weakest.acc}% सटीकता) है`
              : `आज आपके ${dueIds.length} पुराने गलत प्रश्न दोहराव (Spaced Repetition) के लिए तैयार हैं`}
          </h2>
          <p class="muted" style="font-size:0.8rem;">
            ${weakest
              ? '10 प्रश्नों का छोटा त्वरित अभ्यास करके अपनी सटीकता तुरंत सुधारें।'
              : 'इन्हें समय पर दोहराने से परीक्षा में नेगेटिव मार्किंग कम होती है।'}
          </p>
        </div>
        <button type="button" class="btn btn--primary btn--sm" id="coachActionBtn">
          ${weakest ? `${escapeHtml(getSubjectShort(weakest.subject))} सुधारें →` : 'अभी दोहराएँ →'}
        </button>
      </section>` : ''}

      <!-- Two Feature Cards Side-by-Side on Tablet -->
      <div class="grid-bento-2">
        <!-- Gemini AI Guru & Voice Search -->
        <section class="card card--interactive stack-sm" id="homeOpenAiCard" role="button" tabindex="0" style="border-color:var(--accent);">
          <div class="row-between">
            <span class="badge badge--accent">✨ Gemini AI + वॉइस सर्च</span>
            <span style="color:var(--accent-text);font-weight:700;font-size:0.84rem;white-space:nowrap;">खोलें →</span>
          </div>
          <h2 style="font-size:1rem;font-weight:700;line-height:1.35;">बोलकर प्रश्न पूछें व टॉपिक PDF बनाएँ</h2>
          <p class="secondary" style="font-size:0.82rem;line-height:1.5;">
            माइक से बोलकर पूछें, उत्तर सुनें (TTS), और किसी भी टॉपिक से नोट्स बनाकर अलग <strong>AI PDF संग्रह (${aiPdfs.length})</strong> में जमा करें।
          </p>
        </section>

        <!-- AI Non-Repeating Full Mock Shortcut -->
        <section class="card card--interactive stack-sm" id="homeOpenAiMockCard" role="button" tabindex="0" style="border-color:var(--info);">
          <div class="row-between">
            <span class="badge badge--info">नया • बिना दोहराव</span>
            <span style="color:var(--info);font-weight:700;font-size:0.84rem;white-space:nowrap;">बनाएँ →</span>
          </div>
          <h2 style="font-size:1rem;font-weight:700;line-height:1.35;">AI फुल मॉक टेस्ट (150 Q • व्याख्या सहित)</h2>
          <p class="secondary" style="font-size:0.82rem;line-height:1.5;">
            हर बार बिल्कुल नए प्रश्न (<strong>${aiQuestionHistory.length}</strong> पुराने AI प्रश्नों से दोहराव-जाँच), विस्तृत व्याख्या और गहरा विश्लेषण रिपोर्ट।
          </p>
        </section>
      </div>

      <!-- Primary Offline Quick Mocks -->
      <section class="card stack-sm">
        <div class="row-between wrap">
          <h2 class="section-title">त्वरित ऑफलाइन मॉक व अभ्यास</h2>
          <span class="badge badge--amber">${escapeHtml(profile.examMode === 'tre4' ? '−1/3 नियम' : '0 नेगेटिव')}</span>
        </div>
        <div class="grid-cards-3" style="gap:10px;">
          <button type="button" class="btn btn--primary" id="startFull150Btn">पूर्ण मॉक (150 Q)</button>
          <button type="button" class="btn btn--secondary" id="startMerit120Btn">TGT मुख्य (120 Q)</button>
          <button type="button" class="btn btn--outline" id="resumeLastChapterBtn">पिछला अध्याय →</button>
        </div>
      </section>

      <!-- Subject Quick Practice (4 across on Tablets!) -->
      <section class="stack-sm">
        <div class="section-head">
          <h2 class="section-title">विषयवार त्वरित प्रैक्टिस</h2>
          <button type="button" class="muted" style="font-size:0.84rem;font-weight:600;color:var(--accent-text);" id="seeAllChaptersBtn">
            सभी ${chapters.length} अध्याय →
          </button>
        </div>
        <div class="grid-subject-4">
          <button type="button" class="subject-tile" data-quick="history">
            <span class="badge badge--amber" style="align-self:flex-start;">भाग III</span>
            <span class="subject-tile__title">इतिहास</span>
            <span class="subject-tile__meta num">${historyCnt} प्रश्न • TRE + SCERT</span>
          </button>
          <button type="button" class="subject-tile" data-quick="polity">
            <span class="badge badge--success" style="align-self:flex-start;">भाग III</span>
            <span class="subject-tile__title">राजनीति विज्ञान</span>
            <span class="subject-tile__meta num">${polityCnt} प्रश्न • NCERT + Set</span>
          </button>
          <button type="button" class="subject-tile" data-quick="gs">
            <span class="badge badge--info" style="align-self:flex-start;">भाग II</span>
            <span class="subject-tile__title">सामान्य अध्ययन</span>
            <span class="subject-tile__meta num">${gsCnt} प्रश्न • बिहार + GS</span>
          </button>
          <button type="button" class="subject-tile" data-quick="language">
            <span class="badge badge--accent" style="align-self:flex-start;">भाग I</span>
            <span class="subject-tile__title">भाषा (क्वालिफाइंग)</span>
            <span class="subject-tile__meta num">${langCnt} प्रश्न • Eng + हिंदी</span>
          </button>
        </div>
      </section>

      <!-- Offline 23 PDF Notes + Official Web Links -->
      <div class="grid-bento-2">
        <section class="card card--interactive stack-sm" id="homeOpenPdfNotesCard" role="button" tabindex="0">
          <div class="row-between">
            <span class="badge badge--info">ऑफलाइन नोट्स • 23 PDF</span>
            <span style="color:var(--accent-text);font-weight:700;font-size:0.84rem;white-space:nowrap;">खोलें →</span>
          </div>
          <h2 style="font-size:0.98rem;font-weight:700;line-height:1.35;">इतिहास व राजनीति PDF नोट्स (23 फ़ाइलें)</h2>
          <p class="secondary" style="font-size:0.8rem;line-height:1.5;">
            इतिहास सार, 105 MCQ सेट, अध्याय 1–5 व 7–16 तथा राजनीति विज्ञान अध्याय 1–6। (AI PDF संग्रह इससे अलग है।)
          </p>
        </section>

        <section class="card card--flat stack-sm" style="justify-content:space-between;">
          <div>
            <div class="row-between">
              <span style="font-size:0.88rem;font-weight:700;">समेकित संग्रह</span>
              <span class="badge num">${bookCount} + ${langCnt} + ${bonusCnt}</span>
            </div>
            <p class="secondary" style="font-size:0.8rem;margin-top:4px;line-height:1.55;">
              ${bookCount} YCT + ${langCnt} भाषा + ${bonusCnt} अतिरिक्त प्रश्न, 23 मुख्य PDF और ${aiPdfs.length} अलग AI PDF।
            </p>
          </div>
          <button type="button" class="btn btn--secondary btn--sm" id="homeOpenProgressBtn" style="align-self:flex-start;">
            प्रगति, 7-दिन चार्ट एवं बैकअप →
          </button>
        </section>
      </div>

      <!-- Rule Notice + Official Links -->
      <div class="notice-box">
        <span class="notice-box__icon" aria-hidden="true">⚠</span>
        <div>
          <strong>${escapeHtml(modeBadge)}</strong><br/>
          सही: <strong>+1</strong> • गलत: <strong>−1/3</strong> • खाली: <strong>−1/3</strong> • <strong>"प्रयास नहीं किया गया": 0 अंक</strong>।
        </div>
      </div>

      <details class="accordion">
        <summary>
          <span>🌐 उपयोगी आधिकारिक वेब लिंक्स</span>
          <span class="badge badge--info">${OFFICIAL_LINKS.length}</span>
        </summary>
        <div class="accordion-body grid-cards-2" style="gap:10px;">
          ${OFFICIAL_LINKS.map((l) => `
            <a href="${escapeHtml(l.url)}" target="_blank" rel="noopener" class="card card--flat row-between" style="text-decoration:none;color:inherit;padding:10px 12px;">
              <div>
                <div style="font-size:0.86rem;font-weight:700;">${escapeHtml(l.title)}</div>
                <div class="muted" style="font-size:0.75rem;">${escapeHtml(l.desc)}</div>
              </div>
              <span class="badge badge--info">↗</span>
            </a>
          `).join('')}
        </div>
      </details>

      <!-- Locked Non-Editable Creator Credit -->
      <footer class="creator-lock" aria-label="निर्माता क्रेडिट">
        <span aria-hidden="true">🔒</span>
        <span>${escapeHtml(APP_META.creatorFull)} • v${escapeHtml(APP_META.version)}</span>
      </footer>
    </div>
  `;

  container.querySelector('#homeOpenAiCard')?.addEventListener('click', () => actions.navigate('ai'));
  container.querySelector('#homeOpenAiMockCard')?.addEventListener('click', () => actions.navigate('mock'));
  container.querySelector('#homeOpenPdfNotesCard')?.addEventListener('click', () => actions.openPdfNotes());
  container.querySelector('#homeOpenProgressBtn')?.addEventListener('click', () => actions.navigate('progress'));
  container.querySelector('#openFocusTimerBtn')?.addEventListener('click', () => actions.openFocusTimer());
  container.querySelector('#homeDueRevBtn')?.addEventListener('click', () => {
    if (dueIds.length > 0) {
      actions.startCustomQuiz('आज का स्मार्ट रिवीज़न (Spaced Repetition)', getQuestionsByIds(dueIds), 'practice');
    } else {
      actions.openPdfNotes();
    }
  });
  container.querySelector('#coachActionBtn')?.addEventListener('click', () => {
    if (weakest) actions.startQuickSubjectDrill(weakest.subject, 10);
    else actions.startCustomQuiz('आज का स्मार्ट रिवीज़न (Spaced Repetition)', getQuestionsByIds(dueIds), 'practice');
  });
  container.querySelector('#resumeSessionBtn')?.addEventListener('click', () => actions.resumeActiveSession());
  container.querySelector('#discardSessionBtn')?.addEventListener('click', () => {
    store.clearActiveSession();
    renderHome(container, actions);
    actions.toast('अधूरा मॉक टेस्ट हटा दिया गया।');
  });
  container.querySelector('#startFull150Btn')?.addEventListener('click', () => actions.startPresetMock('full150'));
  container.querySelector('#startMerit120Btn')?.addEventListener('click', () => actions.startPresetMock('merit120'));
  container.querySelector('#resumeLastChapterBtn')?.addEventListener('click', () => {
    const ch = store.state.lastChapter || chapters[0]?.chapter;
    actions.openChapter(ch, 'practice');
  });
  container.querySelector('#seeAllChaptersBtn')?.addEventListener('click', () => actions.navigate('chapters'));
  container.querySelectorAll('[data-quick]').forEach((btn) => {
    btn.addEventListener('click', () => actions.startQuickSubjectDrill(btn.dataset.quick, 30));
  });
}

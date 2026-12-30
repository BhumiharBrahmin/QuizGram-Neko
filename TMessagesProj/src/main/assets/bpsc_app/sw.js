const CACHE_NAME = 'bpsc-tre-4-v5';
const ASSETS = [
  './',
  './index.html',
  './manifest.json',
  './css/tokens.css',
  './css/base.css',
  './css/components.css',
  './js/app.js',
  './js/store.js',
  './js/scoring.js',
  './js/quiz-engine.js',
  './js/services/gemini.js',
  './js/services/pdf-export.js',
  './js/services/voice.js',
  './js/services/focus-audio.js',
  './js/services/dedup.js',
  './js/services/ai-mock.js',
  './js/data/meta.js',
  './js/data/repository.js',
  './js/data/syllabus.js',
  './js/data/notes.js',
  './js/data/pdf-notes.js',
  './js/data/questions-lang.js',
  './js/data/questions-subj.js',
  './js/data/book-bank.json',
  './js/ui/home.js',
  './js/ui/chapters.js',
  './js/ui/ai.js',
  './js/ui/mock.js',
  './js/ui/quiz.js',
  './js/ui/result.js',
  './js/ui/revision.js',
  './js/ui/progress.js',
  './assets/icons/icon-192.png',
  './assets/icons/icon-512.png',
  './assets/icons/favicon-64.png',
  './assets/notes_pdf/history-master.pdf',
  './assets/notes_pdf/history-105-mcqs.pdf',
  './assets/notes_pdf/ch01-sindhu-ghati.pdf',
  './assets/notes_pdf/ch02-vedic.pdf',
  './assets/notes_pdf/ch03-mahajanapada.pdf',
  './assets/notes_pdf/ch04-maurya.pdf',
  './assets/notes_pdf/ch05-gupta.pdf',
  './assets/notes_pdf/ch07-vijayanagara.pdf',
  './assets/notes_pdf/ch08-mughal.pdf',
  './assets/notes_pdf/ch09-1857.pdf',
  './assets/notes_pdf/ch10-movements.pdf',
  './assets/notes_pdf/ch11-inc-swadeshi.pdf',
  './assets/notes_pdf/ch12-gandhian-era.pdf',
  './assets/notes_pdf/ch13-french-revolution.pdf',
  './assets/notes_pdf/ch14-russian-revolution.pdf',
  './assets/notes_pdf/ch15-unification-nazism.pdf',
  './assets/notes_pdf/ch16-industrial-wars.pdf',
  './assets/notes_pdf/polity-ch01-democracy.pdf',
  './assets/notes_pdf/polity-ch02-rights-dpsp.pdf',
  './assets/notes_pdf/polity-ch03-institutions.pdf',
  './assets/notes_pdf/polity-ch04-federalism.pdf',
  './assets/notes_pdf/polity-ch05-gender-caste.pdf',
  './assets/notes_pdf/polity-ch06-parties.pdf',
];

self.addEventListener('install', (e) => {
  e.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(ASSETS)).then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (e) => {
  if (e.request.method !== 'GET') return;
  // Never intercept Gemini API calls
  if (!e.request.url.startsWith(self.location.origin)) return;
  e.respondWith(
    caches.match(e.request).then((cached) => {
      if (cached) return cached;
      return fetch(e.request).then((res) => {
        if (res && res.status === 200) {
          const clone = res.clone();
          caches.open(CACHE_NAME).then((c) => c.put(e.request, clone));
        }
        return res;
      }).catch(() => caches.match('./index.html'));
    })
  );
});

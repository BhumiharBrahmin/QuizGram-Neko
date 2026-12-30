/**
 * वॉइस सर्च (बोलकर पूछें) एवं Read-Aloud (TTS — सुनकर पढ़ें) सर्विस
 * - Android APK में: नेटिव RecognizerIntent (Google Voice Typing) और android.speech.tts.TextToSpeech
 * - वेब ब्राउज़र में: Web Speech API (SpeechRecognition / webkitSpeechRecognition) और speechSynthesis
 */

let activeRecognition = null;
let pendingNativeCallback = null;
let currentSpeakingId = null;

export const MIC_SVG = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z"></path><path d="M19 10v2a7 7 0 0 1-14 0v-2"></path><line x1="12" y1="19" x2="12" y2="23"></line><line x1="8" y1="23" x2="16" y2="23"></line></svg>`;

export function hasNativeVoice() {
  return Boolean(window.AndroidBridge && typeof window.AndroidBridge.startVoiceInput === 'function');
}

export function hasWebVoice() {
  return Boolean(window.SpeechRecognition || window.webkitSpeechRecognition);
}

export function isVoiceSupported() {
  return hasNativeVoice() || hasWebVoice();
}

export function hasNativeTts() {
  return Boolean(window.AndroidBridge && typeof window.AndroidBridge.speakText === 'function');
}

export function isTtsSupported() {
  return hasNativeTts() || (typeof window !== 'undefined' && 'speechSynthesis' in window);
}

// Called from Android MainActivity.java after RecognizerIntent finishes
if (typeof window !== 'undefined') {
  window.__onNativeVoiceResult = function (token, text, errorMsg) {
    if (!pendingNativeCallback || pendingNativeCallback.token !== token) return;
    const cb = pendingNativeCallback;
    pendingNativeCallback = null;
    if (errorMsg) {
      cb.onError?.(errorMsg);
    } else if (text) {
      cb.onResult?.(String(text).trim());
    } else {
      cb.onEnd?.();
    }
  };

  window.__onNativeTtsDone = function () {
    currentSpeakingId = null;
    document.querySelectorAll('.tts-btn.speaking').forEach((b) => {
      b.classList.remove('speaking');
      if (b.dataset.labelIdle) b.textContent = b.dataset.labelIdle;
    });
  };
}

export function stopVoiceInput() {
  if (activeRecognition) {
    try {
      activeRecognition.stop();
    } catch {
      // Ignore
    }
    activeRecognition = null;
  }
  pendingNativeCallback = null;
}

/**
 * Start Hindi/English voice dictation.
 * Returns a stop() function.
 */
export function startVoiceInput({
  lang = 'hi-IN',
  prompt = 'अपना प्रश्न बोलें (हिंदी या English)...',
  onStart,
  onInterim,
  onResult,
  onError,
  onEnd,
}) {
  stopVoiceInput();

  if (hasNativeVoice()) {
    const token = `v_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
    pendingNativeCallback = { token, onResult, onError, onEnd };
    onStart?.();
    try {
      window.AndroidBridge.startVoiceInput(token, lang, prompt);
    } catch (err) {
      pendingNativeCallback = null;
      onError?.(err.message || 'वॉइस इनपुट शुरू नहीं हो सका।');
      onEnd?.();
    }
    return () => { pendingNativeCallback = null; };
  }

  const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SpeechRec) {
    onError?.('इस ब्राउज़र में वॉइस सर्च समर्थित नहीं है। Android ऐप या Chrome उपयोग करें।');
    onEnd?.();
    return () => {};
  }

  try {
    const rec = new SpeechRec();
    rec.lang = lang;
    rec.interimResults = true;
    rec.continuous = false;
    rec.maxAlternatives = 1;
    activeRecognition = rec;

    let finalTranscript = '';

    rec.onstart = () => onStart?.();

    rec.onresult = (event) => {
      let interim = '';
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const piece = event.results[i][0]?.transcript || '';
        if (event.results[i].isFinal) {
          finalTranscript += piece + ' ';
        } else {
          interim += piece;
        }
      }
      if (interim) onInterim?.(interim.trim());
    };

    rec.onerror = (event) => {
      const code = event?.error || '';
      if (code === 'not-allowed' || code === 'service-not-allowed') {
        onError?.('माइक्रोफ़ोन अनुमति नहीं मिली। कृपया ब्राउज़र सेटिंग्स में अनुमति दें।');
      } else if (code === 'no-speech') {
        onError?.('कोई आवाज़ सुनाई नहीं दी। कृपया थोड़ा साफ़ बोलें।');
      } else if (code === 'network') {
        onError?.('वॉइस पहचान के लिए इंटरनेट कनेक्शन चाहिए।');
      } else if (code !== 'aborted') {
        onError?.(`वॉइस त्रुटि: ${code || 'पुनः प्रयास करें'}`);
      }
    };

    rec.onend = () => {
      activeRecognition = null;
      if (finalTranscript.trim()) {
        onResult?.(finalTranscript.trim());
      }
      onEnd?.();
    };

    rec.start();
    return () => stopVoiceInput();
  } catch (err) {
    onError?.(err.message || 'वॉइस सर्च चालू नहीं हो सका।');
    onEnd?.();
    return () => {};
  }
}

export function cleanTextForSpeech(raw) {
  return String(raw || '')
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/[#*_`>|~]/g, ' ')
    .replace(/https?:\/\/\S+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 3200);
}

export function stopSpeaking() {
  currentSpeakingId = null;
  if (hasNativeTts() && typeof window.AndroidBridge.stopSpeaking === 'function') {
    try { window.AndroidBridge.stopSpeaking(); } catch {}
  }
  if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
    try { window.speechSynthesis.cancel(); } catch {}
  }
  document.querySelectorAll('.tts-btn.speaking').forEach((b) => {
    b.classList.remove('speaking');
    if (b.dataset.labelIdle) b.textContent = b.dataset.labelIdle;
  });
}

/**
 * Speak Hindi/English text. Toggles off if same id is already speaking.
 */
export function toggleSpeak(id, text, btnEl, lang = 'hi-IN') {
  if (currentSpeakingId === id) {
    stopSpeaking();
    return false;
  }
  stopSpeaking();

  const clean = cleanTextForSpeech(text);
  if (!clean) return false;

  currentSpeakingId = id;
  if (btnEl) {
    if (!btnEl.dataset.labelIdle) btnEl.dataset.labelIdle = btnEl.textContent;
    btnEl.classList.add('speaking');
    btnEl.textContent = '⏹ रोकें';
  }

  if (hasNativeTts()) {
    try {
      window.AndroidBridge.speakText(clean, lang);
      return true;
    } catch {
      // Fallback below
    }
  }

  if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
    try {
      const utter = new SpeechSynthesisUtterance(clean);
      utter.lang = lang;
      utter.rate = 0.96;
      const voices = window.speechSynthesis.getVoices();
      const hiVoice = voices.find((v) => v.lang && v.lang.toLowerCase().startsWith('hi'));
      if (hiVoice && lang.startsWith('hi')) utter.voice = hiVoice;

      utter.onend = () => {
        if (currentSpeakingId === id) stopSpeaking();
      };
      utter.onerror = () => {
        if (currentSpeakingId === id) stopSpeaking();
      };
      window.speechSynthesis.speak(utter);
      return true;
    } catch {
      stopSpeaking();
      return false;
    }
  }

  stopSpeaking();
  return false;
}

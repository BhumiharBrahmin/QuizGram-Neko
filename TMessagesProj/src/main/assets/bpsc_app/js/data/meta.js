/**
 * ऐप की अपरिवर्तनीय (Immutable) पहचान व क्रिएटर क्रेडिट
 * Object.freeze के कारण यह मान रनटाइम या सेटिंग्स से बदला नहीं जा सकता।
 */

export const APP_META = Object.freeze({
  appName: 'BPSC TRE 4.0 तैयारी',
  version: '3.0.0',
  creator: 'केशव सिंह',
  creatorCredit: 'निर्माता: केशव सिंह',
  creatorFull: 'निर्मित एवं संकल्पना: केशव सिंह',
  targetExam: 'वर्ग 9–10 (TGT) • सामाजिक विज्ञान',
});

export const GEMINI_MODELS = Object.freeze([
  {
    id: 'gemini-4-hydrogen',
    label: 'Gemini 4 Hydrogen (नवीनतम • Free Tier अनुशंसित)',
    short: 'Gemini 4 Hydrogen',
  },
  {
    id: 'gemini-3.8-flash',
    label: 'Gemini 3.8 Flash (तेज़ व सटीक • Free Tier)',
    short: 'Gemini 3.8 Flash',
  },
  {
    id: 'gemini-3.5-flash-lite',
    label: 'Gemini 3.5 Flash-Lite (सबसे तेज़ • कम लागत)',
    short: 'Gemini 3.5 Flash-Lite',
  },
  {
    id: 'gemini-4-neon',
    label: 'Gemini 4 Neon (उच्च विश्लेषण • Paid Tier)',
    short: 'Gemini 4 Neon',
  },
  {
    id: 'gemini-4-carbon',
    label: 'Gemini 4 Carbon (सर्वश्रेष्ठ तर्क • Paid Tier)',
    short: 'Gemini 4 Carbon',
  },
  {
    id: 'gemini-helium',
    label: 'Gemini Helium (डिफ़ॉल्ट जनरल मॉडल)',
    short: 'Gemini Helium',
  },
]);

export const DEFAULT_GEMINI_MODEL = 'gemini-4-hydrogen';

export const OFFICIAL_LINKS = Object.freeze([
  {
    title: 'BPSC आधिकारिक वेबसाइट',
    desc: 'विज्ञापन, परीक्षा तिथि, एडमिट कार्ड और परिणाम',
    url: 'https://bpsc.bihar.gov.in/',
    badge: 'आधिकारिक',
  },
  {
    title: 'Google AI Studio (API Key)',
    desc: 'अपनी मुफ़्त Gemini API Key बनाएँ और प्रबंधित करें',
    url: 'https://aistudio.google.com/apikey',
    badge: 'Gemini AI',
  },
  {
    title: 'NCERT ई-पुस्तकें',
    desc: 'कक्षा 9–10 इतिहास, राजनीति, भूगोल व अर्थशास्त्र PDF',
    url: 'https://ncert.nic.in/textbook.php',
    badge: 'पाठ्यपुस्तक',
  },
  {
    title: 'बिहार शिक्षा / SCERT पोर्टल',
    desc: 'बिहार बोर्ड एवं SCERT पाठ्यक्रम संदर्भ',
    url: 'https://scert.bihar.gov.in/',
    badge: 'SCERT',
  },
]);

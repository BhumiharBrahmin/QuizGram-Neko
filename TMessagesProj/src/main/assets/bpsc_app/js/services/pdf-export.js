/**
 * AI जेनरेटेड टॉपिक PDF एक्सपोर्ट एवं प्रीव्यू सर्विस
 * - Android APK में: नेटिव PdfDocument + StaticLayout के ज़रिए असली वेक्टर देवनागरी .pdf
 *   getFilesDir()/ai_pdfs/ में अलग से सेव होता है (23 मुख्य नोट्स से बिल्कुल अलग!)।
 * - वेब ब्राउज़र में: सुंदर A4 प्रिंटेबल HTML प्रीव्यू खोलता है जहाँ से "Save as PDF" किया जा सकता है।
 */

import { APP_META } from '../data/meta.js';
import { escapeHtml } from '../data/repository.js';

export function safeSlug(text) {
  return String(text || 'notes')
    .replace(/[^a-zA-Z0-9\u0900-\u097F_-]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 36) || 'topic';
}

export function isNativePdfSupported() {
  return Boolean(window.AndroidBridge && typeof window.AndroidBridge.generateAndSaveAiPdf === 'function');
}

export function createAiPdfRecord({ topic, title, style, styleLabel, model, content, sources = [] }) {
  const id = `aipdf_${Date.now()}`;
  let fileName = `${id}.pdf`;
  let sizeBytes = 0;
  let savedNatively = false;

  if (isNativePdfSupported()) {
    try {
      const rawRes = window.AndroidBridge.generateAndSaveAiPdf(
        id,
        title || topic,
        topic || title,
        styleLabel || 'AI नोट्स',
        model || '',
        content || ''
      );
      const parsed = JSON.parse(rawRes || '{}');
      if (parsed.ok) {
        fileName = parsed.fileName || fileName;
        sizeBytes = Number(parsed.sizeBytes || 0);
        savedNatively = true;
      }
    } catch {
      savedNatively = false;
    }
  }

  return {
    id,
    title: title || topic,
    topic: topic || title,
    style: style || 'detailed',
    styleLabel: styleLabel || 'AI नोट्स',
    model: model || '',
    fileName,
    sizeBytes,
    savedNatively,
    content: content || '',
    sources: Array.isArray(sources) ? sources : [],
    createdAt: new Date().toISOString(),
  };
}

/**
 * Simple safe markdown -> HTML formatter for chat bubbles & printable AI PDFs
 */
export function formatRichText(raw) {
  const lines = String(raw || '').split('\n');
  let html = '';
  let inList = false;

  const inline = (s) => escapeHtml(s)
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/`([^`]+)`/g, '<code>$1</code>');

  const closeList = () => {
    if (inList) {
      html += '</ul>';
      inList = false;
    }
  };

  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line) {
      closeList();
      continue;
    }
    if (line.startsWith('### ')) {
      closeList();
      html += `<h4 class="ai-h4">${inline(line.slice(4))}</h4>`;
    } else if (line.startsWith('## ')) {
      closeList();
      html += `<h3 class="ai-h3">${inline(line.slice(3))}</h3>`;
    } else if (line.startsWith('# ')) {
      closeList();
      html += `<h2 class="ai-h2">${inline(line.slice(2))}</h2>`;
    } else if (/^(उत्तर|सही उत्तर)\s*[:：]/.test(line)) {
      closeList();
      html += `<div class="ai-answer-box">${inline(line)}</div>`;
    } else if (/^[-•*]\s+/.test(line)) {
      if (!inList) {
        html += '<ul class="ai-ul">';
        inList = true;
      }
      html += `<li>${inline(line.replace(/^[-•*]\s+/, ''))}</li>`;
    } else {
      closeList();
      html += `<p class="ai-p">${inline(line)}</p>`;
    }
  }
  closeList();
  return html;
}

export function openPrintableAiPdf(rec) {
  const dateStr = new Date(rec.createdAt || Date.now()).toLocaleDateString('hi-IN', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  });
  const srcHtml = rec.sources?.length
    ? `<div style="margin-top:20px;padding:12px;background:#f1f5f9;border-radius:8px;font-size:12px;">
        <strong>संदर्भ वेब स्रोत:</strong><ul style="margin:6px 0 0;padding-left:18px;">
        ${rec.sources.map((s) => `<li><a href="${escapeHtml(s.uri)}" target="_blank" rel="noopener">${escapeHtml(s.title)}</a></li>`).join('')}
        </ul></div>`
    : '';

  const html = `<!DOCTYPE html>
<html lang="hi">
<head>
<meta charset="UTF-8" />
<title>${escapeHtml(rec.title)}</title>
<style>
  @page { size: A4; margin: 16mm 14mm; }
  body { font-family: "Noto Sans Devanagari", "Inter", system-ui, sans-serif; color: #1e293b; line-height: 1.65; margin: 0; padding: 20px; background: #fff; }
  .banner { background: #1e3a8a; color: #fff; padding: 20px 22px; border-radius: 12px; border-bottom: 4px solid #d97706; margin-bottom: 20px; }
  .banner h1 { margin: 0 0 6px; font-size: 22px; }
  .banner .meta { font-size: 12px; opacity: 0.9; }
  .ai-h2 { color: #1e3a8a; font-size: 18px; border-bottom: 2px solid #cbd5e1; padding-bottom: 4px; margin: 20px 0 8px; }
  .ai-h3 { color: #b45309; font-size: 15px; border-left: 4px solid #c24a24; padding-left: 10px; margin: 16px 0 6px; }
  .ai-h4 { color: #334155; font-size: 14px; margin: 12px 0 4px; }
  .ai-p { margin: 6px 0; font-size: 13.5px; }
  .ai-ul { margin: 6px 0 10px; padding-left: 20px; font-size: 13.5px; }
  .ai-answer-box { background: #ecfdf5; border-left: 4px solid #059669; color: #065f46; padding: 8px 12px; margin: 8px 0; border-radius: 4px; font-size: 13px; font-weight: 600; }
  .footer { margin-top: 28px; padding-top: 10px; border-top: 1px solid #cbd5e1; font-size: 11px; color: #64748b; display: flex; justify-content: space-between; }
  .print-btn { display: inline-block; margin-bottom: 14px; padding: 8px 16px; background: #c24a24; color: #fff; border: none; border-radius: 8px; font-weight: 700; cursor: pointer; }
  @media print { .print-btn { display: none; } body { padding: 0; } }
</style>
</head>
<body>
  <button class="print-btn" onclick="window.print()">🖨 PDF सेव / प्रिंट करें</button>
  <div class="banner">
    <h1>${escapeHtml(rec.title)}</h1>
    <div class="meta">${escapeHtml(rec.styleLabel)} • ${escapeHtml(dateStr)} • मॉडल: ${escapeHtml(rec.model || 'Gemini')} • ${escapeHtml(APP_META.creatorCredit)}</div>
  </div>
  ${formatRichText(rec.content)}
  ${srcHtml}
  <div class="footer">
    <span>${escapeHtml(APP_META.creatorCredit)} • ${escapeHtml(APP_META.appName)}</span>
    <span>BPSC TRE 4.0 (वर्ग 9–10 TGT)</span>
  </div>
</body>
</html>`;

  const w = window.open('', '_blank');
  if (w) {
    w.document.open();
    w.document.write(html);
    w.document.close();
  }
}

export function openAiPdfRecord(rec) {
  if (rec.savedNatively && window.AndroidBridge && typeof window.AndroidBridge.openLocalPdf === 'function') {
    window.AndroidBridge.openLocalPdf(rec.fileName, rec.title);
    return true;
  }
  openPrintableAiPdf(rec);
  return false;
}

export function shareAiPdfRecord(rec) {
  if (rec.savedNatively && window.AndroidBridge && typeof window.AndroidBridge.shareLocalPdf === 'function') {
    window.AndroidBridge.shareLocalPdf(rec.fileName, rec.title);
    return;
  }
  if (window.AndroidBridge && typeof window.AndroidBridge.shareText === 'function') {
    window.AndroidBridge.shareText(`${rec.title}.txt`, `${rec.title}\n${APP_META.creatorCredit}\n\n${rec.content}`);
    return;
  }
  openPrintableAiPdf(rec);
}

export function saveAiPdfToDownloads(rec) {
  if (rec.savedNatively && window.AndroidBridge && typeof window.AndroidBridge.saveLocalPdfToDownloads === 'function') {
    const ok = window.AndroidBridge.saveLocalPdfToDownloads(rec.fileName, `${safeSlug(rec.title)}.pdf`);
    return Boolean(ok);
  }
  openPrintableAiPdf(rec);
  return false;
}

package tw.nekomimi.nekogram.quizgram;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.Locale;

/**
 * Seamlessly generates comprehensive 40+ page A4 Study Notes PDFs in the background.
 * Internally splits the topic into many rich textbook chapters and keeps expanding
 * until the actual rendered PDF page count is at least MIN_PAGES (40 pages).
 * The user only ever sees a single clean progress update and the final PDF file.
 */
public final class QuizGramLongNotesGenerator {

    public static final int MIN_PAGES = 40;
    private static final int MAX_SECTIONS_CAP = 32;

    private static final String BOOK_SYSTEM_PROMPT =
            "You are an expert Indian competitive-exam & board-exam textbook author writing inside QuizGram AI (created by Keshav Singh). " +
            "Write deep, exhaustive, publication-grade study notes with clear headings, subheadings, numbered lists, bullet points, definitions, " +
            "comparisons, worked examples, key facts, exam traps, and practice questions. " +
            "Write in rich prose and structured points (no meta-commentary about page limits, APIs, or chunks). " +
            "Use the exact same language as the topic (Hindi/Hinglish/English).";

    private static final String[] BASE_MODULES = {
            "Introduction, Background, Historical Context & Why This Topic Matters in Exams",
            "Fundamental Definitions, Core Terminology & Key Concepts (Deep Explanation)",
            "Detailed Classification, Types & Structural Breakdown",
            "Core Principles, Laws, Mechanisms & Step-by-Step Processes",
            "In-Depth Theory & Sub-Topics Analysis (Part 1)",
            "In-Depth Theory & Sub-Topics Analysis (Part 2)",
            "Important Formulas, Rules, Equations & Derivations / Frameworks",
            "Solved Examples, Case Studies & Real-Life Applications",
            "High-Yield Comparisons, Differences & Structured Tables (Text Format)",
            "Timeline, Key Dates, Constitutional/Scientific Facts & Landmarks",
            "Common Student Mistakes, Confusing Pairs & Exam Traps to Avoid",
            "Short-Answer Questions & Model Answers (Exam Pattern)",
            "Long-Answer / Analytical Questions & Complete Model Answers",
            "50 High-Yield Practice MCQs with 4 Options, Correct Answer & Explanation (Set A)",
            "Memory Tricks, Mnemonics, Acronyms & Rapid Recall Techniques",
            "Complete Last-Minute One-Page-Style Master Revision Summary"
    };

    private static final String[] EXPANSION_MODULES = {
            "Extra Practice MCQs (Set B — Moderate to Difficult) with Detailed Explanations",
            "Assertion-Reason & Statement-Based Exam Questions with Solutions",
            "Match-the-Following & Chronology Practice Sets with Answer Key",
            "Previous-Year Exam Pattern Analysis & Expected High-Probability Questions",
            "Additional Worked Problems, Numerical / Analytical Practice & Step-by-Step Solutions",
            "Rapid-Fire 100 One-Liner Revision Facts for Quick Memorization",
            "Complete Subject Glossary (A-Z Important Terms & Crisp Definitions)",
            "Interdisciplinary Connections & Current-Affairs / Practical Relevance",
            "Full-Length Mock Test Paper (Questions) with Complete Answer Key & Explanations",
            "Diagrams-in-Text, Flowcharts & Concept-Map Outlines for Visual Revision",
            "Extra Practice MCQs (Set C — Tricky & Conceptual) with Detailed Explanations",
            "Advanced Deep-Dive Notes & Subtle Exceptions Tested in Top Exams",
            "Frequently Asked Interview / Viva Questions with Crisp Model Answers",
            "Daily 7-Day Revision Drill & Self-Assessment Checklist",
            "Ultra-Fast Formula / Fact Sheet (Final Exam-Morning Revision)",
            "Extra Practice MCQs (Set D — Mixed Revision) with Answer Key & Explanations"
    };

    public interface Listener {
        void onProgress(int percent, String statusText);
        void onComplete(QuizGramPdfExporter.ExportResult result, int pageCount);
    }

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private QuizGramLongNotesGenerator() {
    }

    public static boolean looksLikeNotesRequest(String prompt) {
        if (prompt == null) return false;
        String lower = prompt.toLowerCase(Locale.US);
        return lower.contains("notes")
                || lower.contains("नोट्स")
                || lower.contains("pdf")
                || lower.contains("book")
                || lower.contains("40 page")
                || lower.contains("chapter")
                || lower.contains("full detail")
                || lower.contains("विस्तार");
    }

    public static void generate40PageNotesAsync(Context context, String topic, Listener listener) {
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        final String cleanTopic = (topic == null || topic.trim().isEmpty()) ? "Comprehensive Study Notes" : topic.trim();

        new Thread(() -> {
            try {
                StringBuilder book = new StringBuilder(64000);
                book.append("COMPLETE EXAM STUDY NOTES\n");
                book.append("Topic: ").append(cleanTopic).append("\n");
                book.append("Compiled via QuizGram AI · Created by Keshav Singh\n");
                book.append("============================================================\n\n");

                int totalPlanned = BASE_MODULES.length;
                int sectionIndex = 0;

                // Phase 1: Base 16 comprehensive textbook chapters
                for (int i = 0; i < BASE_MODULES.length; i++) {
                    sectionIndex++;
                    int pct = Math.min(60, 5 + (int) ((sectionIndex / (float) totalPlanned) * 55f));
                    postProgress(listener, pct, "Preparing 40+ page Study Notes PDF... (" + pct + "%)");

                    String moduleTitle = BASE_MODULES[i];
                    String prompt = "Topic: " + cleanTopic
                            + "\nWrite Chapter " + sectionIndex + ": \"" + moduleTitle + "\"."
                            + "\nMake it thorough, deeply explained, and exam-ready (aim for 700-1100 words). "
                            + "Do not repeat introductory fluff from other chapters; jump straight into rich content for this chapter.";

                    String chunk = QuizGramAiClient.askBestAvailableSync(appCtx, BOOK_SYSTEM_PROMPT, prompt);
                    appendChapter(book, sectionIndex, moduleTitle, chunk);
                }

                // Phase 2: Measure real rendered A4 PDF page count and seamlessly expand until >= 40 pages
                int currentPages = QuizGramPdfExporter.countPages(book.toString());
                int expIdx = 0;

                while (currentPages < MIN_PAGES && sectionIndex < MAX_SECTIONS_CAP) {
                    sectionIndex++;
                    String moduleTitle = EXPANSION_MODULES[expIdx % EXPANSION_MODULES.length];
                    expIdx++;

                    int pct = Math.min(95, 60 + (int) ((Math.min(currentPages, MIN_PAGES) / (float) MIN_PAGES) * 33f));
                    postProgress(listener, pct, "Finalizing 40+ page Study Notes PDF... (" + pct + "%)");

                    String prompt = "Topic: " + cleanTopic
                            + "\nWrite Chapter " + sectionIndex + ": \"" + moduleTitle + "\"."
                            + "\nMake it dense, comprehensive, high-yield, and completely fresh (aim for 800-1200 words). "
                            + "Include full explanations, worked examples, or complete MCQs with solutions.";

                    String chunk;
                    try {
                        chunk = QuizGramAiClient.askBestAvailableSync(appCtx, BOOK_SYSTEM_PROMPT, prompt);
                    } catch (Throwable apiErr) {
                        // If API rate-limits after base chapters are done, finalize cleanly with what we have
                        if (sectionIndex > BASE_MODULES.length) {
                            break;
                        }
                        throw apiErr;
                    }
                    appendChapter(book, sectionIndex, moduleTitle, chunk);
                    currentPages = QuizGramPdfExporter.countPages(book.toString());
                }

                postProgress(listener, 98, "Rendering & saving PDF to Downloads...");
                String pdfTitle = cleanTopic.length() > 42 ? cleanTopic.substring(0, 39) + "..." : cleanTopic;
                String finalContent = book.toString();
                int finalPages = QuizGramPdfExporter.countPages(finalContent);
                QuizGramPdfExporter.ExportResult res = QuizGramPdfExporter.exportTextToPdf(appCtx, pdfTitle, finalContent);
                postComplete(listener, res, finalPages);
            } catch (Throwable t) {
                String msg = t.getMessage() != null && !t.getMessage().isEmpty() ? t.getMessage() : "Could not generate notes PDF.";
                postComplete(listener, new QuizGramPdfExporter.ExportResult(false, null, null, msg), 0);
            }
        }, "QuizGram-40pNotes").start();
    }

    private static void appendChapter(StringBuilder book, int chapterNum, String title, String body) {
        book.append("\n\n============================================================\n");
        book.append("CHAPTER ").append(chapterNum).append(": ").append(title).append("\n");
        book.append("============================================================\n\n");
        book.append(body != null ? body.trim() : "").append("\n");
    }

    private static void postProgress(Listener listener, int percent, String text) {
        if (listener == null) return;
        mainHandler.post(() -> listener.onProgress(percent, text));
    }

    private static void postComplete(Listener listener, QuizGramPdfExporter.ExportResult result, int pageCount) {
        if (listener == null) return;
        mainHandler.post(() -> listener.onComplete(result, pageCount));
    }
}

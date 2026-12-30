package tw.nekomimi.nekogram.quizgram;

import android.content.Context;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class QuizGramAiClient {

    public enum Provider {
        GEMINI("GEMINI", 0xFF4285F4),
        OPENAI("OPENAI", 0xFF10A37F),
        META("META", 0xFF8B5CF6);

        public final String label;
        public final int accentColor;

        Provider(String label, int accentColor) {
            this.label = label;
            this.accentColor = accentColor;
        }
    }

    public static class Result {
        public final Provider provider;
        public final String model;
        public final String text;
        public final boolean isError;
        public final long latencyMs;

        public Result(Provider provider, String model, String text, boolean isError, long latencyMs) {
            this.provider = provider;
            this.model = model;
            this.text = text;
            this.isError = isError;
            this.latencyMs = latencyMs;
        }
    }

    public interface Callback {
        void onResult(Result result);
    }

    private static final String SYSTEM_PROMPT =
            "You are QuizGram AI, a fast and accurate study & quiz assistant inside Telegram for Keshav. " +
            "Answer clearly and concisely. For MCQs, state the correct option first, then give a short explanation. " +
            "Reply in the same language the user asks in (Hindi, Hinglish, or English).";

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 35000;

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(3);

    public static void askProvider(Context context, Provider provider, String prompt, String contextHistory, Callback callback) {
        final String fullPrompt = buildFullPrompt(prompt, contextHistory);

        final String apiKey;
        final String model;
        final String endpoint;

        if (provider == Provider.GEMINI) {
            apiKey = QuizGramConfig.getGeminiKey(context);
            model = QuizGramConfig.getGeminiModel(context);
            endpoint = "";
        } else if (provider == Provider.OPENAI) {
            apiKey = QuizGramConfig.getOpenAiKey(context);
            model = QuizGramConfig.getOpenAiModel(context);
            endpoint = QuizGramConfig.getOpenAiEndpoint(context);
        } else {
            apiKey = QuizGramConfig.getMetaKey(context);
            model = QuizGramConfig.getMetaModel(context);
            endpoint = QuizGramConfig.getMetaEndpoint(context);
        }

        if (TextUtils.isEmpty(apiKey)) {
            postResult(callback, new Result(provider, model,
                    "API key not set for " + provider.label + ". Tap the gear icon above to add your key.",
                    true, 0));
            return;
        }

        EXECUTOR.execute(() -> {
            long start = System.currentTimeMillis();
            Result result;
            try {
                String answer;
                if (provider == Provider.GEMINI) {
                    answer = callGemini(apiKey, model, fullPrompt);
                } else {
                    answer = callOpenAiCompatible(endpoint, apiKey, model, fullPrompt);
                }
                result = new Result(provider, model, answer, false, System.currentTimeMillis() - start);
            } catch (Throwable t) {
                String msg = t.getMessage();
                if (TextUtils.isEmpty(msg)) {
                    msg = t.getClass().getSimpleName();
                }
                result = new Result(provider, model, msg, true, System.currentTimeMillis() - start);
            }
            postResult(callback, result);
        });
    }

    private static String buildFullPrompt(String prompt, String history) {
        if (TextUtils.isEmpty(history)) {
            return prompt;
        }
        return "Recent context:\n" + history + "\n\nCurrent question:\n" + prompt;
    }

    private static void postResult(Callback callback, Result result) {
        if (callback == null) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> callback.onResult(result));
    }

    /**
     * Synchronous helper for background notes & AI command panel.
     * Priority: 1. Gemini (Primary, auto-fallback gemini-2.5-flash -> gemini-2.0-flash)
     *           2. All enabled Custom AI Engines (Groq, OpenRouter, DeepSeek, etc.)
     *           3. Enabled OpenAI
     *           4. Enabled Meta
     */
    public static String askBestAvailableSync(Context context, String customSystemPrompt, String userPrompt) throws Exception {
        String sys = TextUtils.isEmpty(customSystemPrompt) ? SYSTEM_PROMPT : customSystemPrompt;
        Exception lastErr = null;

        // 1. Gemini Primary
        String gKey = QuizGramConfig.getGeminiKey(context);
        if (QuizGramAiEngines.isGeminiEnabled(context) && !TextUtils.isEmpty(gKey)) {
            String cfgModel = QuizGramConfig.getGeminiModel(context);
            String[] geminiCandidates = {"gemini-helium".equalsIgnoreCase(cfgModel) ? "gemini-2.5-flash" : cfgModel, "gemini-2.5-flash", "gemini-2.0-flash"};
            for (int i = 0; i < geminiCandidates.length; i++) {
                String candidate = geminiCandidates[i];
                if (i > 0 && candidate.equalsIgnoreCase(geminiCandidates[0])) continue;
                try {
                    return callGemini(gKey, candidate, userPrompt, sys);
                } catch (Exception e) {
                    lastErr = e;
                }
            }
        }

        // 2. Enabled Custom AI Engines (Groq, DeepSeek, OpenRouter, Together, Mistral, Custom)
        for (QuizGramAiEngines.Engine e : QuizGramAiEngines.getCustomEngines(context)) {
            if (!e.enabled || TextUtils.isEmpty(e.apiKey) || TextUtils.isEmpty(e.endpoint)) {
                continue;
            }
            try {
                return callOpenAiCompatible(e.endpoint, e.apiKey, e.model, userPrompt, sys);
            } catch (Exception ex) {
                lastErr = ex;
            }
        }

        // 3. Enabled OpenAI
        String oKey = QuizGramConfig.getOpenAiKey(context);
        if (QuizGramAiEngines.isOpenAiEnabled(context) && !TextUtils.isEmpty(oKey)) {
            try {
                return callOpenAiCompatible(QuizGramConfig.getOpenAiEndpoint(context), oKey, QuizGramConfig.getOpenAiModel(context), userPrompt, sys);
            } catch (Exception e) {
                lastErr = e;
            }
        }

        // 4. Enabled Meta
        String mKey = QuizGramConfig.getMetaKey(context);
        if (QuizGramAiEngines.isMetaEnabled(context) && !TextUtils.isEmpty(mKey)) {
            try {
                return callOpenAiCompatible(QuizGramConfig.getMetaEndpoint(context), mKey, QuizGramConfig.getMetaModel(context), userPrompt, sys);
            } catch (Exception e) {
                lastErr = e;
            }
        }

        if (lastErr != null) {
            throw lastErr;
        }
        throw new Exception("No enabled AI engine has a valid key. Tap Engines to add Gemini or a custom AI API.");
    }

    private static String callGemini(String apiKey, String rawModel, String prompt) throws Exception {
        return callGemini(apiKey, rawModel, prompt, SYSTEM_PROMPT);
    }

    private static String callGemini(String apiKey, String rawModel, String prompt, String systemPrompt) throws Exception {
        String model = rawModel == null ? QuizGramConfig.DEFAULT_GEMINI_MODEL : rawModel.trim();
        if (model.startsWith("models/")) {
            model = model.substring("models/".length());
        }
        if (model.isEmpty()) {
            model = QuizGramConfig.DEFAULT_GEMINI_MODEL;
        }
        String urlStr = "https://generativelanguage.googleapis.com/v1beta/models/"
                + URLEncoder.encode(model, "UTF-8") + ":generateContent";

        JSONObject body = new JSONObject();
        JSONObject sysParts = new JSONObject().put("text", systemPrompt);
        body.put("system_instruction", new JSONObject().put("parts", new JSONArray().put(sysParts)));
        JSONObject userContent = new JSONObject()
                .put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", prompt)));
        body.put("contents", new JSONArray().put(userContent));

        HttpURLConnection conn = openPostConnection(urlStr);
        conn.setRequestProperty("x-goog-api-key", apiKey);
        String response = executeRequest(conn, body.toString());

        JSONObject json = new JSONObject(response);
        JSONArray candidates = json.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            JSONObject feedback = json.optJSONObject("promptFeedback");
            String reason = feedback != null ? feedback.optString("blockReason", "") : "";
            if (!reason.isEmpty()) {
                throw new Exception("Gemini blocked prompt: " + reason);
            }
            throw new Exception("Empty response from Gemini.");
        }
        JSONObject content = candidates.optJSONObject(0).optJSONObject("content");
        JSONArray parts = content != null ? content.optJSONArray("parts") : null;
        if (parts == null || parts.length() == 0) {
            throw new Exception("No text returned by Gemini.");
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            if (part == null || part.optBoolean("thought", false)) {
                continue;
            }
            String text = part.optString("text", "");
            if (!text.isEmpty()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(text);
            }
        }
        String out = sb.toString().trim();
        if (out.isEmpty()) {
            throw new Exception("No readable text returned by Gemini.");
        }
        return out;
    }

    private static String callOpenAiCompatible(String rawEndpoint, String apiKey, String model, String prompt) throws Exception {
        return callOpenAiCompatible(rawEndpoint, apiKey, model, prompt, SYSTEM_PROMPT);
    }

    private static String callOpenAiCompatible(String rawEndpoint, String apiKey, String model, String prompt, String systemPrompt) throws Exception {
        String endpoint = normalizeChatCompletionsUrl(rawEndpoint);
        JSONObject body = new JSONObject();
        body.put("model", model);
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        messages.put(new JSONObject().put("role", "user").put("content", prompt));
        body.put("messages", messages);

        HttpURLConnection conn = openPostConnection(endpoint);
        conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        String response = executeRequest(conn, body.toString());

        JSONObject json = new JSONObject(response);
        JSONArray choices = json.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new Exception("Empty response choices from API.");
        }
        JSONObject message = choices.optJSONObject(0).optJSONObject("message");
        if (message == null) {
            throw new Exception("Missing message object in response.");
        }
        Object contentObj = message.opt("content");
        String out = "";
        if (contentObj instanceof String) {
            out = ((String) contentObj).trim();
        } else if (contentObj instanceof JSONArray) {
            JSONArray arr = (JSONArray) contentObj;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item != null && item.has("text")) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(item.optString("text", ""));
                }
            }
            out = sb.toString().trim();
        }
        if (out.isEmpty()) {
            throw new Exception("Empty message content returned.");
        }
        return out;
    }

    private static String normalizeChatCompletionsUrl(String endpoint) {
        String u = endpoint == null ? "" : endpoint.trim();
        if (u.isEmpty()) {
            return QuizGramConfig.DEFAULT_OPENAI_ENDPOINT;
        }
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        if (u.endsWith("/chat/completions")) {
            return u;
        }
        if (u.endsWith("/v1")) {
            return u + "/chat/completions";
        }
        return u;
    }

    private static HttpURLConnection openPostConnection(String urlStr) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setUseCaches(false);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Accept", "application/json");
        return conn;
    }

    private static String executeRequest(HttpURLConnection conn, String jsonPayload) throws Exception {
        try {
            byte[] bytes = jsonPayload.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }
            int code = conn.getResponseCode();
            InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String text = readStream(stream);
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code + ": " + extractErrorMessage(text));
            }
            return text;
        } finally {
            conn.disconnect();
        }
    }

    private static String readStream(InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString().trim();
    }

    private static String extractErrorMessage(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return "Request failed";
        }
        try {
            JSONObject obj = new JSONObject(raw);
            JSONObject err = obj.optJSONObject("error");
            if (err != null) {
                String msg = err.optString("message", "");
                if (!msg.isEmpty()) {
                    return truncate(msg, 220);
                }
            }
            String msg = obj.optString("message", "");
            if (!msg.isEmpty()) {
                return truncate(msg, 220);
            }
        } catch (Exception ignore) {
        }
        return truncate(raw.replace('\n', ' '), 220);
    }

    private static String truncate(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "...";
    }
}

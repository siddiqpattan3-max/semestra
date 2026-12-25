package com.scrollguard.focus;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Built-in Semestra Study AI that works immediately out-of-the-box with zero API key or server setup,
 * using your enrolled subjects, syllabus modules, local notes, timetable, tasks, focus stats, and SGPA.
 * Optionally delegates to a custom HTTPS endpoint if configured in Settings.
 */
final class StudyAssistant {
    interface Callback { void complete(String answer, String error); }

    private StudyAssistant() { }

    static void ask(Context context, String question, Callback callback) {
        Context app = context.getApplicationContext();
        String endpoint = Prefs.get(app).getString("study_ai_url", "").trim();
        Handler main = new Handler(Looper.getMainLooper());
        if (!endpoint.startsWith("https://")) {
            new Thread(() -> {
                String answer = answerLocally(app, question);
                main.post(() -> callback.complete(answer, null));
            }, "study-ai-local").start();
            return;
        }
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(endpoint);
                if (!"https".equalsIgnoreCase(url.getProtocol())) throw new IOException("HTTPS is required.");
                connection = DohHttps.open(url);
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(20_000);
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setRequestProperty("Accept", "application/json");
                connection.setDoOutput(true);
                JSONObject request = new JSONObject();
                request.put("question", question);
                request.put("university", Prefs.get(app).getString("study_university", ""));
                request.put("stream", Prefs.get(app).getString("study_stream", ""));
                request.put("semester", Prefs.get(app).getInt("study_semester", 0));
                request.put("scheme", Prefs.get(app).getString("study_scheme", "2025"));
                request.put("requireCitations", true);
                JSONArray sources = new JSONArray(); JSONArray library = StudyLibrary.current(app); int noteBytes = 0;
                for (int i = 0; i < library.length() && sources.length() < 30; i++) {
                    JSONObject item = library.optJSONObject(i); if (item == null) continue;
                    JSONObject source = new JSONObject().put("id", item.optString("id")).put("title", item.optString("title"))
                            .put("subject", item.optString("subject")).put("category", item.optString("category"))
                            .put("type", item.optString("type"));
                    if ("note".equals(item.optString("type"))) {
                        String body = item.optString("body"); int remaining = 20_000 - noteBytes;
                        if (remaining > 0) { String excerpt = body.substring(0, Math.min(body.length(), remaining)); source.put("text", excerpt); noteBytes += excerpt.length(); }
                    }
                    sources.put(source);
                }
                request.put("sources", sources);
                byte[] bytes = request.toString().getBytes(StandardCharsets.UTF_8);
                if (bytes.length > 40_000) throw new IOException("Question and selected notes are too long.");
                try (OutputStream output = connection.getOutputStream()) { output.write(bytes); }
                int status = connection.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) throw new IOException("AI server returned " + status);
                JSONObject response = new JSONObject(readLimited(connection.getInputStream()));
                String answer = response.optString("answer", "").trim();
                if (answer.isEmpty()) throw new JSONException("Response needs an answer field.");
                main.post(() -> callback.complete(answer, null));
            } catch (Exception error) {
                // Fall back to built-in local study engine if remote server is unreachable
                String fallback = answerLocally(app, question);
                main.post(() -> callback.complete(fallback, null));
            } finally {
                if (connection != null) connection.disconnect();
            }
        }, "study-ai-request").start();
    }

    static String answerLocally(Context app, String question) {
        String q = question == null ? "" : question.trim();
        String ql = q.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder();

        // 1. Search matching local notes & library items
        JSONArray library = StudyLibrary.current(app);
        List<String> matchedNotes = new ArrayList<>();
        String[] words = ql.replaceAll("[^a-z0-9 ]", " ").split("\\s+");
        for (int i = 0; i < library.length(); i++) {
            JSONObject item = library.optJSONObject(i);
            if (item == null) continue;
            String title = item.optString("title", "");
            String subj = item.optString("subject", "");
            String body = item.optString("body", "");
            String hay = (title + " " + subj + " " + body).toLowerCase(Locale.ROOT);
            int hits = 0;
            for (String w : words) {
                if (w.length() >= 3 && hay.contains(w)) hits++;
            }
            if (hits > 0 || (ql.contains("note") && "note".equals(item.optString("type")))) {
                String snippet = body.isEmpty() ? item.optString("category", "File")
                        : body.substring(0, Math.min(body.length(), 140)).replace('\n', ' ');
                matchedNotes.add("• " + title + (subj.isEmpty() ? "" : " (" + subj + ")") + ": " + snippet);
            }
        }

        // 2. SGPA / CGPA / CIE / Marks questions
        if (ql.contains("sgpa") || ql.contains("cgpa") || ql.contains("gpa") || ql.contains("cie") || ql.contains("mark") || ql.contains("grade")) {
            JSONArray gpaList = GpaCalculator.subjects(app);
            if (gpaList.length() > 0) {
                double sgpa = GpaCalculator.calculateSgpa(gpaList);
                out.append(String.format(Locale.US, "📊 Your current calculated SGPA is %.2f across %d subjects.\n\n", sgpa, gpaList.length()));
            } else {
                out.append("📊 You haven't added subjects in SGPA & CIE yet.\n\n");
            }
            out.append("Tips to boost your score:\n")
                    .append("• Aim for 40+/50 in CIE internals (tests + assignments/labs) so you need fewer marks in SEE.\n")
                    .append("• Open Engineering → SGPA & CIE to simulate exact SEE targets for each subject.\n");
        }

        // 3. Today's plan / classes / tasks / focus / exam
        if (ql.contains("plan") || ql.contains("today") || ql.contains("task") || ql.contains("class") || ql.contains("exam") || ql.contains("schedule") || ql.contains("study")) {
            LocalDate today = LocalDate.now();
            JSONArray slots = EngineeringPlanner.today(app, today);
            List<JSONObject> tasks = WorkspaceData.sortedTasks(app, false);
            int focusMin = FocusEngine.dailyMinutes(app);
            int streak = FocusEngine.streakDays(app);
            out.append("🗓️ Today's Study Snapshot:\n")
                    .append("• Classes today: ").append(slots.length()).append("\n")
                    .append("• Open tasks: ").append(tasks.size()).append("\n")
                    .append("• Focus done today: ").append(focusMin).append(" min (").append(streak).append("-day streak)\n");
            if (!tasks.isEmpty()) {
                out.append("\nTop priority tasks:\n");
                for (int i = 0; i < Math.min(3, tasks.size()); i++) {
                    JSONObject t = tasks.get(i);
                    out.append("  ").append(i + 1).append(". ").append(t.optString("title", "Task"));
                    String due = t.optString("due", "");
                    if (!due.isEmpty()) out.append(" (due ").append(due).append(")");
                    out.append("\n");
                }
            }
            out.append("\nRecommended 25-5-25 Sprint:\n")
                    .append("1. Start a 25m Focus session on your highest-priority subject.\n")
                    .append("2. Review 10 flashcards in Review Cards during your break.\n")
                    .append("3. Mark completed syllabus modules in Engineering → Syllabus.\n");
        }

        // 4. Subject / Syllabus lookup
        JSONArray subjects = BundledCatalog.subjects(app);
        List<String> matchedSubjects = new ArrayList<>();
        for (int i = 0; i < subjects.length(); i++) {
            JSONObject s = subjects.optJSONObject(i);
            if (s == null) continue;
            String code = s.optString("code", "");
            String title = s.optString("title", "");
            String hay = (code + " " + title).toLowerCase(Locale.ROOT);
            for (String w : words) {
                if (w.length() >= 2 && hay.contains(w)) {
                    matchedSubjects.add("• " + code + " — " + title);
                    break;
                }
            }
        }
        if (!matchedSubjects.isEmpty()) {
            if (out.length() > 0) out.append("\n");
            out.append("📚 Matching Subjects in your Semester:\n");
            for (int i = 0; i < Math.min(5, matchedSubjects.size()); i++) {
                out.append(matchedSubjects.get(i)).append("\n");
            }
            out.append("Open Engineering → Cloud PDFs or Subjects to download the module notes & question banks.\n");
        }

        if (!matchedNotes.isEmpty()) {
            if (out.length() > 0) out.append("\n");
            out.append("📝 Matching Notes from your Library:\n");
            for (int i = 0; i < Math.min(4, matchedNotes.size()); i++) {
                out.append(matchedNotes.get(i)).append("\n");
            }
        }

        // 5. General fallback if question didn't hit a specific keyword
        if (out.length() == 0) {
            out.append("🤖 Semestra Study Assistant\n\n")
                    .append("Here is how to tackle \"").append(q).append("\":\n")
                    .append("1. Break the topic into 3 core definitions, 1 diagram/architecture, and 2 solved examples.\n")
                    .append("2. Check Engineering → Cloud PDFs for module notes and previous question papers.\n")
                    .append("3. Use Study Focus (25m Pomodoro) and test yourself with Review Flashcards.\n\n")
                    .append("Tip: Ask me about your SGPA, today's plan, tasks, or any subject (e.g. OS, DSA, Java, DDCO)!");
        }
        return out.toString().trim();
    }

    private static String readLimited(InputStream input) throws IOException {
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                if (output.size() + count > 64_000) throw new IOException("AI response is too large.");
                output.write(buffer, 0, count);
            }
            return output.toString("UTF-8");
        }
    }
}

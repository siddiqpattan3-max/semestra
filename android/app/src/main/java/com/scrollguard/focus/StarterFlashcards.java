package com.scrollguard.focus;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Built-in VTU 2025 Semester 3 starter flashcards for Object Oriented Programming with Java (1BCS302). */
final class StarterFlashcards {

    private static final String SUBJECT = "1BCS302 · OOP with Java";
    private static final String[][] JAVA_1BCS302_CARDS = {
            {
                    "starter-1bcs302-01",
                    "What are the Three OOP Principles in Java (Module 1)?",
                    "Encapsulation (wrapping data and code together with access control), Inheritance (acquiring properties/methods from another class), and Polymorphism (one interface, multiple implementations)."
            },
            {
                    "starter-1bcs302-02",
                    "Widening vs Narrowing type conversion in Java (Module 1)?",
                    "Widening happens automatically when assigning a smaller compatible type to a larger one (e.g. int to double). Narrowing requires an explicit cast like (int) 9.8 and may truncate data."
            },
            {
                    "starter-1bcs302-03",
                    "What is the difference between & and && in Java (Module 1)?",
                    "&& is the short-circuit logical AND: if the left operand is false, the right operand is not evaluated. & evaluates both sides (and also acts as bitwise AND on integers)."
            },
            {
                    "starter-1bcs302-04",
                    "Method Overloading vs Method Overriding (Modules 2 & 3)?",
                    "Overloading shares a method name in the same class with different parameter lists (compile-time). Overriding redefines an inherited method with the same signature in a subclass (runtime dispatch)."
            },
            {
                    "starter-1bcs302-05",
                    "What constraints apply to static methods in Java (Module 2)?",
                    "A static method belongs to the class, can be called without an object, cannot directly access non-static fields/methods, and cannot use this or super."
            },
            {
                    "starter-1bcs302-06",
                    "How do the three uses of final behave in Java (Modules 2 & 3)?",
                    "final variable cannot be reassigned (constant); final method cannot be overridden by subclasses; final class cannot be inherited/subclassed."
            },
            {
                    "starter-1bcs302-07",
                    "How does Dynamic Method Dispatch work in Java (Module 3)?",
                    "When a superclass reference points to a subclass object, the JVM resolves overridden method calls based on the runtime object type rather than the reference type."
            },
            {
                    "starter-1bcs302-08",
                    "What interface method types exist in modern Java (Module 3)?",
                    "Abstract methods (implicitly public abstract), default methods (instance implementation inherited/overridable), static methods (called on interface name), and private helper methods."
            },
            {
                    "starter-1bcs302-09",
                    "Checked vs Unchecked Exceptions in Java (Module 4)?",
                    "Checked exceptions (e.g., IOException, SQLException) must be caught or declared with throws at compile time. Unchecked exceptions extend RuntimeException and Error and do not require declaration."
            },
            {
                    "starter-1bcs302-10",
                    "What do Thread.isAlive() and Thread.join() do (Module 4)?",
                    "isAlive() returns true while a thread is running and has not terminated. join() makes the calling thread pause until the target thread finishes execution."
            },
            {
                    "starter-1bcs302-11",
                    "What is the difference between Enum.values() and Enum.valueOf(String) (Module 5)?",
                    "values() returns an array of all enum constants in declaration order. valueOf(name) returns the matching enum constant or throws IllegalArgumentException if none matches."
            },
            {
                    "starter-1bcs302-12",
                    "What are Autoboxing, Unboxing, and Generics restrictions in Java (Module 5)?",
                    "Autoboxing automatically converts primitives to wrappers (int -> Integer) and unboxing reverses it. Generics provide compile-time type safety but cannot take primitive type arguments like int."
            }
    };

    private static final String[][] SEM3_CORE_CARDS = {
            {"starter-1bcs301-01", "1BCS301 · Math III", "State Bayes' Theorem.", "P(A|B) = [P(B|A) * P(A)] / P(B), used to update prior probabilities given observed evidence."},
            {"starter-1bcs301-02", "1BCS301 · Math III", "Mean and Variance of Binomial vs Poisson distribution?", "Binomial: Mean = np, Variance = npq. Poisson: Mean = λ, Variance = λ (used for rare events when n is large and p is small)."},
            {"starter-1bcs301-03", "1BCS301 · Math III", "What is the Central Limit Theorem?", "For large sample sizes (n >= 30), the sampling distribution of the sample mean approaches a Normal distribution regardless of population shape."},
            {"starter-1bcs303-01", "1BCS303 · DD&CO", "Multiplexer vs Decoder?", "A Multiplexer selects 1 of 2^n data inputs onto a single output using n select lines. A Decoder converts an n-bit binary input into up to 2^n unique output lines."},
            {"starter-1bcs303-02", "1BCS303 · DD&CO", "Difference between SR, JK, D, and T Flip-Flops?", "SR has invalid S=R=1 state; JK fixes it by toggling when J=K=1; D stores/delays input (Qnext = D); T toggles output when T=1."},
            {"starter-1bcs303-03", "1BCS303 · DD&CO", "What are the 3 types of Pipeline Hazards?", "Structural (hardware resource conflict), Data (instruction depends on result of a prior uncompleted instruction), and Control/Branch hazards."},
            {"starter-1bcs304-01", "1BCS304 · OS", "What are the 4 Coffman conditions for Deadlock?", "Mutual Exclusion, Hold and Wait, No Preemption, and Circular Wait. Breaking any one prevents deadlock."},
            {"starter-1bcs304-02", "1BCS304 · OS", "Paging vs Segmentation?", "Paging divides memory into fixed-size frames/pages (avoids external fragmentation). Segmentation divides into variable-size logical units (code, stack, data)."},
            {"starter-1bcs304-03", "1BCS304 · OS", "What is Thrashing in Virtual Memory?", "When a system spends more time swapping pages in and out than executing instructions due to insufficient frames for active working sets."},
            {"starter-1bcs305-01", "1BCS305 · DSA", "Infix to Postfix conversion rule using a Stack?", "Operands go straight to output; operators push onto stack after popping higher-or-equal precedence operators; ')' pops until '('."},
            {"starter-1bcs305-02", "1BCS305 · DSA", "Inorder, Preorder, and Postorder traversal orders?", "Inorder: Left-Root-Right (gives sorted order in a BST). Preorder: Root-Left-Right. Postorder: Left-Right-Root."},
            {"starter-1bcs305-03", "1BCS305 · DSA", "Open Addressing vs Separate Chaining in Hashing?", "Separate Chaining stores colliding keys in linked lists at each bucket. Open Addressing (Linear/Quadratic probing) finds the next empty slot in the table itself."}
    };

    private StarterFlashcards() { }

    static int pendingSem3CoreCount(Context context) {
        JSONArray existing = WorkspaceData.read(context, "cards");
        Set<String> seenIds = new HashSet<>();
        Set<String> seenQuestions = new HashSet<>();
        collectSeen(existing, seenIds, seenQuestions);
        int missing = 0;
        for (String[] entry : SEM3_CORE_CARDS) {
            if (!alreadyPresent(new String[]{entry[0], entry[2], entry[3]}, seenIds, seenQuestions)) missing++;
        }
        return missing;
    }

    static int installSem3CoreDeck(Context context) {
        JSONArray all = WorkspaceData.read(context, "cards");
        Set<String> seenIds = new HashSet<>();
        Set<String> seenQuestions = new HashSet<>();
        collectSeen(all, seenIds, seenQuestions);
        int added = 0;
        String today = LocalDate.now().toString();
        for (String[] entry : SEM3_CORE_CARDS) {
            if (all.length() >= 500) break;
            if (alreadyPresent(new String[]{entry[0], entry[2], entry[3]}, seenIds, seenQuestions)) continue;
            try {
                all.put(new JSONObject()
                        .put("id", entry[0])
                        .put("subject", entry[1])
                        .put("question", entry[2])
                        .put("answer", entry[3])
                        .put("due", today)
                        .put("interval", 0));
                seenIds.add(entry[0]);
                seenQuestions.add(normalize(entry[2]));
                added++;
            } catch (JSONException ignored) { }
        }
        if (added > 0) WorkspaceData.save(context, "cards", all);
        return added;
    }

    static int pendingJavaCount(Context context) {
        JSONArray existing = WorkspaceData.read(context, "cards");
        Set<String> seenIds = new HashSet<>();
        Set<String> seenQuestions = new HashSet<>();
        collectSeen(existing, seenIds, seenQuestions);
        int missing = 0;
        for (String[] entry : JAVA_1BCS302_CARDS) {
            if (!alreadyPresent(entry, seenIds, seenQuestions)) missing++;
        }
        return missing;
    }

    static int installJavaStarterDeck(Context context) {
        JSONArray all = WorkspaceData.read(context, "cards");
        Set<String> seenIds = new HashSet<>();
        Set<String> seenQuestions = new HashSet<>();
        collectSeen(all, seenIds, seenQuestions);
        int added = 0;
        String today = LocalDate.now().toString();
        for (String[] entry : JAVA_1BCS302_CARDS) {
            if (all.length() >= 500) break;
            if (alreadyPresent(entry, seenIds, seenQuestions)) continue;
            try {
                all.put(new JSONObject()
                        .put("id", entry[0])
                        .put("subject", SUBJECT)
                        .put("question", entry[1])
                        .put("answer", entry[2])
                        .put("due", today)
                        .put("interval", 0));
                seenIds.add(entry[0]);
                seenQuestions.add(normalize(entry[1]));
                added++;
            } catch (JSONException ignored) { }
        }
        if (added > 0) WorkspaceData.save(context, "cards", all);
        return added;
    }

    private static void collectSeen(JSONArray cards, Set<String> seenIds, Set<String> seenQuestions) {
        for (int i = 0; i < cards.length(); i++) {
            JSONObject item = cards.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString("id").trim();
            if (!id.isEmpty()) seenIds.add(id);
            String question = normalize(item.optString("question"));
            if (!question.isEmpty()) seenQuestions.add(question);
        }
    }

    private static boolean alreadyPresent(String[] entry, Set<String> seenIds, Set<String> seenQuestions) {
        return seenIds.contains(entry[0]) || seenQuestions.contains(normalize(entry[1]));
    }

    private static String normalize(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }
}

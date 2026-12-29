package io.github.mickeygz1313.musequest;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Beta8: the user's own Muse name. First launch asks "What's your
 * Muse's name?"; Settings can edit it any time. The name drives the
 * Call button, caption speaker label, status/bubble/notification text,
 * and the offline wake phrase ("Hey, <name>"), with "Hey, Muse" kept
 * as a fallback wake phrase when a custom name is set.
 */
final class MuseName {

    static final String PREF = "museName";
    static final String PREF_PRON = "musePronunciation";
    static final String DEFAULT = "Muse";
    static final int MAX_LEN = 24;

    private MuseName() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("musse", Context.MODE_PRIVATE);
    }

    /** True once the user has saved or skipped the first-run setup. */
    static boolean isSet(Context ctx) {
        String v = prefs(ctx).getString(PREF, null);
        return v != null && !v.trim().isEmpty();
    }

    /** Display name; DEFAULT until setup is done. */
    static String get(Context ctx) {
        String v = prefs(ctx).getString(PREF, null);
        String clean = sanitize(v);
        return clean.isEmpty() ? DEFAULT : clean;
    }

    static void set(Context ctx, String raw) {
        String clean = sanitize(raw);
        prefs(ctx).edit().putString(PREF, clean.isEmpty() ? DEFAULT : clean).apply();
    }

    /**
     * Trim, collapse whitespace, cap length and word count so buttons
     * and the wake grammar stay sane. Keeps the user's capitalization
     * for display. Returns "" for null/blank input.
     */
    static String sanitize(String raw) {
        if (raw == null) return "";
        String s = raw.trim().replaceAll("\\s+", " ");
        // Strip characters that break labels/grammar; keep letters,
        // digits, spaces, hyphens and apostrophes.
        s = s.replaceAll("[^\\p{L}\\p{N} '\\-]", "").trim()
                .replaceAll("\\s+", " ");
        String[] words = s.split(" ");
        if (words.length > 3) {
            s = words[0] + " " + words[1] + " " + words[2];
        }
        if (s.length() > MAX_LEN) {
            s = s.substring(0, MAX_LEN).trim();
            int sp = s.lastIndexOf(' ');
            if (sp > 8) s = s.substring(0, sp).trim();
        }
        return s;
    }

    /**
     * Lowercase spoken form for the Vosk grammar: hyphens/apostrophes
     * become word breaks/dropped, digits dropped (the small English
     * model has no digit words in a name grammar). May return "" for
     * names with no speakable letters; callers fall back to "muse".
     */
    static String spoken(String displayName) {
        if (displayName == null) return "";
        String s = displayName.toLowerCase(java.util.Locale.US)
                .replace('-', ' ')
                .replace("'", "")
                .replaceAll("[^a-z ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return s;
    }

    /** Beta9 wake pronunciation (how the name sounds), "" if unset. */
    static String pronunciation(Context ctx) {
        String v = prefs(ctx).getString(PREF_PRON, "");
        return v == null ? "" : sanitize(v);
    }

    static void setPronunciation(Context ctx, String raw) {
        prefs(ctx).edit().putString(PREF_PRON, sanitize(raw)).apply();
    }

    static String spokenOrDefault(Context ctx) {
        // Pronunciation wins for the wake grammar; blank = name.
        String s = spoken(pronunciation(ctx));
        if (s.isEmpty()) s = spoken(get(ctx));
        return s.isEmpty() ? "muse" : s;
    }

    /** Caption speaker label, e.g. "MUSE". */
    static String speakerLabel(Context ctx) {
        return get(ctx).toUpperCase(java.util.Locale.US);
    }
}

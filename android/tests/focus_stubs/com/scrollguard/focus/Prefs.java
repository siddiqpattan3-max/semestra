package com.scrollguard.focus;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.Map;
final class Prefs {
    static final Store STORE = new Store();
    static boolean strict;
    static SharedPreferences get(Context c) { return STORE; }
    static boolean strict(Context c) { return strict; }
    static final class Store implements SharedPreferences, SharedPreferences.Editor {
        final Map<String, Object> values = new HashMap<>();
        public String getString(String k, String f) { return values.containsKey(k) ? (String) values.get(k) : f; }
        public long getLong(String k, long f) { return values.containsKey(k) ? (Long) values.get(k) : f; }
        public int getInt(String k, int f) { return values.containsKey(k) ? (Integer) values.get(k) : f; }
        public Editor edit() { return this; }
        public Editor putString(String k, String v) { values.put(k, v); return this; }
        public Editor putLong(String k, long v) { values.put(k, v); return this; }
        public Editor putInt(String k, int v) { values.put(k, v); return this; }
        public Editor putBoolean(String k, boolean v) { values.put(k, v); return this; }
        public Editor remove(String k) { values.remove(k); return this; }
        public void apply() { }
    }
}

package android.content;
public interface SharedPreferences {
    String getString(String key, String fallback);
    long getLong(String key, long fallback);
    int getInt(String key, int fallback);
    Editor edit();
    interface Editor {
        Editor putBoolean(String key, boolean value);
        Editor putString(String key, String value);
        Editor putLong(String key, long value);
        Editor putInt(String key, int value);
        Editor remove(String key);
        void apply();
    }
}

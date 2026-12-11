package android.content;
import java.util.Map;
import java.util.Set;
public interface SharedPreferences {
    boolean getBoolean(String key, boolean defValue);
    float getFloat(String key, float defValue);
    long getLong(String key, long defValue);
    int getInt(String key, int defValue);
    String getString(String key, String defValue);
    Set<String> getStringSet(String key, Set<String> defValues);
    boolean contains(String key);
    Map<String, ?> getAll();
    Editor edit();
    void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);
    void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);
    interface OnSharedPreferenceChangeListener {
        void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key);
    }
    interface Editor {
        Editor putBoolean(String key, boolean value);
        Editor putFloat(String key, float value);
        Editor putLong(String key, long value);
        Editor putInt(String key, int value);
        Editor putString(String key, String value);
        Editor putStringSet(String key, Set<String> values);
        Editor remove(String key);
        void apply();
        boolean commit();
    }
}

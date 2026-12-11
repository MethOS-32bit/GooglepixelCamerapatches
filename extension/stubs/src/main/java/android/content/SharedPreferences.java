package android.content;
import java.util.Map;
public interface SharedPreferences {
    boolean getBoolean(String key, boolean defValue);
    float getFloat(String key, float defValue);
    boolean contains(String key);
    Map<String, ?> getAll();
    Editor edit();
    interface Editor {
        Editor putBoolean(String key, boolean value);
        Editor putFloat(String key, float value);
        Editor remove(String key);
        void apply();
    }
}

package android.app;
import android.os.Bundle;
public class Application extends Activity {
    public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) { throw new RuntimeException(); }
    public interface ActivityLifecycleCallbacks {
        void onActivityCreated(Activity activity, Bundle savedInstanceState);
        void onActivityStarted(Activity activity);
        void onActivityResumed(Activity activity);
        void onActivityPaused(Activity activity);
        void onActivityStopped(Activity activity);
        void onActivitySaveInstanceState(Activity activity, Bundle outState);
        void onActivityDestroyed(Activity activity);
    }
}

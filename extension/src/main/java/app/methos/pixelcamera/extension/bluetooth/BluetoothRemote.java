package app.methos.pixelcamera.extension.bluetooth;

import android.app.Activity;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Locale;

import app.methos.pixelcamera.extension.quickaccess.QuickAccessHost;
import app.methos.pixelcamera.extension.quickaccess.QuickAccessPanel;
import app.methos.pixelcamera.extension.quickaccess.QuickAccessPresets;

/**
 * Controls the viewfinder's Quick access panel from buttons on a Bluetooth device (a remote,
 * keyboard, game controller or shutter remote), as bound in Settings > General > Bluetooth remote.
 *
 * <ul>
 *   <li>Open or close: opens the panel, which stays open for the chosen time, or closes it.</li>
 *   <li>Next / previous control: selects a control on the panel, left side first.</li>
 *   <li>Increase / decrease: moves the selected control's slider by the chosen step. Holding the
 *       button repeats it.</li>
 * </ul>
 *
 * Any of them opens the panel when it is closed; that press only opens it. A label at the top of
 * the viewfinder shows the selected control and its position.
 */
@SuppressWarnings("unused")
public final class BluetoothRemote {
    private static final String TAG = "MorpheBluetoothRemote";
    private static final int ANDROID_CONTENT_ID = 0x01020002; // android.R.id.content
    private static final long LABEL_MS = 2000;

    private static WeakReference<Object> controller = new WeakReference<Object>(null);
    /** The selected control's key; kept when the panel closes, so reopening keeps the selection. */
    private static String selectedKey;

    private static WeakReference<TextView> label = new WeakReference<TextView>(null);
    private static final Runnable HIDE_LABEL = new Runnable() {
        @Override
        public void run() {
            TextView view = label.get();
            if (view != null) view.setVisibility(View.GONE);
        }
    };

    private BluetoothRemote() {
    }

    // region Hooks

    /** The Quick access controller was created. Called from its constructor. */
    public static void onControllerCreated(Object quickAccessController) {
        controller = new WeakReference<Object>(quickAccessController);
    }

    /**
     * A key event reached an activity. Returns true when it was a bound button and was handled,
     * so the app does not see it (a bound volume button, for example, no longer takes a photo).
     */
    public static boolean dispatchKeyEvent(Object activity, KeyEvent event) {
        try {
            if (!(activity instanceof Activity) || event == null || !isCameraActivity(activity)) return false;
            if (!RemoteSettings.isEnabled()) return false;
            int action = RemoteSettings.actionFor(event);
            if (action < 0) return false;

            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                boolean repeat = event.getRepeatCount() > 0;
                if (!repeat || action == RemoteSettings.INCREASE || action == RemoteSettings.DECREASE) {
                    perform((Activity) activity, action, repeat);
                }
            }
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "dispatchKeyEvent failed", t);
            return false;
        }
    }

    // endregion

    // region Actions

    private static void perform(Activity activity, int action, boolean repeat) {
        Object host = controller.get();
        if (!(host instanceof QuickAccessPanel) || !(host instanceof QuickAccessHost)) {
            showLabel(activity, "Quick access controls aren't ready");
            return;
        }
        QuickAccessPanel panel = (QuickAccessPanel) host;

        if (action == RemoteSettings.TOGGLE_PANEL) {
            if (QuickAccessPresets.isPanelShown(host)) {
                panel.morpheHidePanel();
                hideLabel();
            } else {
                open(activity, host, panel);
            }
            return;
        }

        if (!QuickAccessPresets.isPanelShown(host)) {
            // A held button keeps repeating: don't reopen the panel after it times out mid-hold.
            if (!repeat) open(activity, host, panel);
            return;
        }

        List<String> keys = QuickAccessPresets.panelControlKeys(host);
        if (keys.isEmpty()) {
            showLabel(activity, "No quick access controls on the panel");
            return;
        }
        int index = Math.max(0, keys.indexOf(selectedKey));

        if (action == RemoteSettings.NEXT_CONTROL) {
            index = (index + 1) % keys.size();
        } else if (action == RemoteSettings.PREVIOUS_CONTROL) {
            index = (index - 1 + keys.size()) % keys.size();
        }
        selectedKey = keys.get(index);
        Object control = QuickAccessPresets.panelControl(host, selectedKey);
        if (control == null) return;

        QuickAccessHost quickAccess = (QuickAccessHost) host;
        float value = quickAccess.morpheGetControlValue(control);
        if (action == RemoteSettings.INCREASE || action == RemoteSettings.DECREASE) {
            float step = RemoteSettings.stepPercent() / 100f;
            float target = clamp(value + (action == RemoteSettings.INCREASE ? step : -step));
            if (Math.abs(target - value) > 0.0001f) {
                quickAccess.morpheSetControlValue(control, target);
                value = quickAccess.morpheGetControlValue(control);
            }
        }
        showControl(activity, keys, index, value);
    }

    private static void open(Activity activity, Object host, QuickAccessPanel panel) {
        panel.morpheShowPanel(RemoteSettings.timeoutSeconds() * 1000);
        if (!QuickAccessPresets.isPanelShown(host)) {
            // The app keeps the panel closed in some modes and while recording.
            showLabel(activity, "Quick access controls aren't available here");
            return;
        }
        List<String> keys = QuickAccessPresets.panelControlKeys(host);
        if (keys.isEmpty()) {
            showLabel(activity, "Quick access controls");
            return;
        }
        int index = Math.max(0, keys.indexOf(selectedKey));
        selectedKey = keys.get(index);
        Object control = QuickAccessPresets.panelControl(host, selectedKey);
        float value = control == null ? 0f : ((QuickAccessHost) host).morpheGetControlValue(control);
        showControl(activity, keys, index, value);
    }

    // endregion

    // region Label

    /** "Brightness  62%   (2 of 6)" */
    private static void showControl(Activity activity, List<String> keys, int index, float value) {
        String text = controlName(keys.get(index)) + "  " + Math.round(clamp(value) * 100) + "%";
        if (keys.size() > 1) text += "   (" + (index + 1) + " of " + keys.size() + ")";
        showLabel(activity, text);
    }

    private static void showLabel(Activity activity, String text) {
        TextView view = label.get();
        if (view == null || !view.isAttachedToWindow() || view.getContext() != activity) {
            view = createLabel(activity);
            if (view == null) return;
        }
        view.setText(text);
        view.setVisibility(View.VISIBLE);
        view.bringToFront();
        view.removeCallbacks(HIDE_LABEL);
        view.postDelayed(HIDE_LABEL, LABEL_MS);
    }

    private static void hideLabel() {
        TextView view = label.get();
        if (view == null) return;
        view.removeCallbacks(HIDE_LABEL);
        view.setVisibility(View.GONE);
    }

    private static TextView createLabel(Activity activity) {
        View content = activity.findViewById(ANDROID_CONTENT_ID);
        if (!(content instanceof FrameLayout)) return null;
        float density = activity.getResources().getDisplayMetrics().density;
        int horizontal = Math.round(16 * density);
        int vertical = Math.round(8 * density);

        TextView view = new TextView(activity);
        view.setTextColor(0xFFFFFFFF);
        view.setTextSize(15);
        view.setGravity(Gravity.CENTER);
        view.setPadding(horizontal, vertical, horizontal, vertical);
        view.setBackgroundColor(0xB3000000);
        view.setElevation(16f);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.topMargin = Math.round(120 * density);
        ((FrameLayout) content).addView(view, params);
        label = new WeakReference<TextView>(view);
        return view;
    }

    // endregion

    // region Utilities

    /** Pixel Camera's own camera screens (CameraActivity, SecureCameraActivity), not its settings. */
    private static boolean isCameraActivity(Object activity) {
        String name = activity.getClass().getName();
        return name.startsWith("com.google.android.apps.camera.") && name.endsWith("CameraActivity");
    }

    /** "WHITE_BALANCE" as "White balance". */
    static String controlName(String key) {
        if (key == null || key.isEmpty()) return "Control";
        String name = key.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    // endregion
}

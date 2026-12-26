package app.methos.pixelcamera.extension.quickaccess;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Save and erase buttons for the viewfinder Quick access controls.
 *
 * <ul>
 *   <li>Save (right side) stores the current position of every control on the panel.</li>
 *   <li>Erase (left side) deletes the stored positions.</li>
 *   <li>Stored positions are applied the first time the panel opens after the camera starts.</li>
 * </ul>
 *
 * The buttons are shown only while the panel is open and the setting is on.
 */
@SuppressWarnings("unused")
public final class QuickAccessPresets {
    private static final String TAG = "MorpheQuickAccess";

    private static final String PREFS_NAME = "morphe_quick_access_presets";
    private static final String KEY_BUTTONS_ENABLED = "buttons_enabled";
    private static final String KEY_PRESET_SAVED = "preset_saved";
    private static final String VALUE_PREFIX = "value_";

    static final String SETTING_TITLE = "Save and erase buttons";

    // Material Symbols "save" and "delete", 24x24 viewport.
    private static final String ICON_SAVE =
            "M17 3H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2V7l-4-4zm-5 16c-1.66 0-3-1.34-3-3s1.34-3 3-3 3 1.34 3 3-1.34 3-3 3zm3-10H5V5h10v4z";
    private static final String ICON_ERASE =
            "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z";

    private static final int ANDROID_CONTENT_ID = 0x01020002; // android.R.id.content
    private static final int BUTTON_SIZE_DP = 44;
    private static final int BUTTON_MARGIN_DP = 16;
    /** How far below the panel's bottom corners the buttons sit, clear of the sliders. */
    private static final int BUTTON_OFFSET_DP = 40;
    /** How often the buttons check that the panel is still open while they show. */
    private static final long VISIBILITY_CHECK_MS = 150;

    private static final WeakHashMap<Object, HostState> HOSTS = new WeakHashMap<Object, HostState>();
    private static Context appContext;

    private QuickAccessPresets() {
    }

    private static final class HostState {
        /** Whether stored positions were already applied for this controller. */
        boolean applied;
        /** Whether the panel being built should receive the stored positions. */
        boolean applying;
        boolean shown;
        /** Controls on the panel, by key, in panel order. */
        final LinkedHashMap<String, Object> controls = new LinkedHashMap<String, Object>();
        WeakReference<View> hostView = new WeakReference<View>(null);
        View saveButton;
        View eraseButton;
        /** Hides the buttons once the panel closes, however it was closed. */
        Runnable visibilityCheck;
    }

    // region Setting

    public static boolean areButtonsEnabled() {
        SharedPreferences prefs = prefs(null);
        return prefs != null && prefs.getBoolean(KEY_BUTTONS_ENABLED, true);
    }

    public static void setButtonsEnabled(boolean enabled) {
        SharedPreferences prefs = prefs(null);
        if (prefs != null) prefs.edit().putBoolean(KEY_BUTTONS_ENABLED, enabled).apply();
    }

    // endregion

    // region Hooks called by the patched Quick access controller

    private static java.lang.ref.WeakReference<Object> controller = new java.lang.ref.WeakReference<Object>(null);

    /** A Quick access controller was created. Called from its constructor. */
    public static void onControllerCreated(Object quickAccessController) {
        controller = new java.lang.ref.WeakReference<Object>(quickAccessController);
    }

    /**
     * The latest Quick access controller (implements {@link QuickAccessHost} and
     * {@link QuickAccessPanel}), or null.
     */
    public static Object controller() {
        return controller.get();
    }

    /** The panel is about to be built and shown. */
    public static void onPanelBuilding(Object host) {
        try {
            HostState state = state(host);
            state.controls.clear();
            state.applying = !state.applied;
            state.applied = true;
            state.shown = true;
            updateButtons((QuickAccessHost) host, state);
        } catch (Throwable t) {
            Log.w(TAG, "onPanelBuilding failed", t);
        }
    }

    /** A control was bound to the panel. Called before its slider reads the control's position. */
    public static void onControlBound(Object host, Object entry, Object control) {
        try {
            QuickAccessHost quickAccessHost = (QuickAccessHost) host;
            HostState state = state(host);
            String key = quickAccessHost.morpheControlKey(entry);
            if (key == null) return;
            state.controls.put(key, control);

            if (!state.applying) return;
            SharedPreferences prefs = prefs(quickAccessHost.morpheQuickAccessView());
            if (prefs == null || !prefs.getBoolean(KEY_PRESET_SAVED, false)) return;
            if (!prefs.contains(VALUE_PREFIX + key)) return;

            float value = clamp(prefs.getFloat(VALUE_PREFIX + key, 0f));
            if (Math.abs(quickAccessHost.morpheGetControlValue(control) - value) > 0.0001f) {
                quickAccessHost.morpheSetControlValue(control, value);
            }
        } catch (Throwable t) {
            Log.w(TAG, "onControlBound failed", t);
        }
    }

    /** The panel was hidden. */
    public static void onPanelHidden(Object host) {
        try {
            HostState state = state(host);
            state.shown = false;
            updateButtons((QuickAccessHost) host, state);
        } catch (Throwable t) {
            Log.w(TAG, "onPanelHidden failed", t);
        }
    }

    // endregion

    // region Panel state, for other features

    /** Whether [host]'s panel is open. */
    public static boolean isPanelShown(Object host) {
        return host != null && state(host).shown && isPanelVisible(host);
    }

    /**
     * The app's own "visible" flag. Several app paths close the panel by writing its state
     * directly, without the hide method that onPanelHidden hooks, so this is the source of truth.
     */
    private static boolean isPanelVisible(Object host) {
        try {
            return ((QuickAccessHost) host).morpheIsPanelVisible();
        } catch (Throwable t) {
            return state(host).shown;
        }
    }

    /** Keys of the controls on [host]'s panel, in panel order (left side, then right side). */
    public static java.util.List<String> panelControlKeys(Object host) {
        if (host == null) return new ArrayList<String>();
        return new ArrayList<String>(state(host).controls.keySet());
    }

    /** The control with [key] on [host]'s panel, or null. */
    public static Object panelControl(Object host, String key) {
        if (host == null || key == null) return null;
        return state(host).controls.get(key);
    }

    // endregion

    // region Save and erase

    private static void save(QuickAccessHost host, HostState state, View button) {
        SharedPreferences prefs = prefs(button);
        if (prefs == null) return;

        SharedPreferences.Editor editor = prefs.edit();
        removeValues(prefs, editor);
        int saved = 0;
        for (Map.Entry<String, Object> entry : state.controls.entrySet()) {
            try {
                editor.putFloat(VALUE_PREFIX + entry.getKey(), clamp(host.morpheGetControlValue(entry.getValue())));
                saved++;
            } catch (Throwable t) {
                Log.w(TAG, "Could not read " + entry.getKey(), t);
            }
        }
        editor.putBoolean(KEY_PRESET_SAVED, saved > 0).apply();

        button.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        toast(button, saved > 0 ? "Quick access controls saved" : "No quick access controls to save");
    }

    private static void erase(View button) {
        SharedPreferences prefs = prefs(button);
        if (prefs == null) return;

        boolean hadPreset = prefs.getBoolean(KEY_PRESET_SAVED, false);
        SharedPreferences.Editor editor = prefs.edit();
        removeValues(prefs, editor);
        editor.remove(KEY_PRESET_SAVED).apply();

        button.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        toast(button, hadPreset ? "Saved quick access controls erased" : "Nothing saved to erase");
    }

    private static void removeValues(SharedPreferences prefs, SharedPreferences.Editor editor) {
        for (String key : new ArrayList<String>(prefs.getAll().keySet())) {
            if (key.startsWith(VALUE_PREFIX)) editor.remove(key);
        }
    }

    // endregion

    // region Buttons

    private static void updateButtons(final QuickAccessHost host, final HostState state) {
        final View hostView = host.morpheQuickAccessView();
        if (hostView == null) return;
        hostView.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (state.shown && !isPanelVisible(host)) state.shown = false;
                    boolean visible = state.shown && areButtonsEnabled();
                    if (visible && !attachButtons(host, state, hostView)) return;
                    if (state.saveButton == null) return;
                    int visibility = visible ? View.VISIBLE : View.GONE;
                    state.saveButton.setVisibility(visibility);
                    state.eraseButton.setVisibility(visibility);
                    if (visible) {
                        layoutButtons(state);
                        state.saveButton.bringToFront();
                        state.eraseButton.bringToFront();
                        watchVisibility(host, state, hostView);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "updateButtons failed", t);
                }
            }
        });
    }

    /** While the buttons show, hides them as soon as the panel is no longer open. */
    private static void watchVisibility(final QuickAccessHost host, final HostState state, final View hostView) {
        if (state.visibilityCheck != null) hostView.removeCallbacks(state.visibilityCheck);
        state.visibilityCheck = new Runnable() {
            @Override
            public void run() {
                if (state.visibilityCheck != this) return;
                if (state.shown && isPanelVisible(host) && hostView.isAttachedToWindow()) {
                    hostView.postDelayed(this, VISIBILITY_CHECK_MS);
                    return;
                }
                state.visibilityCheck = null;
                state.shown = false;
                if (state.saveButton != null) {
                    state.saveButton.setVisibility(View.GONE);
                    state.eraseButton.setVisibility(View.GONE);
                }
            }
        };
        hostView.postDelayed(state.visibilityCheck, VISIBILITY_CHECK_MS);
    }

    /** Adds the buttons to the window content above the panel. Returns false if that is not possible. */
    private static boolean attachButtons(final QuickAccessHost host, final HostState state, View hostView) {
        if (state.saveButton != null && state.hostView.get() == hostView && state.saveButton.isAttachedToWindow()) {
            return true;
        }
        View content = hostView.getRootView().findViewById(ANDROID_CONTENT_ID);
        if (!(content instanceof FrameLayout)) return false;
        FrameLayout root = (FrameLayout) content;
        Context context = hostView.getContext();

        state.hostView = new WeakReference<View>(hostView);
        state.eraseButton = createButton(context, ICON_ERASE, "Erase saved quick access controls");
        state.saveButton = createButton(context, ICON_SAVE, "Save quick access controls");

        state.eraseButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                erase(v);
            }
        });
        state.saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save(host, state, v);
            }
        });

        int size = dp(hostView, BUTTON_SIZE_DP);
        root.addView(state.eraseButton, new FrameLayout.LayoutParams(size, size));
        root.addView(state.saveButton, new FrameLayout.LayoutParams(size, size));

        hostView.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (state.shown) layoutButtons(state);
            }
        });
        return true;
    }

    private static View createButton(Context context, String icon, String description) {
        View button = new View(context);
        button.setBackground(new IconDrawable(icon));
        button.setContentDescription(description);
        button.setElevation(8f);
        return button;
    }

    /** Erase below the bottom-left corner and save below the bottom-right corner of the panel. */
    private static void layoutButtons(HostState state) {
        View hostView = state.hostView.get();
        if (hostView == null || state.saveButton == null) return;
        View root = hostView.getRootView().findViewById(ANDROID_CONTENT_ID);
        if (root == null || hostView.getWidth() == 0) return;

        int[] hostLocation = new int[2];
        int[] rootLocation = new int[2];
        hostView.getLocationInWindow(hostLocation);
        root.getLocationInWindow(rootLocation);
        int left = hostLocation[0] - rootLocation[0];
        int top = hostLocation[1] - rootLocation[1];

        int size = dp(hostView, BUTTON_SIZE_DP);
        int margin = dp(hostView, BUTTON_MARGIN_DP);
        int y = top + hostView.getHeight() - margin - size + dp(hostView, BUTTON_OFFSET_DP);
        // Stay on screen.
        y = Math.min(y, root.getHeight() - margin - size);

        place(state.eraseButton, left + margin, y);
        place(state.saveButton, left + hostView.getWidth() - margin - size, y);
    }

    private static void place(View button, int x, int y) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) button.getLayoutParams();
        if (params.leftMargin == x && params.topMargin == y) return;
        params.gravity = 0x33; // Gravity.TOP | Gravity.LEFT
        params.leftMargin = x;
        params.topMargin = y;
        button.setLayoutParams(params);
    }

    // endregion

    // region Utilities

    private static HostState state(Object host) {
        synchronized (HOSTS) {
            HostState state = HOSTS.get(host);
            if (state == null) {
                state = new HostState();
                HOSTS.put(host, state);
            }
            return state;
        }
    }

    private static SharedPreferences prefs(View view) {
        Context context = context(view);
        return context == null ? null : context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static Context context(View view) {
        if (appContext == null) {
            try {
                appContext = (Context) Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication").invoke(null);
            } catch (Throwable t) {
                Log.w(TAG, "No application context", t);
            }
        }
        if (appContext == null && view != null) return view.getContext();
        return appContext;
    }

    private static void toast(View view, String text) {
        Toast.makeText(view.getContext(), text, Toast.LENGTH_SHORT).show();
    }

    private static int dp(View view, int dp) {
        return Math.round(dp * view.getContext().getResources().getDisplayMetrics().density);
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    // endregion
}

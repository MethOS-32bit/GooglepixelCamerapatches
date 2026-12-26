package app.methos.pixelcamera.extension.bluetooth;

import app.methos.pixelcamera.extension.settings.ScreenText;
import android.app.Activity;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Bluetooth remote settings, opened from Settings > General > Bluetooth remote.
 *
 * Each action has a row: tap "Set button", then press the button on the Bluetooth device to bind it.
 * While waiting, the phone's Back key cancels. Tap "Clear" to remove a binding.
 */
public final class BluetoothRemoteActivity extends Activity {
    private final TextView[] bindingLabels = new TextView[RemoteSettings.ACTION_COUNT];
    private final Button[] bindButtons = new Button[RemoteSettings.ACTION_COUNT];
    /** The action waiting for a button press, or -1. */
    private int listening = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("Bluetooth remote");

        float density = getResources().getDisplayMetrics().density;
        int padding = Math.round(20 * density);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(padding, padding, padding, padding);

        Switch enabled = new Switch(this);
        enabled.setText("Use Bluetooth remote");
        enabled.setTextSize(17);
        enabled.setChecked(RemoteSettings.isEnabled());
        enabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                RemoteSettings.setEnabled(isChecked);
            }
        });
        list.addView(enabled);

        list.addView(text(
                "Control the viewfinder's quick access controls from a Bluetooth remote, keyboard, game " +
                        "controller or shutter remote. Pair the device in Android's Bluetooth settings first.\n\n" +
                        "Tap Set button, then press the button on your device. Buttons work while the camera " +
                        "is open; a bound button no longer does what it did before in the camera (a bound " +
                        "volume button no longer takes a photo).",
                14, padding));

        for (int action = 0; action < RemoteSettings.ACTION_COUNT; action++) {
            list.addView(bindingRow(action, padding));
        }

        list.addView(text("Adjustments", 14, padding));
        list.addView(choiceRow("Step size", RemoteSettings.stepLabel(), padding, new Choice() {
            @Override
            public String next() {
                return RemoteSettings.nextStep();
            }
        }));
        list.addView(choiceRow("Keep the panel open for", RemoteSettings.timeoutLabel(), padding, new Choice() {
            @Override
            public String next() {
                return RemoteSettings.nextTimeout();
            }
        }));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
        ScreenText.brighten(scroll);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (listening < 0) return super.dispatchKeyEvent(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() > 0) return true;

        InputDevice device = event.getDevice();
        boolean builtIn = device == null || device.isVirtual();
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && builtIn) {
            stopListening();
            return true;
        }
        if (device == null || device.isVirtual()) {
            Toast.makeText(this, "Press a button on your Bluetooth device", Toast.LENGTH_SHORT).show();
            return true;
        }

        int action = listening;
        RemoteSettings.bind(action, event);
        stopListening();
        refresh();
        Toast.makeText(this, RemoteSettings.title(action) + ": " + RemoteSettings.bindingLabel(action),
                Toast.LENGTH_SHORT).show();
        return true;
    }

    @Override
    protected void onPause() {
        stopListening();
        super.onPause();
    }

    // region Rows

    private View bindingRow(final int action, int padding) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, padding / 2, 0, padding / 2);

        TextView title = new TextView(this);
        title.setText(RemoteSettings.title(action));
        title.setTextSize(17);
        row.addView(title);

        TextView binding = new TextView(this);
        binding.setTextSize(14);
        binding.setAlpha(0.7f);
        bindingLabels[action] = binding;
        row.addView(binding);

        LinearLayout buttons = new LinearLayout(this);
        Button bind = new Button(this);
        bind.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listening == action) {
                    stopListening();
                } else {
                    startListening(action);
                }
            }
        });
        bindButtons[action] = bind;
        buttons.addView(bind);

        Button clear = new Button(this);
        clear.setText("Clear");
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listening == action) stopListening();
                RemoteSettings.clear(action);
                refresh();
            }
        });
        buttons.addView(clear);
        row.addView(buttons);

        refresh(action);
        return row;
    }

    private interface Choice {
        String next();
    }

    private View choiceRow(String title, String value, int padding, final Choice choice) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, padding / 2, 0, padding / 2);
        row.setClickable(true);

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(17);
        row.addView(titleView);

        final TextView valueView = new TextView(this);
        valueView.setText(value);
        valueView.setTextSize(14);
        valueView.setAlpha(0.7f);
        row.addView(valueView);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                valueView.setText(choice.next());
            }
        });
        return row;
    }

    private TextView text(String text, float size, int padding) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setPadding(0, padding, 0, padding / 2);
        return view;
    }

    // endregion

    // region Listening

    private void startListening(int action) {
        listening = action;
        refresh();
    }

    private void stopListening() {
        if (listening < 0) return;
        listening = -1;
        refresh();
    }

    private void refresh() {
        for (int action = 0; action < RemoteSettings.ACTION_COUNT; action++) refresh(action);
    }

    private void refresh(int action) {
        if (bindingLabels[action] == null) return;
        if (listening == action) {
            bindingLabels[action].setText("Press a button on your Bluetooth device…");
            bindButtons[action].setText("Cancel");
        } else {
            bindingLabels[action].setText(RemoteSettings.bindingLabel(action));
            bindButtons[action].setText("Set button");
        }
    }

    // endregion

    private static int platformStyle(String name) {
        try {
            return Class.forName("android.R$style").getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}

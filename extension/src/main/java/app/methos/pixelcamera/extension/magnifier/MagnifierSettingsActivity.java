package app.methos.pixelcamera.extension.magnifier;

import app.methos.pixelcamera.extension.settings.ScreenText;
import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Focus magnifier settings, opened from Settings > General > Focus magnifier settings, or by long-pressing the viewfinder button. */
public final class MagnifierSettingsActivity extends Activity {
    private interface Choice {
        String next();
    }

    private Switch enabledSwitch;

    @Override
    protected void onResume() {
        super.onResume();
        if (enabledSwitch != null) enabledSwitch.setChecked(MagnifierSettings.isEnabled());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("Focus magnifier");

        float density = getResources().getDisplayMetrics().density;
        int padding = Math.round(20 * density);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(padding, padding, padding, padding);

        Switch enabled = new Switch(this);
        enabled.setText("Show focus magnifier");
        enabled.setTextSize(17);
        enabled.setChecked(MagnifierSettings.isEnabled());
        enabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                MagnifierSettings.setEnabled(isChecked);
            }
        });
        list.addView(enabled);
        enabledSwitch = enabled;

        Switch button = new Switch(this);
        button.setText("Show button on the viewfinder");
        button.setTextSize(17);
        button.setPadding(0, padding / 2, 0, 0);
        button.setChecked(MagnifierSettings.showButton());
        button.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                MagnifierSettings.setShowButton(isChecked);
            }
        });
        list.addView(button);

        TextView hint = new TextView(this);
        hint.setText("A round magnifier over the viewfinder shows the area under its centre up close, so " +
                "you can see whether it is in focus. It starts in the middle of the viewfinder: drag it to " +
                "check another spot, and tap it to focus there.\n\nThe magnifier button at the top right of the " +
                "viewfinder turns it on and off; long-press the button to open these settings.\n\nIt magnifies the live preview, so at high " +
                "magnification you see the preview's own pixels rather than the full photo detail.");
        hint.setTextSize(14);
        hint.setPadding(0, padding, 0, padding / 2);
        list.addView(hint);

        list.addView(choiceRow("Magnification", MagnifierSettings.magnificationLabel(), padding, new Choice() {
            @Override
            public String next() {
                return MagnifierSettings.nextMagnification();
            }
        }));
        list.addView(choiceRow("Size", MagnifierSettings.sizeLabel(), padding, new Choice() {
            @Override
            public String next() {
                return MagnifierSettings.nextSize();
            }
        }));
        list.addView(choiceRow("Move back to the middle", "Tap to put the magnifier back in the middle of the viewfinder",
                padding, new Choice() {
                    @Override
                    public String next() {
                        MagnifierSettings.resetCenter();
                        Toast.makeText(MagnifierSettingsActivity.this, "The magnifier will start in the middle",
                                Toast.LENGTH_SHORT).show();
                        return "Tap to put the magnifier back in the middle of the viewfinder";
                    }
                }));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
        ScreenText.brighten(scroll);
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

    private static int platformStyle(String name) {
        try {
            return Class.forName("android.R$style").getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}

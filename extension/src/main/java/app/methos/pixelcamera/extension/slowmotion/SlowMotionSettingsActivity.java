package app.methos.pixelcamera.extension.slowmotion;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Slow motion settings: one row per setting; tap a row to go to its next choice. Opened from
 * Settings > General > Slow motion.
 */
public final class SlowMotionSettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("Slow motion");

        float density = getResources().getDisplayMetrics().density;
        int padding = Math.round(20 * density);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(padding, padding, padding, padding);

        TextView hint = new TextView(this);
        hint.setText("Settings for Pixel Camera's Slow motion mode. The mode records at 120 fps (1/4x) or 240 fps (1/8x); the file plays at the playback frame rate, so it is slowed down in any player or editor without conforming.\n\nChanges apply to the next recording. Tap a setting to change it.");
        hint.setTextSize(14);
        hint.setPadding(0, padding, 0, padding / 2);
        list.addView(hint);

        for (final SlowMotionSettings.Option option : SlowMotionSettings.ALL) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, padding / 2, 0, padding / 2);
            row.setClickable(true);

            TextView title = new TextView(this);
            title.setText(option.title);
            title.setTextSize(17);
            row.addView(title);

            final TextView value = new TextView(this);
            value.setText(SlowMotionSettings.label(this, option));
            value.setTextSize(14);
            value.setAlpha(0.7f);
            row.addView(value);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    value.setText(SlowMotionSettings.next(SlowMotionSettingsActivity.this, option));
                }
            });
            list.addView(row);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
    }

    private static int platformStyle(String name) {
        try {
            return Class.forName("android.R$style").getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}

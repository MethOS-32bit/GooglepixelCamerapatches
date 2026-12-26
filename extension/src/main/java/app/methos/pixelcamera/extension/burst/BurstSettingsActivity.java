package app.methos.pixelcamera.extension.burst;

import app.methos.pixelcamera.extension.settings.ScreenText;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Burst camera settings: one row per setting; tap a row to go to its next choice. Opened from
 * Settings > General > Burst camera, and from the burst camera's settings button.
 */
public final class BurstSettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("Burst camera");

        float density = getResources().getDisplayMetrics().density;
        int padding = Math.round(20 * density);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(padding, padding, padding, padding);

        Button open = new Button(this);
        open.setText("Open burst camera");
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(BurstSettingsActivity.this, BurstActivity.class));
                finish();
            }
        });
        list.addView(open);

        TextView hint = new TextView(this);
        hint.setText("Tap a setting to change it.");
        hint.setTextSize(14);
        hint.setPadding(0, padding, 0, padding / 2);
        list.addView(hint);

        for (final BurstSettings.Option option : BurstSettings.ALL) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, padding / 2, 0, padding / 2);
            row.setClickable(true);

            TextView title = new TextView(this);
            title.setText(option.title);
            title.setTextSize(17);
            row.addView(title);

            final TextView value = new TextView(this);
            value.setText(BurstSettings.label(this, option));
            value.setTextSize(14);
            value.setAlpha(0.7f);
            row.addView(value);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    value.setText(BurstSettings.next(BurstSettingsActivity.this, option));
                }
            });
            list.addView(row);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
        ScreenText.brighten(scroll);
    }

    private static int platformStyle(String name) {
        try {
            return Class.forName("android.R$style").getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}

package app.methos.pixelcamera.extension.autosnap;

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
 * AutoSnap camera settings: one row per setting; tap a row to go to its next choice. Opened from
 * Settings > General > AutoSnap camera, and from the AutoSnap camera's settings button.
 */
public final class AutoSnapSettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("AutoSnap camera");

        float density = getResources().getDisplayMetrics().density;
        int padding = Math.round(20 * density);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(padding, padding, padding, padding);

        Button open = new Button(this);
        open.setText("Open AutoSnap camera");
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(AutoSnapSettingsActivity.this, AutoSnapActivity.class));
                finish();
            }
        });
        list.addView(open);

        TextView hint = new TextView(this);
        hint.setText("AutoSnap is a camera with a focus magnifier that is always on. Drag the magnifier (or tap the viewfinder) to put it on your subject. With Auto shoot on, pressing the shutter waits: the photo is taken by itself the moment the area in the magnifier is at its sharpest. Press the shutter again to stop waiting.\n\nWith manual focus, turn the focus slider until the subject is sharp and stop there; AutoSnap shoots once you stop at the sharpest point.\n\nTap a setting to change it.");
        hint.setTextSize(14);
        hint.setPadding(0, padding, 0, padding / 2);
        list.addView(hint);

        for (final AutoSnapSettings.Option option : AutoSnapSettings.ALL) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, padding / 2, 0, padding / 2);
            row.setClickable(true);

            TextView title = new TextView(this);
            title.setText(option.title);
            title.setTextSize(17);
            row.addView(title);

            final TextView value = new TextView(this);
            value.setText(AutoSnapSettings.label(this, option));
            value.setTextSize(14);
            value.setAlpha(0.7f);
            row.addView(value);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    value.setText(AutoSnapSettings.next(AutoSnapSettingsActivity.this, option));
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

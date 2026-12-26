package app.methos.pixelcamera.extension.stamp;

import app.methos.pixelcamera.extension.settings.ScreenText;
import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;

/** Photo stamp settings, opened from Settings > General > Photo stamp settings. */
public final class PhotoStampSettingsActivity extends Activity {
    private interface Choice {
        String next();
    }

    private Switch enabledSwitch;
    private EditText nameField;
    private TextView preview;
    private FrameLayout previewBox;
    private int padding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("Photo stamp");
        PhotoStampSettings.init(this);

        float density = getResources().getDisplayMetrics().density;
        padding = Math.round(20 * density);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(padding, padding, padding, padding);

        enabledSwitch = new Switch(this);
        enabledSwitch.setText("Stamp photos");
        enabledSwitch.setTextSize(17);
        enabledSwitch.setChecked(PhotoStampSettings.isEnabled());
        enabledSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                PhotoStampSettings.setEnabled(isChecked);
            }
        });
        list.addView(enabledSwitch);

        TextView hint = new TextView(this);
        hint.setText("Writes your name and the date onto each photo you take while this is on, in the corner " +
                "you choose. Photos taken before are not changed. The stamp is part of the photo; the original " +
                "without it is not kept.\n\nOnly JPEG photos are stamped (not RAW). It is added a few seconds " +
                "after the photo is saved, once the camera has finished processing it.");
        hint.setTextSize(14);
        hint.setPadding(0, padding / 2, 0, padding / 2);
        list.addView(hint);

        // Preview: the stamp on a dark frame, in the chosen corner.
        previewBox = new FrameLayout(this);
        previewBox.setBackgroundColor(0xFF3A4048);
        preview = new TextView(this);
        int inner = Math.round(12 * density);
        preview.setPadding(inner, inner, inner, inner);
        previewBox.addView(preview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        list.addView(previewBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.round(170 * density)));

        TextView nameTitle = new TextView(this);
        nameTitle.setText("Name");
        nameTitle.setTextSize(17);
        nameTitle.setPadding(0, padding, 0, 0);
        list.addView(nameTitle);

        LinearLayout nameRow = new LinearLayout(this);
        nameField = new EditText(this);
        nameField.setSingleLine(true);
        nameField.setHint("Your name (leave empty for the date only)");
        nameField.setText(PhotoStampSettings.name());
        nameRow.addView(nameField, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button save = new Button(this);
        save.setText("Save");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveName();
                Toast.makeText(PhotoStampSettingsActivity.this, "Saved", Toast.LENGTH_SHORT).show();
            }
        });
        nameRow.addView(save);
        list.addView(nameRow);

        list.addView(choiceRow("Date format", PhotoStampSettings.dateLabel(PhotoStampSettings.dateFormat()), new Choice() {
            @Override
            public String next() {
                return PhotoStampSettings.nextDateFormat();
            }
        }));
        list.addView(choiceRow("Time", PhotoStampSettings.TIME_LABELS[PhotoStampSettings.timeFormat()], new Choice() {
            @Override
            public String next() {
                return PhotoStampSettings.nextTimeFormat();
            }
        }));
        list.addView(choiceRow("Font", PhotoStampSettings.FONT_LABELS[PhotoStampSettings.font()], new Choice() {
            @Override
            public String next() {
                return PhotoStampSettings.nextFont();
            }
        }));

        Switch bold = new Switch(this);
        bold.setText("Bold");
        bold.setTextSize(17);
        bold.setPadding(0, padding / 2, 0, padding / 2);
        bold.setChecked(PhotoStampSettings.bold());
        bold.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                PhotoStampSettings.setBold(isChecked);
                updatePreview();
            }
        });
        list.addView(bold);

        list.addView(choiceRow("Size", PhotoStampSettings.SIZE_LABELS[PhotoStampSettings.size()], new Choice() {
            @Override
            public String next() {
                return PhotoStampSettings.nextSize();
            }
        }));
        list.addView(choiceRow("Colour", PhotoStampSettings.COLOR_LABELS[PhotoStampSettings.color()], new Choice() {
            @Override
            public String next() {
                return PhotoStampSettings.nextColor();
            }
        }));
        list.addView(choiceRow("Position", PhotoStampSettings.CORNER_LABELS[PhotoStampSettings.corner()], new Choice() {
            @Override
            public String next() {
                return PhotoStampSettings.nextCorner();
            }
        }));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
        ScreenText.brighten(scroll);
        updatePreview();
    }

    @Override
    protected void onResume() {
        super.onResume();
        enabledSwitch.setChecked(PhotoStampSettings.isEnabled());
    }

    @Override
    protected void onPause() {
        saveName();
        super.onPause();
    }

    private void saveName() {
        CharSequence text = nameField.getText();
        PhotoStampSettings.setName(text == null ? "" : text.toString());
        updatePreview();
    }

    private void updatePreview() {
        String[] lines = PhotoStampSettings.lines(new Date());
        StringBuilder text = new StringBuilder();
        for (String line : lines) {
            if (text.length() > 0) text.append('\n');
            text.append(line);
        }
        if (text.length() == 0) text.append("(nothing to stamp: add a name or pick a date format)");
        preview.setText(text.toString());
        preview.setTypeface(PhotoStampSettings.typeface());
        int color = PhotoStampSettings.textColor();
        preview.setTextColor(color);
        preview.setShadowLayer(4f, 1f, 1f, color == 0xFF000000 ? 0x99FFFFFF : 0xA0000000);
        float[] sizes = {13f, 16f, 20f, 25f};
        preview.setTextSize(sizes[PhotoStampSettings.size()]);

        int corner = PhotoStampSettings.corner();
        boolean right = corner == PhotoStampSettings.TOP_RIGHT || corner == PhotoStampSettings.BOTTOM_RIGHT;
        boolean top = corner == PhotoStampSettings.TOP_LEFT || corner == PhotoStampSettings.TOP_RIGHT;
        int gravity = (top ? Gravity.TOP : Gravity.BOTTOM) | (right ? Gravity.RIGHT : Gravity.LEFT);
        preview.setGravity(right ? Gravity.RIGHT : Gravity.LEFT);
        preview.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, gravity));
    }

    private View choiceRow(String title, String value, final Choice choice) {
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
                updatePreview();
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

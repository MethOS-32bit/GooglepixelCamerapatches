package app.methos.pixelcamera.extension.savetofolder;

import app.methos.pixelcamera.extension.settings.ScreenText;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The "Save photos to a folder" screen, opened from Pixel Camera's settings: a switch and a folder
 * picker. Built in code so it needs no resources.
 */
public final class SaveToFolderActivity extends Activity {
    private static final int PICK_FOLDER = 1;

    private Switch toggle;
    private TextView folderText;
    private boolean enableAfterPick;
    private boolean updating;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("Save photos to a folder");

        int pad = dp(24);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Save photos to a folder");
        title.setTextSize(22);
        column.addView(title);

        TextView about = new TextView(this);
        about.setText("When this is on, every new photo is moved to the folder you choose and removed "
                + "from the phone, to save space. Choose a folder on a USB drive, SD card or cloud "
                + "storage. A folder on this phone saves no space.\n\n"
                + "If the folder can't be reached, photos stay on the phone and are moved the next "
                + "time the camera is open and the folder is available. Videos are not moved.");
        about.setPadding(0, dp(12), 0, dp(20));
        column.addView(about);

        toggle = new Switch(this);
        toggle.setText("Move new photos to the folder");
        toggle.setTextSize(18);
        toggle.setPadding(0, dp(8), 0, dp(8));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                if (updating) return;
                if (checked && folder() == null) {
                    enableAfterPick = true;
                    setToggle(false);
                    pickFolder();
                    return;
                }
                setEnabled(checked);
            }
        });
        column.addView(toggle);

        folderText = new TextView(this);
        folderText.setPadding(0, dp(12), 0, dp(12));
        column.addView(folderText);

        Button choose = new Button(this);
        choose.setText("Choose folder");
        choose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                enableAfterPick = false;
                pickFolder();
            }
        });
        column.addView(choose);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        setContentView(scroll);
        ScreenText.brighten(scroll);
        refresh();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FOLDER) return;
        Uri tree = resultCode == RESULT_OK && data != null ? data.getData() : null;
        if (tree == null) {
            enableAfterPick = false;
            refresh();
            return;
        }
        try {
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Throwable t) {
            Toast.makeText(this, "That folder can't be used. Choose another one.", Toast.LENGTH_LONG).show();
            enableAfterPick = false;
            refresh();
            return;
        }
        prefs().edit().putString(SaveToFolder.KEY_TREE, tree.toString()).apply();
        if (enableAfterPick) setEnabled(true);
        enableAfterPick = false;
        SaveToFolder.settingsChanged(this);
        refresh();
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            startActivityForResult(intent, PICK_FOLDER);
        } catch (Throwable t) {
            Toast.makeText(this, "No folder picker is available.", Toast.LENGTH_LONG).show();
        }
    }

    private void setEnabled(boolean enabled) {
        SharedPreferences prefs = prefs();
        boolean wasEnabled = prefs.getBoolean(SaveToFolder.KEY_ENABLED, false);
        SharedPreferences.Editor editor = prefs.edit().putBoolean(SaveToFolder.KEY_ENABLED, enabled);
        // Only photos taken from now on are moved.
        if (enabled && !wasEnabled) editor.putLong(SaveToFolder.KEY_SINCE, System.currentTimeMillis() / 1000);
        editor.apply();
        SaveToFolder.settingsChanged(this);
        refresh();
    }

    private void refresh() {
        setToggle(prefs().getBoolean(SaveToFolder.KEY_ENABLED, false) && folder() != null);
        String tree = folder();
        folderText.setText(tree == null ? "No folder chosen" : "Folder: " + describe(Uri.parse(tree)));
    }

    private void setToggle(boolean checked) {
        updating = true;
        toggle.setChecked(checked);
        updating = false;
    }

    private String folder() {
        return prefs().getString(SaveToFolder.KEY_TREE, null);
    }

    private SharedPreferences prefs() {
        return SaveToFolder.prefs(this);
    }

    /** "primary:Pictures/Camera" → "Phone storage/Pictures/Camera", "1234-ABCD:Photos" → "1234-ABCD/Photos". */
    private static String describe(Uri tree) {
        String id;
        try {
            id = DocumentsContract.getTreeDocumentId(tree);
        } catch (Throwable t) {
            return tree.toString();
        }
        int colon = id.indexOf(':');
        if (colon < 0) return id;
        String volume = id.substring(0, colon);
        String path = id.substring(colon + 1);
        if (volume.equals("primary")) volume = "Phone storage";
        return path.isEmpty() ? volume : volume + "/" + path;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static int platformStyle(String name) {
        try {
            return Class.forName("android.R$style").getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}

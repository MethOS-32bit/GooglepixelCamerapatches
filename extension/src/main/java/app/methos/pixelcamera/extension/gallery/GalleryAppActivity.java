package app.methos.pixelcamera.extension.gallery;

import app.methos.pixelcamera.extension.settings.ScreenText;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The "Gallery app" screen, opened from Pixel Camera's settings: a list of the installed apps that
 * can open photos. Tap one to open the thumbnail's photos in it. Built in code so it needs no
 * resources.
 */
public final class GalleryAppActivity extends Activity {
    private static final String CHECK = "\u2713  ";
    private static final String NO_CHECK = "      ";

    private final List<String> packages = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private final List<TextView> rows = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("Gallery app");

        int pad = dp(24);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Gallery app");
        title.setTextSize(22);
        column.addView(title);

        TextView about = new TextView(this);
        about.setText("Choose the app that opens when you tap the photo thumbnail next to the shutter.\n\n"
                + "While the phone is locked, other gallery apps aren't used and Google Photos opens, because only it can limit what you "
                + "see to the photos you just took. If the chosen app can't open a file (for example a "
                + "video), Google Photos opens it instead.\n\n"
                + "A patched Google Photos installed under another package name (for example "
                + "app.morphe.android.apps.photos) opens exactly like Google Photos, also on the lock "
                + "screen.");
        about.setPadding(0, dp(12), 0, dp(16));
        column.addView(about);

        loadApps();
        for (int i = 0; i < packages.size(); i++) {
            final String packageName = packages.get(i);
            TextView row = new TextView(this);
            row.setTextSize(18);
            row.setPadding(0, dp(14), 0, dp(14));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GalleryApp.choose(GalleryAppActivity.this, packageName);
                    refresh();
                }
            });
            rows.add(row);
            column.addView(row);
        }
        if (packages.size() == 1) {
            TextView none = new TextView(this);
            none.setText("No other app that opens photos is installed.");
            none.setPadding(0, dp(12), 0, 0);
            column.addView(none);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        setContentView(scroll);
        ScreenText.brighten(scroll);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    /** Google Photos (the default) first, then every other app that opens photos, by name. */
    private void loadApps() {
        packages.add("");
        labels.add("Google Photos (default)");

        final List<String[]> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        seen.add(GalleryApp.GOOGLE_PHOTOS);
        seen.add(getPackageName());
        try {
            PackageManager pm = getPackageManager();
            Intent query = new Intent(Intent.ACTION_VIEW);
            query.setDataAndType(Uri.parse("content://media/external/images/media/1"), "image/jpeg");
            List<ResolveInfo> apps = pm.queryIntentActivities(query, PackageManager.MATCH_DEFAULT_ONLY);
            if (apps != null) {
                for (ResolveInfo info : apps) {
                    if (info == null || info.activityInfo == null) continue;
                    String packageName = info.activityInfo.packageName;
                    if (packageName == null || !seen.add(packageName)) continue;
                    CharSequence label = info.loadLabel(pm);
                    found.add(new String[]{packageName, label == null ? packageName : label.toString()});
                }
            }
        } catch (Throwable ignored) {
        }
        Collections.sort(found, new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return a[1].compareToIgnoreCase(b[1]);
            }
        });
        for (String[] app : found) {
            packages.add(app[0]);
            labels.add(app[1]);
        }

        // An app chosen earlier that is no longer installed: show it, so it can be changed.
        String chosen = GalleryApp.chosenPackage(this);
        if (!chosen.isEmpty() && !packages.contains(chosen) && !chosen.equals(GalleryApp.GOOGLE_PHOTOS)) {
            packages.add(chosen);
            labels.add(chosen + " (not installed; Google Photos opens)");
        }
    }

    private void refresh() {
        String chosen = GalleryApp.chosenPackage(this);
        if (chosen.equals(GalleryApp.GOOGLE_PHOTOS)) chosen = "";
        for (int i = 0; i < rows.size(); i++) {
            String packageName = packages.get(i);
            String text = (packageName.equals(chosen) ? CHECK : NO_CHECK) + labels.get(i);
            // Two apps can have the same name (a patched Google Photos is also "Photos").
            if (!packageName.isEmpty()) text += "\n" + NO_CHECK + packageName;
            rows.get(i).setText(text);
        }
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

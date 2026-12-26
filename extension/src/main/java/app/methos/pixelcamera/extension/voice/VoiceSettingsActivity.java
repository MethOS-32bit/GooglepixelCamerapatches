package app.methos.pixelcamera.extension.voice;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import app.methos.pixelcamera.extension.settings.ScreenText;

/**
 * Voice control settings and the list of commands, opened from Settings > General > Voice control,
 * by long pressing the mic button, or by saying "help".
 */
public final class VoiceSettingsActivity extends Activity {
    /** Section title, then (command, what it does) pairs. */
    private static final String[][] COMMANDS = {
            {"Photos and videos",
                    "“Take a photo”, “cheese”, “shoot”", "Presses the shutter",
                    "“Start recording”, “record”", "Starts a video (switches to Video first if needed)",
                    "“Stop”, “stop recording”, “cut”", "Stops the video"},
            {"Zoom",
                    "“Zoom 5”, “zoom two point five”, “10x”", "Zooms to that, within what the camera allows",
                    "“Zoom in”, “zoom out”", "Zooms 1.5× closer or wider",
                    "“Ultra wide”, “telephoto”, “zoom reset”", "0.5×, 5× or 1×"},
            {"Focus",
                    "“Focus”", "Focuses on the middle of the picture",
                    "“Focus 2 metres”, “focus 50 cm”, “focus 6 feet”", "Locks focus at that distance",
                    "“Focus infinity”, “focus close”", "Locks focus far away or as close as the lens goes",
                    "“Auto focus”", "Back to Pixel Camera's own focus"},
            {"Quick access sliders",
                    "“Brightness 60”, “set shadows to 30 percent”", "Moves a slider on the Quick access panel",
                    "“Brightness up”, “lower white balance”", "Moves it one step (see Step size)",
                    "“Shadows max”, “brightness reset”", "Maximum, minimum or middle",
                    "“Open controls”, “close controls”", "Opens or closes the panel"},
            {"Camera and modes",
                    "“Switch camera”, “selfie”, “back camera”", "Switches between the front and back cameras",
                    "“Night Sight”, “portrait mode”, “video”, “photo mode”, “slow motion”, “time lapse”, "
                            + "“panorama”, “cinematic”, “long exposure”", "Switches mode"},
            {"Every other button and setting",
                    "“Timer 3”, “timer off”, “flash off”, “flash auto”", "Picks that option on the screen or "
                    + "on Pixel Camera's settings panel",
                    "“Grid”, “top shot”, “ratio 16 by 9”, “turn on frame”", "Taps the button or option with that name",
                    "“Tap …”, “turn on …”, “turn off …”", "The same, for anything with a name on screen"},
            {"Help",
                    "“Help”, “what can I say”", "Opens this screen"},
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_DayNight");
        if (theme == 0) theme = platformStyle("Theme_DeviceDefault_Settings");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        setTitle("Voice control");

        float density = getResources().getDisplayMetrics().density;
        int padding = Math.round(20 * density);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(padding, padding, padding, padding);

        Switch show = new Switch(this);
        show.setText("Show the mic button");
        show.setTextSize(17);
        show.setChecked(VoiceSettings.showButton(this));
        show.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                VoiceSettings.setShowButton(VoiceSettingsActivity.this, isChecked);
            }
        });
        list.addView(show);

        list.addView(text("Tap the mic button at the top left of the viewfinder, then say one command. "
                + "It turns red while it listens. Speech is recognised on the phone, without the internet. "
                + "Long press the mic button to open this screen.", 14, padding));

        list.addView(text(offlineStatus(), 14, padding));
        if (Build.VERSION.SDK_INT >= 33) {
            Button download = new Button(this);
            download.setText("Download offline speech");
            download.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    downloadOfflineSpeech();
                }
            });
            list.addView(download);
        }

        final TextView mode = text(modeLabel(), 17, padding);
        mode.setClickable(true);
        mode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean screen = !VoiceSettings.useVoiceInputScreen(VoiceSettingsActivity.this);
                VoiceSettings.setUseVoiceInputScreen(VoiceSettingsActivity.this, screen);
                mode.setText(modeLabel());
            }
        });
        list.addView(mode);
        list.addView(text("In the viewfinder: listens without leaving the camera. Voice input screen: "
                + "opens Android's “Speak now” screen over the camera, which pauses for a moment; used "
                + "automatically when listening in the viewfinder fails (for example error 5). Tap to change.",
                14, 0));

        final TextView step = text("Step size: " + VoiceSettings.stepPercent(this) + "%", 17, padding);
        step.setClickable(true);
        step.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int current = VoiceSettings.stepPercent(VoiceSettingsActivity.this);
                int next = VoiceSettings.STEPS[0];
                for (int i = 0; i < VoiceSettings.STEPS.length; i++) {
                    if (VoiceSettings.STEPS[i] == current) {
                        next = VoiceSettings.STEPS[(i + 1) % VoiceSettings.STEPS.length];
                        break;
                    }
                }
                VoiceSettings.setStepPercent(VoiceSettingsActivity.this, next);
                step.setText("Step size: " + next + "%");
            }
        });
        list.addView(step);
        list.addView(text("How far “up” and “down” move a slider. Tap to change.", 14, 0));

        list.addView(text("What you can say", 20, padding));
        list.addView(text("Words like “please”, “camera” or “hey camera” at the start are fine. Numbers can be "
                + "said as words or digits.", 14, 0));
        for (String[] section : COMMANDS) {
            list.addView(text(section[0], 17, padding));
            for (int i = 1; i + 1 < section.length; i += 2) {
                TextView command = text(section[i], 15, padding / 3);
                list.addView(command);
                TextView meaning = text(section[i + 1], 14, 0);
                meaning.setAlpha(0.8f);
                list.addView(meaning);
            }
        }
        list.addView(text("Things to know", 17, padding));
        list.addView(text("• Buttons and options are found by the name Pixel Camera gives them on screen (the "
                + "names TalkBack reads out). If a command says “not found on screen”, try the name exactly as "
                + "TalkBack would say it.\n"
                + "• Sliders work for the controls on the Quick access panel; add controls to it in Settings > "
                + "Quick access controls.\n"
                + "• While a video records, the microphone may be busy, so voice may not work until it stops.\n"
                + "• A focus distance stays until you say “auto focus” or close the camera.", 14, 0));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
        ScreenText.brighten(scroll);
    }

    private String modeLabel() {
        return "Listen: " + (VoiceSettings.useVoiceInputScreen(this) ? "Voice input screen" : "In the viewfinder");
    }

    private String offlineStatus() {
        try {
            if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                return "Offline speech recognition: available. If commands say offline speech isn't downloaded, "
                        + "tap Download offline speech (or in Android Settings, search for "
                        + "“On-device recognition” and add your language).";
            }
            if (SpeechRecognizer.isRecognitionAvailable(this)) {
                return "This phone has no on-device speech recognition; the default speech service is used, "
                        + "offline where it can.";
            }
        } catch (Throwable ignored) {
        }
        return "Speech recognition isn't available on this phone.";
    }

    private void downloadOfflineSpeech() {
        try {
            if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                Toast.makeText(this, "On-device speech recognition isn't available", Toast.LENGTH_LONG).show();
                return;
            }
            SpeechRecognizer recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer.triggerModelDownload(VoiceControl.recognizerIntent(java.util.Locale.getDefault().toLanguageTag()));
            Toast.makeText(this, "Asked Android to download offline speech for your language",
                    Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Log.w("MorpheVoice", "Offline speech download", t);
            Toast.makeText(this, "Couldn't start the download: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private TextView text(String text, float size, int topPadding) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setPadding(0, topPadding, 0, 0);
        return view;
    }

    private static int platformStyle(String name) {
        try {
            return Class.forName("android.R$style").getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}

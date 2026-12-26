package app.methos.pixelcamera.extension.voice;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.util.Log;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

/**
 * A see-through screen that opens Android's own voice input ("Speak now", offline preferred) and
 * hands what was heard to {@link VoiceControl}, which carries it out when the camera is back.
 *
 * Used when no speech recogniser works in the viewfinder itself (for example error 5, "client",
 * while the camera holds the microphone): over this screen the camera is paused.
 */
public final class VoiceInputActivity extends Activity {
    private static final int REQUEST = 0x4D57;
    private boolean asked;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) asked = savedInstanceState.getBoolean("asked", false);
        if (asked) return;
        asked = true;
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a camera command");
        try {
            startActivityForResult(intent, REQUEST);
        } catch (Throwable t) {
            VoiceLog.add("No voice input screen", t);
            Toast.makeText(this, "This phone has no voice input. Install or turn on the Google app.",
                    Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("asked", asked);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST) return;
        ArrayList<String> results = resultCode == RESULT_OK && data != null
                ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
        String[] names = {"cancelled", "ok", "no match", "client error", "server error", "network error", "audio error"};
        int index = resultCode == RESULT_OK ? 1 : resultCode == 0 ? 0 : resultCode + 1;
        VoiceLog.add("Voice input screen: " + (index >= 0 && index < names.length ? names[index] : "result " + resultCode)
                + (results != null ? ", heard " + results : ""));
        VoiceControl.onVoiceInputResults(results);
        finish();
        overridePendingTransition(0, 0);
    }
}

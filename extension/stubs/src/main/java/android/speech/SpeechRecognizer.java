package android.speech;
import android.content.Context;
import android.content.Intent;
public class SpeechRecognizer {
    public static final String RESULTS_RECOGNITION = "results_recognition";
    public static final int ERROR_AUDIO = 3;
    public static final int ERROR_INSUFFICIENT_PERMISSIONS = 9;
    public static final int ERROR_NO_MATCH = 7;
    public static final int ERROR_RECOGNIZER_BUSY = 8;
    public static final int ERROR_SPEECH_TIMEOUT = 6;
    public static boolean isRecognitionAvailable(Context context) { throw new RuntimeException(); }
    public static boolean isOnDeviceRecognitionAvailable(Context context) { throw new RuntimeException(); }
    public static SpeechRecognizer createSpeechRecognizer(Context context) { throw new RuntimeException(); }
    public static SpeechRecognizer createOnDeviceSpeechRecognizer(Context context) { throw new RuntimeException(); }
    public void setRecognitionListener(RecognitionListener listener) { throw new RuntimeException(); }
    public void startListening(Intent recognizerIntent) { throw new RuntimeException(); }
    public void cancel() { throw new RuntimeException(); }
    public void destroy() { throw new RuntimeException(); }
    public void triggerModelDownload(Intent recognizerIntent) { throw new RuntimeException(); }
}

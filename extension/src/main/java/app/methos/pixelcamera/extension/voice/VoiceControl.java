package app.methos.pixelcamera.extension.voice;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.methos.pixelcamera.extension.camera.Activities;
import app.methos.pixelcamera.extension.camera.CameraRequests;
import app.methos.pixelcamera.extension.camera.Lenses;
import app.methos.pixelcamera.extension.camera.ManualFocus;
import app.methos.pixelcamera.extension.quickaccess.IconDrawable;
import app.methos.pixelcamera.extension.quickaccess.QuickAccessHost;
import app.methos.pixelcamera.extension.quickaccess.QuickAccessPanel;
import app.methos.pixelcamera.extension.quickaccess.QuickAccessPresets;

/**
 * Voice control: a mic button on the viewfinder. Tap it and say one command; it is recognised on
 * the phone (Android's on-device speech recognition, no internet) and carried out:
 *
 * <ul>
 *   <li>Shutter and recording go through Pixel Camera's own remote control keys (what a Pixel
 *       Watch sends), so they behave like the shutter button.</li>
 *   <li>Zoom goes through Pixel Camera's zoom controller, within the camera's zoom limits.</li>
 *   <li>Focus distances go through the shared manual focus code; "focus" taps to focus in the
 *       middle through the remote control keys.</li>
 *   <li>Quick access sliders are set through the Quick access panel.</li>
 *   <li>Modes, switching cameras and anything else are tapped on screen by name ("night sight",
 *       "timer 3", "flash off", "grid"), see {@link ScreenControls}.</li>
 * </ul>
 *
 * Long press the mic button for the settings and the list of commands.
 */
public final class VoiceControl {
    private static final String TAG = "MorpheVoice";
    private static final int CONTENT_ID = Activities.CONTENT_ID;
    private static final int BUTTON_SIZE_DP = 40;
    private static final int BUTTON_MARGIN_DP = 14;
    private static final int IDLE_COLOR = 0x80000000;
    private static final int LISTENING_COLOR = 0xE6D93025;
    private static final int CONTINUOUS_COLOR = 0xE61E8E3E;
    private static final long LABEL_MS = 2500;
    private static final int PERMISSION_REQUEST = 0x4D56;

    /** Pixel Camera's remote control keys (the broadcast a Pixel Watch sends). */
    private static final String REMOTE_KEY_ACTION = "com.google.android.apps.camera.remotecontrol.remotekey";
    private static final int KEY_SHUTTER = 1;
    private static final int KEY_FOCUS_CENTER = 2;
    private static final int KEY_ZOOM_IN = 5;
    private static final int KEY_ZOOM_OUT = 6;

    static final String ICON_MIC =
            "M12 14c1.66 0 2.99-1.34 2.99-3L15 5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3z" +
                    "m5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28" +
                    "c3.28-.48 6-3.3 6-6.72h-1.7z";

    private static Handler main;
    private static WeakReference<BroadcastReceiver> remoteKeys = new WeakReference<BroadcastReceiver>(null);
    private static WeakReference<Object> zoom = new WeakReference<Object>(null);
    private static Session session;
    /** What the voice input screen heard, for the camera when it is back. */
    private static ArrayList<String> pendingGuesses;
    /** Keep listening with the voice input screen (survives the camera pausing for it). */
    private static boolean continuousScreen;
    /** Recognition has given a result at least once in this process. */
    private static boolean recognitionWorked;

    private VoiceControl() {
    }

    /** Switched on by the voice control patch. */
    public static boolean enabled() {
        return false;
    }

    // region Hooks

    public static void start(Context context) {
        main = new Handler(Looper.getMainLooper());
        Activities.addResumeListener(new Runnable() {
            @Override
            public void run() {
                onResume();
            }
        });
    }

    /** Pixel Camera's remote control key receiver was created. */
    public static void onRemoteKeyReceiver(BroadcastReceiver receiver) {
        remoteKeys = new WeakReference<BroadcastReceiver>(receiver);
    }

    /** Results from {@link VoiceInputActivity}; carried out once the camera is back on screen. */
    static void onVoiceInputResults(ArrayList<String> guesses) {
        pendingGuesses = guesses == null || guesses.isEmpty() ? null : guesses;
        // Cancelling the voice input screen ends keep listening.
        if (pendingGuesses == null) continuousScreen = false;
    }

    /** Pixel Camera's zoom controller was created. */
    public static void onZoomController(Object controller) {
        zoom = new WeakReference<Object>(controller);
    }

    // endregion

    private static void onResume() {
        Activity activity = Activities.resumed();
        if (session != null && session.activity != activity) {
            session.remove();
            session = null;
        }
        if (activity == null || !isCameraActivity(activity)) return;
        if (session == null) session = new Session(activity);
        session.resume();
    }

    private static boolean isCameraActivity(Activity activity) {
        String name = activity.getClass().getName();
        return name.startsWith("com.google.android.apps.camera.") && name.endsWith("CameraActivity");
    }

    /** The mic button, recogniser and label on one camera activity. */
    private static final class Session implements RecognitionListener {
        final Activity activity;
        private View button;
        private IconDrawable icon;
        private TextView label;
        private SpeechRecognizer recognizer;
        private int recognizerSetup = -1;
        private List<Setup> setups;
        private int attempt;
        private boolean heardSpeech;
        /** Keep listening: listen again after each command until the mic is tapped. */
        private boolean continuous;
        /** Errors in a row while keeping listening. */
        private int continuousErrors;
        /** Timers, photo series and intervals, so "cancel" can stop them. */
        private final List<Runnable> jobs = new ArrayList<Runnable>();
        /** A "record for" recording is running. */
        private boolean timedRecording;
        private boolean listening;
        private boolean resumed;
        private int buttonX = Integer.MIN_VALUE;
        private int buttonY = Integer.MIN_VALUE;

        private final Runnable place = new Runnable() {
            @Override
            public void run() {
                if (!resumed) return;
                if (Activities.resumed() != activity) {
                    pause();
                    return;
                }
                placeButton();
                main.postDelayed(this, 500);
            }
        };

        private final Runnable hideLabel = new Runnable() {
            @Override
            public void run() {
                if (label != null) label.setVisibility(View.GONE);
            }
        };

        Session(Activity activity) {
            this.activity = activity;
        }

        void resume() {
            resumed = true;
            final ArrayList<String> guesses = pendingGuesses;
            pendingGuesses = null;
            if (guesses != null) {
                // Back from the voice input screen: let the camera start again first.
                show("“" + guesses.get(0) + "”", 3000);
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (resumed) handleGuesses(guesses);
                    }
                }, 1200);
                if (continuousScreen) {
                    // Keep listening with the voice input screen: open it again after the command.
                    main.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (resumed && continuousScreen && jobs.isEmpty()) openVoiceInputScreen();
                        }
                    }, 3500);
                }
            }
            if (VoiceSettings.showButton(activity)) {
                attachButton();
            } else {
                removeButton();
            }
            main.removeCallbacks(place);
            main.post(place);
        }

        void pause() {
            resumed = false;
            main.removeCallbacks(place);
            continuous = false;
            timedRecording = false;
            cancelJobs();
            stopListening();
        }

        void remove() {
            pause();
            removeButton();
            if (label != null && label.getParent() instanceof ViewGroup) ((ViewGroup) label.getParent()).removeView(label);
            label = null;
            destroyRecognizer();
        }

        // region Button

        private void attachButton() {
            View content = activity.findViewById(CONTENT_ID);
            if (!(content instanceof FrameLayout)) return;
            if (button != null && button.getParent() == content) return;
            int size = dp(BUTTON_SIZE_DP);
            icon = new IconDrawable(ICON_MIC);
            icon.setBackgroundColor(IDLE_COLOR);
            button = new View(activity);
            button.setTag(ScreenControls.OWN_VIEW);
            button.setBackground(icon);
            button.setElevation(10f);
            button.setContentDescription("Voice command");
            button.setVisibility(View.INVISIBLE);
            button.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                    if (continuous || continuousScreen) stopContinuous();
                    else if (listening) stopListening();
                    else if (VoiceSettings.keepListening(activity)) startContinuous();
                    else listen();
                }
            });
            button.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    openSettings();
                    return true;
                }
            });
            buttonX = Integer.MIN_VALUE;
            buttonY = Integer.MIN_VALUE;
            ((FrameLayout) content).addView(button, new FrameLayout.LayoutParams(size, size));
        }

        private void removeButton() {
            if (button != null && button.getParent() instanceof ViewGroup) ((ViewGroup) button.getParent()).removeView(button);
            button = null;
        }

        /** Top left corner of the viewfinder, shown only with the viewfinder. */
        private void placeButton() {
            if (button == null) return;
            View content = activity.findViewById(CONTENT_ID);
            View finder = viewfinder(content);
            if (content == null || finder == null) {
                button.setVisibility(View.INVISIBLE);
                return;
            }
            int[] finderLocation = new int[2];
            int[] contentLocation = new int[2];
            finder.getLocationInWindow(finderLocation);
            content.getLocationInWindow(contentLocation);
            int margin = dp(BUTTON_MARGIN_DP);
            int x = finderLocation[0] - contentLocation[0] + margin;
            int y = finderLocation[1] - contentLocation[1] + margin;
            if (x != buttonX || y != buttonY) {
                buttonX = x;
                buttonY = y;
                button.setX(x);
                button.setY(y);
            }
            if (button.getVisibility() != View.VISIBLE) {
                button.setVisibility(View.VISIBLE);
                button.bringToFront();
            }
        }

        /** The largest visible camera surface. */
        private View viewfinder(View view) {
            if (view == null || view.getVisibility() != View.VISIBLE) return null;
            View best = null;
            if ((view instanceof SurfaceView || view instanceof TextureView) && view.isShown()
                    && view.getWidth() > dp(100) && view.getHeight() > dp(100)) {
                best = view;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View found = viewfinder(group.getChildAt(i));
                    if (found != null && (best == null
                            || (long) found.getWidth() * found.getHeight() > (long) best.getWidth() * best.getHeight())) {
                        best = found;
                    }
                }
            }
            return best;
        }

        private void setListening(boolean on) {
            listening = on;
            boolean keep = continuous || continuousScreen;
            if (icon != null) icon.setBackgroundColor(keep ? CONTINUOUS_COLOR : on ? LISTENING_COLOR : IDLE_COLOR);
            if (button != null) button.setContentDescription(keep || on ? "Stop listening" : "Voice command");
        }

        // endregion

        // region Recognition

        private void listen() {
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                show("Allow the microphone, then tap the mic again");
                activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST);
                return;
            }
            if (VoiceSettings.useVoiceInputScreen(activity)) {
                openVoiceInputScreen();
                return;
            }
            if (setups == null) {
                setups = setups(activity);
                VoiceLog.add("Mic: " + environment(activity));
            }
            if (setups.isEmpty()) {
                show("Speech recognition isn't available on this phone");
                return;
            }
            attempt = Math.min(workingSetup, setups.size() - 1);
            heardSpeech = false;
            start();
        }

        /** Starts listening with the current setup. */
        private void start() {
            Setup setup = setups.get(attempt);
            try {
                if (recognizer == null || recognizerSetup != attempt) {
                    destroyRecognizer();
                    recognizer = setup.onDevice
                            ? SpeechRecognizer.createOnDeviceSpeechRecognizer(activity)
                            : SpeechRecognizer.createSpeechRecognizer(activity);
                    recognizerSetup = attempt;
                }
                recognizer.setRecognitionListener(this);
                recognizer.startListening(recognizerIntent(setup.language));
                VoiceLog.add("Listening with " + setup);
                setListening(true);
                if (!continuous) show("Listening…", 8000);
            } catch (Throwable t) {
                VoiceLog.add("Could not start listening with " + setup, t);
                destroyRecognizer();
                if (!tryNextSetup()) {
                    setListening(false);
                    VoiceSettings.setUseVoiceInputScreen(activity, true);
                    openVoiceInputScreen();
                }
            }
        }

        /** Moves on to the next setup after one failed. Returns false when there is none. */
        private boolean tryNextSetup() {
            if (attempt + 1 >= setups.size()) return false;
            attempt++;
            setListening(true);
            show(heardSpeech ? "Say it again…" : "Listening…", 8000);
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (resumed && listening) start();
                }
            }, 250);
            return true;
        }

        private void destroyRecognizer() {
            if (recognizer != null) {
                try {
                    recognizer.destroy();
                } catch (Throwable ignored) {
                }
                recognizer = null;
            }
            recognizerSetup = -1;
        }

        private void stopListening() {
            if (recognizer != null && listening) {
                try {
                    recognizer.cancel();
                } catch (Throwable ignored) {
                }
            }
            setListening(false);
        }

        @Override
        public void onResults(Bundle results) {
            setListening(false);
            if (workingSetup != attempt) {
                workingSetup = attempt;
                VoiceLog.add("Speech recognition works with " + setups.get(attempt));
            }
            ArrayList<String> guesses = results == null ? null
                    : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            recognitionWorked = true;
            continuousErrors = 0;
            handleGuesses(guesses);
            if (continuous) listenAgain(700);
        }

        void handleGuesses(List<String> guesses) {
            if (guesses == null || guesses.isEmpty()) {
                if (!continuous) show("Didn't catch that");
                return;
            }
            VoiceLog.add("Heard " + guesses);
            if (continuous && VoiceSettings.wakeWord(activity)) {
                // Only what starts with the wake word: "camera, take a photo".
                List<String> addressed = new ArrayList<String>();
                for (String guess : guesses) {
                    String lower = guess.toLowerCase(Locale.ROOT).trim();
                    if (lower.matches("^(hey |ok |okay )?(camera|pixel)\\b.*")) addressed.add(guess);
                }
                if (addressed.isEmpty()) return;
                guesses = addressed;
            }
            final List<VoiceCommands.Command> commands = VoiceCommands.parseAll(guesses);
            final String heard = guesses.get(0);
            if (commands == null) {
                show("“" + heard + "”: not a command");
                return;
            }
            // One after another; a mode change needs the camera to settle before the next.
            long delay = 0;
            for (final VoiceCommands.Command command : commands) {
                Runnable run = new Runnable() {
                    @Override
                    public void run() {
                        if (!resumed) return;
                        try {
                            perform(command, heard);
                        } catch (Throwable t) {
                            VoiceLog.add("Command failed: " + command, t);
                            show("“" + heard + "” didn't work");
                        }
                    }
                };
                if (delay == 0) run.run();
                else main.postDelayed(run, delay);
                boolean slow = command.type == VoiceCommands.MODE || command.type == VoiceCommands.SWITCH_CAMERA
                        || command.type == VoiceCommands.RECORD_START;
                delay += slow ? 1600 : 800;
            }
        }

        // Keep listening

        private void startContinuous() {
            if (VoiceSettings.useVoiceInputScreen(activity)) {
                continuousScreen = true;
                setListening(listening);
                show("Listening for commands · tap the mic to stop", 3000);
                openVoiceInputScreen();
                return;
            }
            continuous = true;
            continuousErrors = 0;
            setListening(listening);
            show("Listening for commands · tap the mic or say “stop listening” to stop", 3500);
            if (!listening) listen();
        }

        private void stopContinuous() {
            boolean was = continuous || continuousScreen;
            continuous = false;
            continuousScreen = false;
            stopListening();
            if (was) show("Stopped listening");
        }

        private void listenAgain(long delay) {
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (resumed && continuous && !listening) listen();
                }
            }, delay);
        }

        // Timers, series and intervals

        private void schedule(final Runnable action, long delay) {
            Runnable job = new Runnable() {
                @Override
                public void run() {
                    jobs.remove(this);
                    if (resumed) action.run();
                }
            };
            jobs.add(job);
            main.postDelayed(job, delay);
        }

        private boolean cancelJobs() {
            boolean any = !jobs.isEmpty();
            for (Runnable job : jobs) main.removeCallbacks(job);
            jobs.clear();
            return any;
        }

        private void stopJobs(String done, String nothing) {
            boolean recording = timedRecording;
            timedRecording = false;
            if (cancelJobs()) {
                if (recording) shutter();
                show(done);
            } else if (nothing != null) {
                show(nothing);
            }
        }

        private void countdown(final int seconds) {
            for (int left = seconds; left >= 1; left--) {
                final int shown = left;
                schedule(new Runnable() {
                    @Override
                    public void run() {
                        show("Photo in " + shown + "…", 1100);
                    }
                }, (seconds - left) * 1000L);
            }
            schedule(new Runnable() {
                @Override
                public void run() {
                    show("Shutter");
                    shutter();
                }
            }, seconds * 1000L);
        }

        private void series(final int count, final float every) {
            for (int i = 0; i < count; i++) {
                final int number = i + 1;
                schedule(new Runnable() {
                    @Override
                    public void run() {
                        show("Photo " + number + " of " + count + (number < count ? " · say “cancel” to stop" : ""), 1500);
                        shutter();
                    }
                }, Math.round(i * every * 1000));
            }
        }

        private void interval(final float every, final int number) {
            schedule(new Runnable() {
                @Override
                public void run() {
                    show("Interval photo " + number + " · every " + formatSeconds(every) + " · say “stop” to end", 2000);
                    shutter();
                    interval(every, number + 1);
                }
            }, number == 1 ? 0 : Math.round(every * 1000));
        }

        /** Android's own "Speak now" screen, over the camera; the command runs when the camera is back. */
        private void openVoiceInputScreen() {
            try {
                activity.startActivity(new Intent(activity, VoiceInputActivity.class));
            } catch (Throwable t) {
                VoiceLog.add("Could not open the voice input screen", t);
                show("Speech recognition isn't available on this phone");
            }
        }

        @Override
        public void onError(int error) {
            if (!listening) {
                // Cancelled with the mic button: no message.
                destroyRecognizer();
                return;
            }
            VoiceLog.add("Recognition error " + error + " (" + errorName(error) + ") with "
                    + (setups == null ? "?" : setups.get(attempt)));
            if (continuous) {
                setListening(false);
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    // Silence or other talk: just listen again.
                    listenAgain(300);
                    return;
                }
                if (recognitionWorked && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    // It worked before: a passing problem (busy, restarted too soon, mic used by a video).
                    destroyRecognizer();
                    if (++continuousErrors <= 6) {
                        listenAgain(1000L * continuousErrors);
                        return;
                    }
                    continuous = false;
                    setListening(false);
                    show("Stopped listening: " + errorName(error) + " (" + error + ")", 4000);
                    return;
                }
            }
            boolean setupProblem = error == 1 || error == 2 || error == 4 || error == 5
                    || error == 10 || error == 11 || error == 12 || error == 13;
            if (setupProblem && listening) {
                // This recogniser setup doesn't work here (offline language missing, network
                // needed, refused the request): the next one may.
                destroyRecognizer();
                if (tryNextSetup()) return;
                // No recogniser works in the viewfinder: use Android's voice input screen.
                setListening(false);
                workingSetup = 0;
                VoiceSettings.setUseVoiceInputScreen(activity, true);
                VoiceLog.add("Switching to the voice input screen after error " + error);
                openVoiceInputScreen();
                return;
            }
            setListening(false);
            switch (error) {
                case SpeechRecognizer.ERROR_NO_MATCH:
                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                    show("Didn't catch that");
                    break;
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                    show("Allow the microphone for the camera");
                    break;
                case 12: // ERROR_LANGUAGE_NOT_SUPPORTED
                case 13: // ERROR_LANGUAGE_UNAVAILABLE
                    show("Offline speech isn't downloaded for your language: see Voice control settings", 5000);
                    downloadModel();
                    break;
                case SpeechRecognizer.ERROR_AUDIO:
                    show("The microphone is busy" + (CameraRequests.isVideoMode() ? " (recording?)" : ""));
                    break;
                case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                    show("Speech recognition is busy, try again");
                    break;
                case 1: // ERROR_NETWORK_TIMEOUT
                case 2: // ERROR_NETWORK
                case 4: // ERROR_SERVER
                case 11: // ERROR_SERVER_DISCONNECTED
                    show("Speech recognition needs offline speech for your language: see Voice control settings", 5000);
                    break;
                default:
                    show("Speech recognition error " + error + " (" + errorName(error) + ")", 4000);
            }
            workingSetup = 0;
            // A recogniser in an error state may not start again.
            destroyRecognizer();
        }

        private void downloadModel() {
            if (Build.VERSION.SDK_INT < 33 || recognizer == null) return;
            try {
                recognizer.triggerModelDownload(recognizerIntent(Locale.getDefault().toLanguageTag()));
            } catch (Throwable t) {
                VoiceLog.add("Could not ask for the offline speech download", t);
            }
        }

        @Override
        public void onReadyForSpeech(Bundle params) {
        }

        @Override
        public void onBeginningOfSpeech() {
            heardSpeech = true;
        }

        @Override
        public void onRmsChanged(float rmsdB) {
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
        }

        @Override
        public void onEndOfSpeech() {
            show("…", 4000);
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
        }

        // endregion

        // region Commands

        private void perform(final VoiceCommands.Command command, final String heard) {
            switch (command.type) {
                case VoiceCommands.SHUTTER:
                    show("Shutter");
                    shutter();
                    break;
                case VoiceCommands.RECORD_START:
                    if (CameraRequests.isVideoMode()) {
                        show("Recording");
                        shutter();
                    } else {
                        show("Video, recording");
                        if (tapByName("Video", false)) {
                            main.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (CameraRequests.isVideoMode()) shutter();
                                    else show("Couldn't switch to Video");
                                }
                            }, 1500);
                        } else {
                            show("Couldn't find Video");
                        }
                    }
                    break;
                case VoiceCommands.RECORD_STOP:
                    if (!jobs.isEmpty()) {
                        // "Stop" ends a timer, series, interval or timed recording first.
                        stopJobs("Stopped", null);
                    } else if (CameraRequests.isVideoMode()) {
                        show("Stop");
                        shutter();
                    } else {
                        show("Not recording");
                    }
                    break;
                case VoiceCommands.ZOOM_TO:
                    zoomTo(command.value);
                    break;
                case VoiceCommands.ZOOM_IN:
                    zoomBy(1.5f);
                    break;
                case VoiceCommands.ZOOM_OUT:
                    zoomBy(1f / 1.5f);
                    break;
                case VoiceCommands.FOCUS_DISTANCE:
                    VoiceFocus.setDistance(command.value);
                    focusChanged("Focus " + distanceText(command.value));
                    break;
                case VoiceCommands.FOCUS_INFINITY:
                    VoiceFocus.setInfinity();
                    focusChanged("Focus infinity");
                    break;
                case VoiceCommands.FOCUS_NEAREST:
                    VoiceFocus.setNearest();
                    focusChanged("Focus closest");
                    break;
                case VoiceCommands.FOCUS_AUTO:
                    VoiceFocus.clear();
                    ManualFocus.changed();
                    show("Auto focus");
                    break;
                case VoiceCommands.FOCUS_CENTER:
                    if (VoiceFocus.wanted()) {
                        VoiceFocus.clear();
                        ManualFocus.changed();
                    }
                    show(remoteKey(KEY_FOCUS_CENTER) ? "Focus" : "Couldn't focus");
                    break;
                case VoiceCommands.CONTROL_SET:
                case VoiceCommands.CONTROL_UP:
                case VoiceCommands.CONTROL_DOWN:
                    control(command, heard, true);
                    break;
                case VoiceCommands.PANEL_OPEN:
                    panel(true);
                    break;
                case VoiceCommands.PANEL_CLOSE:
                    panel(false);
                    break;
                case VoiceCommands.SWITCH_CAMERA:
                    switchCamera((int) command.value);
                    break;
                case VoiceCommands.MODE:
                    mode(command.subject, true);
                    break;
                case VoiceCommands.SHUTTER_DELAY:
                    cancelJobs();
                    countdown(Math.max(1, Math.round(command.value)));
                    break;
                case VoiceCommands.SHUTTER_SERIES:
                    cancelJobs();
                    series(Math.round(command.value), command.interval);
                    break;
                case VoiceCommands.INTERVAL:
                    cancelJobs();
                    interval(command.interval, 1);
                    break;
                case VoiceCommands.RECORD_FOR: {
                    cancelJobs();
                    boolean switching = !CameraRequests.isVideoMode();
                    perform(new VoiceCommands.Command(VoiceCommands.RECORD_START, null, 0), heard);
                    timedRecording = true;
                    final long ms = Math.round(command.value * 1000) + (switching ? 1500 : 0);
                    schedule(new Runnable() {
                        @Override
                        public void run() {
                            timedRecording = false;
                            show("Stop");
                            shutter();
                        }
                    }, ms);
                    show("Recording for " + formatSeconds(command.value), 2500);
                    break;
                }
                case VoiceCommands.CANCEL:
                    stopJobs("Cancelled", "Nothing to cancel");
                    break;
                case VoiceCommands.LISTEN_STOP:
                    if (continuous || continuousScreen) stopContinuous();
                    else show("Not listening");
                    break;
                case VoiceCommands.LISTEN_START:
                    if (!continuous && !continuousScreen) startContinuous();
                    break;
                case VoiceCommands.LOCK_PANEL:
                case VoiceCommands.UNLOCK_PANEL: {
                    boolean lock = command.type == VoiceCommands.LOCK_PANEL;
                    if (!app.methos.pixelcamera.extension.quickaccess.QuickAccessLock.enabled()) {
                        show("Add the “Lock quick access controls open” patch for this");
                    } else {
                        app.methos.pixelcamera.extension.quickaccess.QuickAccessLock.setLocked(lock);
                        if (!lock) panel(false);
                        show(lock ? "Quick access controls locked open" : "Quick access controls unlocked");
                    }
                    break;
                }
                case VoiceCommands.HELP:
                    openSettings();
                    break;
                case VoiceCommands.TAP:
                default:
                    tap(command, heard, true);
                    break;
            }
        }

        // Shutter

        private void shutter() {
            if (remoteKey(KEY_SHUTTER)) return;
            View root = activity.getWindow().getDecorView();
            View shutter = ScreenControls.findViewOfClass(root, "ShutterButton");
            if (shutter != null && shutter.performClick()) return;
            if (!tapByName("Shutter", false) && !tapByName("Take photo", false)) show("Couldn't press the shutter");
        }

        /** Presses and releases one of Pixel Camera's remote control keys. */
        private boolean remoteKey(final int key) {
            final BroadcastReceiver receiver = remoteKeys.get();
            if (receiver == null) return false;
            try {
                receiver.onReceive(activity, new Intent(REMOTE_KEY_ACTION).putExtra("key_value", key).putExtra("key_down", true));
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            receiver.onReceive(activity, new Intent(REMOTE_KEY_ACTION)
                                    .putExtra("key_value", key).putExtra("key_down", false));
                        } catch (Throwable t) {
                            VoiceLog.add("Remote key " + key + " up failed", t);
                        }
                    }
                }, 80);
                return true;
            } catch (Throwable t) {
                VoiceLog.add("Remote key " + key + " failed", t);
                return false;
            }
        }

        // Zoom

        private void zoomTo(float shown) {
            Object controller = zoom.get();
            if (!(controller instanceof ZoomController)) {
                // Without the controller, a zoom button with that number.
                if (!tapByName(formatZoom(shown), false) && !tapByName(formatZoom(shown) + "x", false)) {
                    show("Couldn't zoom");
                }
                return;
            }
            ZoomController zoomController = (ZoomController) controller;
            Float current = zoomController.morpheCurrentZoom();
            float[] range = zoomController.morpheZoomRange();
            if (current == null || range == null) {
                show("The camera isn't ready");
                return;
            }
            float factor = range[0] > 0f ? range[0] : 1f;
            float target = Math.max(range[1], Math.min(range[2], shown * factor));
            zoomController.morpheZoomTo(current, target);
            String text = "Zoom " + formatZoom(target / factor) + "×";
            if (Math.abs(target - shown * factor) > 0.01f) {
                text += target > shown * factor ? " (the least here)" : " (the most here)";
            }
            show(text);
        }

        private void zoomBy(float ratio) {
            Object controller = zoom.get();
            if (controller instanceof ZoomController) {
                ZoomController zoomController = (ZoomController) controller;
                Float current = zoomController.morpheCurrentZoom();
                float[] range = zoomController.morpheZoomRange();
                if (current != null && range != null) {
                    float factor = range[0] > 0f ? range[0] : 1f;
                    zoomTo(current / factor * ratio);
                    return;
                }
            }
            show(remoteKey(ratio > 1f ? KEY_ZOOM_IN : KEY_ZOOM_OUT) ? (ratio > 1f ? "Zoom in" : "Zoom out") : "Couldn't zoom");
        }

        // Focus

        private void focusChanged(String text) {
            ManualFocus.changed();
            String camera = ManualFocus.currentCamera();
            if (camera != null && Lenses.minimumFocus(camera) <= 0f) {
                show("This camera has fixed focus");
                return;
            }
            show(text + " · say “auto focus” to go back", 3500);
        }

        // Quick access controls

        private void panel(boolean open) {
            Object host = QuickAccessPresets.controller();
            if (!(host instanceof QuickAccessPanel)) {
                show("Quick access controls aren't ready");
                return;
            }
            if (open) {
                ((QuickAccessPanel) host).morpheShowPanel(8000);
                show(QuickAccessPresets.isPanelShown(host) ? "Quick access controls" : "Quick access controls aren't available here");
            } else {
                ((QuickAccessPanel) host).morpheHidePanel();
                show("Closed");
            }
        }

        private void control(final VoiceCommands.Command command, final String heard, boolean firstTry) {
            Object host = QuickAccessPresets.controller();
            if (!(host instanceof QuickAccessHost) || !(host instanceof QuickAccessPanel)) {
                tapControlByName(command, heard);
                return;
            }
            String key = controlKey(host, command.subject);
            if (key == null && firstTry && !QuickAccessPresets.isPanelShown(host)) {
                // The panel binds its controls when it opens.
                ((QuickAccessPanel) host).morpheShowPanel(8000);
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        control(command, heard, false);
                    }
                }, 600);
                return;
            }
            if (key == null) {
                tapControlByName(command, heard);
                return;
            }
            Object control = QuickAccessPresets.panelControl(host, key);
            QuickAccessHost quickAccess = (QuickAccessHost) host;
            float value = quickAccess.morpheGetControlValue(control);
            float step = VoiceSettings.stepPercent(activity) / 100f;
            float target;
            if (command.type == VoiceCommands.CONTROL_UP) target = value + step;
            else if (command.type == VoiceCommands.CONTROL_DOWN) target = value - step;
            else target = command.value / 100f;
            target = Math.max(0f, Math.min(1f, target));
            quickAccess.morpheSetControlValue(control, target);
            ((QuickAccessPanel) host).morpheShowPanel(5000);
            show(controlName(key) + " " + Math.round(quickAccess.morpheGetControlValue(control) * 100) + "%");
        }

        /** Not a Quick access slider: maybe a button ("timer max"?), else say so. */
        private void tapControlByName(VoiceCommands.Command command, String heard) {
            if (tapByName(command.subject, false)) {
                show(command.subject);
                return;
            }
            show("No “" + command.subject + "” on the Quick access panel");
        }

        /** The panel control whose name matches what was said ("exposure" for BRIGHTNESS too). */
        private String controlKey(Object host, String subject) {
            List<String> keys = QuickAccessPresets.panelControlKeys(host);
            if (subject == null || keys.isEmpty()) return null;
            String said = subject.toLowerCase(Locale.ROOT).trim()
                    .replaceAll("^(the )", "")
                    .replace("exposure compensation", "brightness")
                    .replace("exposure", "brightness")
                    .replace("colour temperature", "white balance")
                    .replace("color temperature", "white balance")
                    .replace("temperature", "white balance")
                    .replace("wb", "white balance")
                    .replace("shutter speed", "shutter")
                    .replace("shutter", "shutter speed");
            String[] saidWords = ScreenControls.words(said);
            String best = null;
            int bestScore = 0;
            for (String key : keys) {
                ScreenControls.Item item = new ScreenControls.Item(controlName(key), null, null, -1,
                        new ArrayList<Object>(), null);
                int score = ScreenControls.score(saidWords, item);
                if (score > bestScore) {
                    best = key;
                    bestScore = score;
                }
            }
            return bestScore >= 80 ? best : null;
        }

        // Camera and modes

        private void switchCamera(int facing) {
            String camera = ManualFocus.currentCamera();
            if (facing != 0 && camera != null) {
                int current = Lenses.facing(camera);
                boolean front = current == Lenses.FACING_FRONT;
                if ((facing == 1 && front) || (facing == 2 && !front && current == Lenses.FACING_BACK)) {
                    show(front ? "Already the front camera" : "Already the back camera");
                    return;
                }
            }
            View root = activity.getWindow().getDecorView();
            View button = ScreenControls.findViewOfClass(root, "CameraSwitchButton");
            if (button != null && button.isShown() && button.performClick()) {
                show("Switch camera");
                return;
            }
            if (!tapByName("Switch camera", false) && !tapByName("Switch to front camera", false)
                    && !tapByName("Switch to back camera", false)) {
                show("Couldn't switch camera");
            } else {
                show("Switch camera");
            }
        }

        private void mode(final String name, boolean firstTry) {
            if (tapByName(name, true)) {
                show(name);
                return;
            }
            // Less used modes are under "Modes" (or "More").
            if (firstTry && (tapByName("Modes", true) || tapByName("More", true))) {
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        mode(name, false);
                    }
                }, 700);
                return;
            }
            show("Couldn't find " + name);
            logScreen();
        }

        // Anything else on screen

        private void tap(final VoiceCommands.Command command, final String heard, boolean firstTry) {
            View root = activity.getWindow().getDecorView();
            List<ScreenControls.Item> items = ScreenControls.items(root);

            ScreenControls.Item exact = ScreenControls.find(items, command.subject, 80);
            if (exact != null) {
                if (!onOffAlready(exact, command) && exact.click()) show(exact.label);
                return;
            }
            if (command.setting != null) {
                ScreenControls.Item setting = ScreenControls.find(items, command.setting, 80);
                if (setting != null) {
                    ScreenControls.Item option = ScreenControls.findOption(items, setting, command.option);
                    if (option != null) {
                        if (option.click()) show(setting.label + ": " + option.label);
                        return;
                    }
                    boolean onOff = "on".equals(command.option) || "off".equals(command.option);
                    if (onOff && setting.checked != null) {
                        boolean wanted = "on".equals(command.option);
                        if (setting.checked == wanted) show(setting.label + " is already " + command.option);
                        else if (setting.click()) show(setting.label + " " + command.option);
                        return;
                    }
                    // A button that steps through its values: one tap.
                    if (setting.click()) {
                        show(setting.label);
                        return;
                    }
                }
            }
            // Options such as the timer and flash are on Pixel Camera's settings panel.
            if (firstTry && openOptionsPanel(items)) {
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (Activities.resumed() == activity) tap(command, heard, false);
                    }
                }, 700);
                return;
            }
            ScreenControls.Item partial = ScreenControls.find(items, command.subject, 60);
            if (partial != null && partial.click()) {
                show(partial.label);
                return;
            }
            show("“" + heard + "”: not found on screen");
            logScreen(items);
        }

        private boolean onOffAlready(ScreenControls.Item item, VoiceCommands.Command command) {
            if (item.checked == null || command.option == null) return false;
            if (!"on".equals(command.option) && !"off".equals(command.option)) return false;
            boolean wanted = "on".equals(command.option);
            if (item.checked != wanted) return false;
            show(item.label + " is already " + command.option);
            return true;
        }

        /** Opens the viewfinder's settings panel. Returns false if there is no such button. */
        private boolean openOptionsPanel(List<ScreenControls.Item> items) {
            String[] names = {"Camera settings", "Open camera settings", "Settings", "Options", "More options"};
            for (String name : names) {
                ScreenControls.Item item = ScreenControls.find(items, name, 100);
                if (item != null && item.click()) {
                    VoiceLog.add("Opened " + item.label);
                    return true;
                }
            }
            return false;
        }

        /** Taps the thing called [name]. With [exact], only an exact match. */
        private boolean tapByName(String name, boolean exact) {
            View root = activity.getWindow().getDecorView();
            ScreenControls.Item item = ScreenControls.find(ScreenControls.items(root), name, exact ? 100 : 80);
            return item != null && item.click();
        }

        private void logScreen() {
            logScreen(ScreenControls.items(activity.getWindow().getDecorView()));
        }

        private void logScreen(List<ScreenControls.Item> items) {
            VoiceLog.add("On screen: " + ScreenControls.describe(items));
        }

        // endregion

        // region Label and settings

        private void show(String text) {
            show(text, LABEL_MS);
        }

        private void show(String text, long ms) {
            View content = activity.findViewById(CONTENT_ID);
            if (!(content instanceof FrameLayout)) return;
            if (label == null || label.getParent() != content) {
                label = new TextView(activity);
                label.setTag(ScreenControls.OWN_VIEW);
                label.setTextColor(0xFFFFFFFF);
                label.setTextSize(15);
                label.setGravity(Gravity.CENTER);
                label.setPadding(dp(16), dp(8), dp(16), dp(8));
                label.setBackgroundColor(0xB3000000);
                label.setElevation(16f);
                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
                params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                params.topMargin = dp(120);
                ((FrameLayout) content).addView(label, params);
            }
            label.setText(text);
            label.setVisibility(View.VISIBLE);
            label.bringToFront();
            label.removeCallbacks(hideLabel);
            label.postDelayed(hideLabel, ms);
        }

        private void openSettings() {
            try {
                activity.startActivity(new Intent(activity, VoiceSettingsActivity.class));
            } catch (Throwable t) {
                VoiceLog.add("Could not open the voice settings", t);
            }
        }

        private int dp(int value) {
            return Math.round(value * activity.getResources().getDisplayMetrics().density);
        }

        // endregion
    }

    // region Helpers

    /** One way of setting up the recogniser. */
    static final class Setup {
        final boolean onDevice;
        /** Language tag, or null for the recogniser's own default. */
        final String language;

        Setup(boolean onDevice, String language) {
            this.onDevice = onDevice;
            this.language = language;
        }

        @Override
        public String toString() {
            return (onDevice ? "on-device recogniser" : "default recogniser (offline preferred)")
                    + ", language " + (language == null ? "default" : language);
        }
    }

    /** The setup that last worked, tried first next time. */
    private static int workingSetup;

    /**
     * Recogniser setups in the order they are tried: on-device with the phone's language, the
     * recogniser's own default language, and US English; then the default recogniser (on Pixels,
     * Google's, which stays offline when its offline speech is installed).
     */
    static List<Setup> setups(Context context) {
        String tag = Locale.getDefault().toLanguageTag();
        boolean english = "en".equals(Locale.getDefault().getLanguage());
        List<Setup> setups = new ArrayList<Setup>();
        boolean onDevice = false;
        try {
            onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
        } catch (Throwable ignored) {
        }
        if (onDevice) {
            setups.add(new Setup(true, tag));
            setups.add(new Setup(true, null));
            if (english && !"en-US".equals(tag)) setups.add(new Setup(true, "en-US"));
        }
        boolean available = false;
        try {
            available = SpeechRecognizer.isRecognitionAvailable(context);
        } catch (Throwable ignored) {
        }
        if (available) {
            setups.add(new Setup(false, tag));
            setups.add(new Setup(false, null));
        }
        return setups;
    }

    /** For the log: what this phone offers for speech recognition. */
    static String environment(Context context) {
        StringBuilder text = new StringBuilder("Android ").append(Build.VERSION.SDK_INT);
        try {
            text.append(", on-device ").append(Build.VERSION.SDK_INT >= 31
                    && SpeechRecognizer.isOnDeviceRecognitionAvailable(context));
        } catch (Throwable t) {
            text.append(", on-device ?");
        }
        try {
            text.append(", recogniser ").append(SpeechRecognizer.isRecognitionAvailable(context));
        } catch (Throwable t) {
            text.append(", recogniser ?");
        }
        try {
            text.append(", service ").append(android.provider.Settings.Secure.getString(
                    context.getContentResolver(), "voice_recognition_service"));
        } catch (Throwable ignored) {
        }
        text.append(", mic ").append(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED ? "allowed" : "not allowed");
        text.append(", language ").append(Locale.getDefault().toLanguageTag());
        text.append(", app ").append(context.getPackageName());
        return text.toString();
    }

    static Intent recognizerIntent(String language) {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        if (language != null) intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        return intent;
    }

    static String errorName(int error) {
        switch (error) {
            case 1: return "network timeout";
            case 2: return "network";
            case 3: return "audio";
            case 4: return "server";
            case 5: return "client";
            case 6: return "speech timeout";
            case 7: return "no match";
            case 8: return "busy";
            case 9: return "permissions";
            case 10: return "too many requests";
            case 11: return "server disconnected";
            case 12: return "language not supported";
            case 13: return "language unavailable";
            case 14: return "cannot check support";
            case 15: return "cannot listen to download events";
            default: return "unknown";
        }
    }

    static String formatSeconds(float seconds) {
        if (seconds >= 60 && seconds % 60 == 0) return (int) (seconds / 60) + " min";
        return (seconds == (int) seconds ? String.valueOf((int) seconds) : String.valueOf(seconds)) + " s";
    }

    static String formatZoom(float zoom) {
        float rounded = Math.round(zoom * 10f) / 10f;
        if (rounded == (int) rounded) return String.valueOf((int) rounded);
        return String.valueOf(rounded);
    }

    static String distanceText(float metres) {
        if (metres < 1f) return Math.round(metres * 100f) + " cm";
        float rounded = Math.round(metres * 10f) / 10f;
        return (rounded == (int) rounded ? String.valueOf((int) rounded) : String.valueOf(rounded)) + " m";
    }

    /** "WHITE_BALANCE" as "White balance". */
    static String controlName(String key) {
        if (key == null || key.isEmpty()) return "Control";
        String name = key.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    // endregion
}

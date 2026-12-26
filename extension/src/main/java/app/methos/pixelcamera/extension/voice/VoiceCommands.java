package app.methos.pixelcamera.extension.voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns what was said into a command. Plain Java, no Android: see the command list in
 * {@link VoiceSettingsActivity} and the README.
 */
public final class VoiceCommands {
    public static final int SHUTTER = 1;
    public static final int RECORD_START = 2;
    public static final int RECORD_STOP = 3;
    public static final int ZOOM_TO = 4;
    public static final int ZOOM_IN = 5;
    public static final int ZOOM_OUT = 6;
    public static final int FOCUS_DISTANCE = 7;   // value = metres
    public static final int FOCUS_INFINITY = 8;
    public static final int FOCUS_NEAREST = 9;
    public static final int FOCUS_AUTO = 10;
    public static final int FOCUS_CENTER = 11;
    public static final int CONTROL_SET = 12;     // subject, value = 0..100
    public static final int CONTROL_UP = 13;      // subject
    public static final int CONTROL_DOWN = 14;    // subject
    public static final int PANEL_OPEN = 15;
    public static final int PANEL_CLOSE = 16;
    public static final int SWITCH_CAMERA = 17;   // value: 0 either, 1 front, 2 back
    public static final int MODE = 18;            // subject = mode name as on screen
    public static final int TAP = 19;             // subject = label, setting = optional setting name
    public static final int HELP = 20;
    public static final int SHUTTER_DELAY = 21;   // value = seconds
    public static final int SHUTTER_SERIES = 22;  // value = photos, interval = seconds between
    public static final int INTERVAL = 23;        // interval = seconds between photos, until stopped
    public static final int RECORD_FOR = 24;      // value = seconds
    public static final int CANCEL = 25;          // stops timers, series and intervals
    public static final int LISTEN_STOP = 26;
    public static final int LISTEN_START = 27;
    public static final int LOCK_PANEL = 28;
    public static final int UNLOCK_PANEL = 29;

    /** A parsed command. */
    public static final class Command {
        public final int type;
        public final String subject;
        public final float value;
        /** For TAP of "setting value" phrases: the setting part ("flash" of "flash off"), or null. */
        public final String setting;
        /** For TAP: the value part ("off" of "flash off"), or null. */
        public final String option;
        /** For SHUTTER_SERIES and INTERVAL: seconds between photos. */
        public float interval;

        Command(int type, String subject, float value, String setting, String option) {
            this.type = type;
            this.subject = subject;
            this.value = value;
            this.setting = setting;
            this.option = option;
        }

        Command(int type, String subject, float value) {
            this(type, subject, value, null, null);
        }

        @Override
        public String toString() {
            return type + ":" + subject + ":" + value + (setting != null ? ":" + setting + "=" + option : "");
        }
    }

    /** Camera modes, as said and as Pixel Camera labels them. */
    private static final String[][] MODES = {
            {"photo", "Photo"}, {"camera", "Photo"}, {"picture", "Photo"},
            {"video", "Video"},
            {"night sight", "Night Sight"}, {"night", "Night Sight"}, {"night mode", "Night Sight"},
            {"portrait", "Portrait"},
            {"panorama", "Panorama"}, {"pano", "Panorama"},
            {"photo sphere", "Photo Sphere"},
            {"slow motion", "Slow motion"}, {"slow mo", "Slow motion"}, {"slomo", "Slow motion"},
            {"time lapse", "Time Lapse"}, {"timelapse", "Time Lapse"},
            {"cinematic", "Cinematic"},
            {"long exposure", "Long Exposure"}, {"action pan", "Action Pan"},
            {"macro", "Macro"}, {"add me", "Add Me"}, {"astro", "Astrophotography"},
            {"burst", "Burst"}, {"auto snap", "AutoSnap"}, {"autosnap", "AutoSnap"},
            {"modes", "Modes"}, {"lens", "Lens"},
    };

    private static final String NUMBER = "(\\d+(?:\\.\\d+)?|\\.\\d+)";
    private static final Pattern ZOOM_NUMBER = Pattern.compile(
            "^(?:zoom|zoom to|zoom in to|zoom out to|go to|set zoom to|zoom level)\\s+" + NUMBER + "(?:\\s*(?:x|times|time|zoom))?$");
    private static final Pattern BARE_ZOOM = Pattern.compile("^" + NUMBER + "\\s*(?:x|times)(?:\\s+zoom)?$");
    private static final Pattern FOCUS_DIST = Pattern.compile(
            "^(?:focus|focus at|focus to|focus on|set focus to|focus distance)\\s+" + NUMBER
                    + "\\s*(m|meter|meters|metre|metres|cm|centimeter|centimeters|centimetre|centimetres"
                    + "|mm|millimeter|millimeters|ft|foot|feet|in|inch|inches)?$");
    private static final Pattern CONTROL_VALUE = Pattern.compile(
            "^(?:set\\s+)?(.+?)\\s+(?:to\\s+|at\\s+)?" + NUMBER + "\\s*(?:percent|%)?$");
    private static final Pattern CONTROL_STEP = Pattern.compile(
            "^(?:(increase|raise|more|decrease|lower|less|reduce)\\s+(?:the\\s+)?(.+?)|(.+?)\\s+(up|down|higher|lower|more|less|plus|minus))$");
    private static final Pattern CONTROL_EXTREME = Pattern.compile(
            "^(?:set\\s+)?(.+?)\\s+(?:to\\s+)?(?:the\\s+)?(max|maximum|full|highest|min|minimum|lowest|zero|middle|half|centre|center|default|reset|normal)$");

    private VoiceCommands() {
    }

    private static final String SECONDS = "\\s*(s|sec|secs|second|seconds|min|mins|minute|minutes)?";

    /**
     * All commands in what was said: one, or several joined by "then" ("zoom 2 then take a photo"),
     * from the first guess that gives real commands. Null if none.
     */
    public static List<Command> parseAll(List<String> guesses) {
        if (guesses == null) return null;
        for (String guess : guesses) {
            String t = normalize(guess);
            String[] parts = t.split("\\s*,?\\s*\\b(?:and then|then|after that|and)\\b\\s*");
            if (parts.length < 2) continue;
            List<Command> commands = new ArrayList<Command>();
            boolean allReal = true;
            for (String part : parts) {
                if (part.isEmpty()) continue;
                Command command = parse(part);
                if (command == null || command.type == TAP || command.type == HELP) {
                    allReal = false;
                    break;
                }
                commands.add(command);
            }
            if (allReal && commands.size() >= 2) return commands;
        }
        Command single = parse(guesses);
        if (single == null) return null;
        List<Command> one = new ArrayList<Command>();
        one.add(single);
        return one;
    }

    /** The first of the recogniser's guesses that is a command, or null. */
    public static Command parse(List<String> guesses) {
        if (guesses == null) return null;
        Command fallback = null;
        for (String guess : guesses) {
            Command command = parse(guess);
            if (command == null) continue;
            // Prefer a guess that is a real command over one that only taps a label.
            if (command.type != TAP) return command;
            if (fallback == null) fallback = command;
        }
        return fallback;
    }

    public static Command parse(String spoken) {
        String t = normalize(spoken);
        if (t.isEmpty()) return null;

        // Help
        if (t.matches("help|what can i say|commands|voice commands|show commands|list commands")) {
            return new Command(HELP, null, 0);
        }

        // Listening, timers and series
        if (t.matches("stop listening|go to sleep|sleep|that's all|thats all|that is all|done|stop voice|mic off|goodbye|bye")) {
            return new Command(LISTEN_STOP, null, 0);
        }
        if (t.matches("keep listening|start listening|listen|stay on|mic on|continuous|listen continuously")) {
            return new Command(LISTEN_START, null, 0);
        }
        if (t.matches("cancel|cancel (the )?(timer|photos|series|interval)|stop (the )?(timer|photos|series|interval|interval photos|shooting|countdown)|abort")) {
            return new Command(CANCEL, null, 0);
        }
        if (t.matches("(lock|pin|keep) (the )?(quick access|controls|quick controls|panel|sliders)( open| on)?")) {
            return new Command(LOCK_PANEL, null, 0);
        }
        if (t.matches("(unlock|unpin|release) (the )?(quick access|controls|quick controls|panel|sliders)")) {
            return new Command(UNLOCK_PANEL, null, 0);
        }
        Matcher timer = Pattern.compile("^(?:take (?:a |the )?(?:photo|picture|pic|shot|selfie)|photo|picture|shoot|snap|selfie|timer photo|shoot)"
                + "\\s+(?:in|after)\\s+" + NUMBER + SECONDS + "$").matcher(t);
        if (!timer.matches()) {
            timer = Pattern.compile("^(?:photo timer|timer photo|countdown|count down)(?: of| for)?\\s+" + NUMBER + SECONDS + "$").matcher(t);
        }
        if (timer.matches()) {
            float seconds = seconds(timer.group(1), timer.group(2));
            if (seconds > 0 && seconds <= 600) return new Command(SHUTTER_DELAY, null, seconds);
        }
        Matcher series = Pattern.compile("^(?:take|shoot|snap)\\s+(\\d+)\\s+(?:photos|pictures|pics|shots|selfies|photo|picture)"
                + "(?:\\s+(?:every|each)\\s+" + NUMBER + SECONDS + ")?$").matcher(t);
        if (series.matches()) {
            int count = (int) parseFloat(series.group(1));
            float every = series.group(2) == null ? 1f : seconds(series.group(2), series.group(3));
            if (count >= 1 && count <= 500 && every > 0) {
                Command command = new Command(SHUTTER_SERIES, null, count);
                command.interval = Math.max(0.5f, every);
                return command;
            }
        }
        Matcher interval = Pattern.compile("^(?:(?:take (?:a )?)?(?:photo|picture|pic|shot)s?\\s+every|interval(?: shooting| photos| mode)?(?: every| of)?|intervalometer(?: every| of)?)"
                + "\\s+" + NUMBER + SECONDS + "$").matcher(t);
        if (interval.matches()) {
            float every = seconds(interval.group(1), interval.group(2));
            if (every > 0) {
                Command command = new Command(INTERVAL, null, 0);
                command.interval = Math.max(1f, every);
                return command;
            }
        }
        Matcher recordFor = Pattern.compile("^(?:record|film|video|record video|start recording)\\s+(?:for\\s+)?" + NUMBER + SECONDS + "$").matcher(t);
        if (recordFor.matches()) {
            float seconds = seconds(recordFor.group(1), recordFor.group(2));
            if (seconds > 0 && seconds <= 3600) return new Command(RECORD_FOR, null, seconds);
        }

        // Shutter and recording
        if (t.matches("(take|snap|capture|shoot|grab)( a| the| my)?( photo| picture| pic| shot| selfie| image| one)?"
                + "|photo|picture|cheese|shoot|snap|capture|shutter|click|say cheese|smile")) {
            return new Command(SHUTTER, null, 0);
        }
        if (t.matches("(start )?(recording|record|filming|video recording)( video| a video)?|start (the )?video|action|roll|rolling|record video|film")) {
            return new Command(RECORD_START, null, 0);
        }
        if (t.matches("stop( recording| the recording| video| filming)?|cut|end (the )?(recording|video)|finish recording")) {
            return new Command(RECORD_STOP, null, 0);
        }

        // Zoom
        if (t.matches("zoom in( more)?|closer|zoom closer|more zoom")) return new Command(ZOOM_IN, null, 0);
        if (t.matches("zoom out( more)?|further|wider|less zoom|zoom further")) return new Command(ZOOM_OUT, null, 0);
        if (t.matches("(zoom )?(ultra ?wide|wide angle|wide)( lens| camera)?|zoom (to )?half")) return new Command(ZOOM_TO, null, 0.5f);
        if (t.matches("(zoom )?(reset|normal|main)( zoom| lens| camera)?|no zoom|zoom (off|reset|normal)")) return new Command(ZOOM_TO, null, 1f);
        if (t.matches("(zoom )?(tele|telephoto)( lens| camera)?")) return new Command(ZOOM_TO, null, 5f);
        Matcher m = ZOOM_NUMBER.matcher(t);
        if (!m.matches()) m = BARE_ZOOM.matcher(t);
        if (m.matches()) {
            float zoom = parseFloat(m.group(1));
            if (zoom > 0) return new Command(ZOOM_TO, null, zoom);
        }

        // Focus
        if (t.matches("(auto ?focus|focus auto|focus automatic|automatic focus|focus reset|reset focus)( on)?|af( on)?")) {
            return new Command(FOCUS_AUTO, null, 0);
        }
        if (t.matches("(focus )?(on |at |to )?(infinity|far|far away|distance|landscape|the distance)( focus)?|infinity focus")) {
            return new Command(FOCUS_INFINITY, null, 0);
        }
        if (t.matches("(focus )?(on |at |to )?(close|closest|nearest|near|macro|close up|minimum)( focus)?|close focus")) {
            return new Command(FOCUS_NEAREST, null, 0);
        }
        if (t.matches("focus|refocus|focus (centre|center|middle|here)|tap to focus")) {
            return new Command(FOCUS_CENTER, null, 0);
        }
        m = FOCUS_DIST.matcher(t);
        if (m.matches()) {
            float metres = toMetres(parseFloat(m.group(1)), m.group(2));
            if (metres > 0) return new Command(FOCUS_DISTANCE, null, metres);
        }

        // Quick access panel
        if (t.matches("(open|show)( the)? (quick access|controls|quick controls|quick access controls|panel|sliders)"
                + "|(quick access|controls|sliders)( open| on)?")) {
            return new Command(PANEL_OPEN, null, 0);
        }
        if (t.matches("(close|hide)( the)? (quick access|controls|quick controls|quick access controls|panel|sliders)")) {
            return new Command(PANEL_CLOSE, null, 0);
        }

        // Switch camera
        if (t.matches("(switch|flip|turn|change|swap)( the)?( camera| cameras| lens)( around)?|other camera|switch")) {
            return new Command(SWITCH_CAMERA, null, 0);
        }
        if (t.matches("(selfie|front)( camera| mode)?|(switch|go|change) to (the )?(selfie|front)( camera)?")) {
            return new Command(SWITCH_CAMERA, null, 1);
        }
        if (t.matches("(back|rear|main)( camera)|(switch|go|change) to (the )?(back|rear|main)( camera)?")) {
            return new Command(SWITCH_CAMERA, null, 2);
        }

        // Modes
        String modeText = t.replaceFirst("^(switch to|go to|change to|open|use|start|turn on)\\s+", "")
                .replaceFirst("\\s+(mode|camera)$", "");
        boolean saidMode = !modeText.equals(t) || t.endsWith(" mode");
        for (String[] mode : MODES) {
            if (modeText.equals(mode[0])) {
                // "photo" and "video" alone are the shutter and recording; "photo mode" is the mode.
                if (!saidMode && (mode[0].equals("photo") || mode[0].equals("picture") || mode[0].equals("camera"))) continue;
                return new Command(MODE, mode[1], 0);
            }
        }

        // Quick access sliders and other controls by name
        m = CONTROL_EXTREME.matcher(t);
        if (m.matches() && !m.group(1).equals("zoom")) {
            String which = m.group(2);
            float value;
            if (which.matches("max|maximum|full|highest")) value = 100;
            else if (which.matches("min|minimum|lowest|zero")) value = 0;
            else value = 50;
            return new Command(CONTROL_SET, m.group(1), value);
        }
        m = CONTROL_STEP.matcher(t);
        if (m.matches()) {
            String subject = m.group(2) != null ? m.group(2) : m.group(3);
            String word = m.group(1) != null ? m.group(1) : m.group(4);
            boolean up = word.matches("increase|raise|more|up|higher|plus");
            if (!subject.equals("zoom")) return new Command(up ? CONTROL_UP : CONTROL_DOWN, subject, 0);
        }
        m = CONTROL_VALUE.matcher(t);
        if (m.matches() && !m.group(1).matches("zoom|focus|timer|ratio|aspect ratio|resolution|.*\\btimer")) {
            float value = parseFloat(m.group(2));
            if (value >= 0 && value <= 100) return new Command(CONTROL_SET, m.group(1), value);
        }

        // Anything else: a button or option on the screen, by its name.
        String label = t.replaceFirst("^(tap|press|click|select|choose|pick|hit|toggle|open)\\s+(on\\s+)?(the\\s+)?", "");
        String setting = null;
        String option = null;
        Matcher onOff = Pattern.compile("^turn (on|off) (?:the )?(.+)$").matcher(label);
        if (onOff.matches()) {
            setting = onOff.group(2);
            option = onOff.group(1);
            label = setting + " " + option;
        } else {
            int space = label.lastIndexOf(' ');
            if (space > 0) {
                setting = label.substring(0, space);
                option = label.substring(space + 1);
            }
        }
        if (label.isEmpty()) return null;
        return new Command(TAP, label, 0, setting, option);
    }

    // region Text

    /** Lower case, words and numbers only, number words as digits ("two point five" -> "2.5"). */
    public static String normalize(String spoken) {
        if (spoken == null) return "";
        String t = spoken.toLowerCase(Locale.ROOT)
                .replace('×', 'x')
                .replace("%", " percent")
                .replaceAll("[^a-z0-9.\\s:]", " ")
                .replaceAll("(?<=\\d)x\\b", " x")
                .replaceAll("\\s+", " ")
                .trim();
        t = t.replaceAll("\\.$", "").trim();
        // Polite and wake words around the command.
        t = t.replaceAll("^(hey |ok |okay )?(camera|pixel)[ ,]+", "");
        t = t.replaceAll("^(please |can you |could you )+", "").replaceAll(" please$", "");
        t = numberWords(t);
        // "16 by 9" as "16:9"; "3 seconds" as "3 s" is left to the screen matching.
        t = t.replaceAll("(\\d+) (?:by|to|x) (\\d+)(?! percent)", "$1:$2");
        return t.trim();
    }

    private static final String[] UNITS = {
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    };
    private static final String[] TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};

    /** Number words to digits: "fifty five" -> 55, "two point five" -> 2.5, "a hundred" -> 100, "half" -> .5. */
    static String numberWords(String t) {
        String[] words = t.split(" ");
        List<String> out = new ArrayList<String>();
        int i = 0;
        while (i < words.length) {
            int[] consumed = new int[1];
            Integer whole = readInt(words, i, consumed);
            if (whole == null) {
                if (words[i].equals("point") && i + 1 < words.length && digitWord(words[i + 1]) >= 0) {
                    // "point five"
                    StringBuilder fraction = new StringBuilder(".");
                    int j = i + 1;
                    while (j < words.length && digitWord(words[j]) >= 0) fraction.append(digitWord(words[j++]));
                    out.add(fraction.toString());
                    i = j;
                    continue;
                }
                out.add(words[i]);
                i++;
                continue;
            }
            i += consumed[0];
            String number = String.valueOf(whole);
            if (i + 1 < words.length && words[i].equals("point") && digitWord(words[i + 1]) >= 0) {
                StringBuilder fraction = new StringBuilder(".");
                int j = i + 1;
                while (j < words.length && digitWord(words[j]) >= 0) fraction.append(digitWord(words[j++]));
                number += fraction;
                i = j;
            } else if (i + 2 < words.length && words[i].equals("and") && words[i + 1].equals("a") && words[i + 2].equals("half")) {
                number += ".5";
                i += 3;
            }
            out.add(number);
        }
        String joined = join(out);
        // "1 . 5" or "1. 5" from some recognisers.
        joined = joined.replaceAll("(\\d) ?\\. ?(\\d)", "$1.$2");
        joined = joined.replaceAll("\\bhalf (x|times|zoom)\\b", ".5 $1").replaceAll("^half$", ".5");
        return joined;
    }

    private static Integer readInt(String[] words, int start, int[] consumed) {
        String word = words[start];
        if (word.matches("\\d+(\\.\\d+)?")) {
            consumed[0] = 1;
            try {
                if (word.contains(".")) return null;
                return Integer.parseInt(word);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        int i = start;
        int value = -1;
        if ((words[i].equals("a") || words[i].equals("one")) && i + 1 < words.length && words[i + 1].equals("hundred")) {
            consumed[0] = 2;
            return 100;
        }
        int tens = indexOf(TENS, words[i]);
        if (tens >= 2) {
            value = tens * 10;
            i++;
            if (i < words.length) {
                int unit = indexOf(UNITS, words[i]);
                if (unit >= 1 && unit <= 9) {
                    value += unit;
                    i++;
                }
            }
        } else {
            int unit = indexOf(UNITS, words[i]);
            if (unit >= 0) {
                value = unit;
                i++;
            }
        }
        if (value < 0) return null;
        if (i < words.length && words[i].equals("hundred")) {
            value *= 100;
            i++;
        }
        consumed[0] = i - start;
        return value;
    }

    private static int digitWord(String word) {
        if (word.matches("\\d")) return word.charAt(0) - '0';
        int unit = indexOf(UNITS, word);
        return unit >= 0 && unit <= 9 ? unit : (word.equals("oh") ? 0 : -1);
    }

    private static int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i;
        return -1;
    }

    private static String join(List<String> words) {
        StringBuilder builder = new StringBuilder();
        for (String word : words) {
            if (builder.length() > 0) builder.append(' ');
            builder.append(word);
        }
        return builder.toString();
    }

    private static float parseFloat(String text) {
        try {
            return Float.parseFloat(text);
        } catch (NumberFormatException e) {
            return -1f;
        }
    }

    private static float seconds(String number, String unit) {
        float value = parseFloat(number);
        if (value <= 0) return -1f;
        if (unit != null && unit.startsWith("m")) value *= 60f;
        return value;
    }

    private static float toMetres(float value, String unit) {
        if (value <= 0) return -1f;
        if (unit == null || unit.startsWith("m") && !unit.startsWith("mm") && !unit.startsWith("mil")) return value;
        if (unit.startsWith("c")) return value / 100f;
        if (unit.startsWith("mm") || unit.startsWith("mil")) return value / 1000f;
        if (unit.startsWith("f")) return value * 0.3048f;
        if (unit.startsWith("in")) return value * 0.0254f;
        return value;
    }

    // endregion
}

package app.methos.pixelcamera.extension.quickaccess;

import android.graphics.Path;

/** Parses the SVG path subset used by Material icons: M L H V C S Z, absolute and relative. */
final class SvgPath {
    private final String data;
    private int index;

    private SvgPath(String data) {
        this.data = data;
    }

    static Path parse(String data) {
        return new SvgPath(data).build();
    }

    private Path build() {
        Path path = new Path();
        float x = 0, y = 0, startX = 0, startY = 0, ctrlX = 0, ctrlY = 0;
        char command = 'M';
        char previous = ' ';

        while (true) {
            skipSeparators();
            if (index >= data.length()) break;
            char c = data.charAt(index);
            if (Character.isLetter(c)) {
                command = c;
                index++;
            } else if (command == 'M') {
                command = 'L'; // Coordinates after a moveto are implicit linetos.
            } else if (command == 'm') {
                command = 'l';
            }

            boolean relative = Character.isLowerCase(command);
            float ox = relative ? x : 0, oy = relative ? y : 0;
            switch (Character.toUpperCase(command)) {
                case 'M':
                    x = ox + number();
                    y = oy + number();
                    startX = x;
                    startY = y;
                    path.moveTo(x, y);
                    break;
                case 'L':
                    x = ox + number();
                    y = oy + number();
                    path.lineTo(x, y);
                    break;
                case 'H':
                    x = ox + number();
                    path.lineTo(x, y);
                    break;
                case 'V':
                    y = oy + number();
                    path.lineTo(x, y);
                    break;
                case 'C': {
                    float x1 = ox + number(), y1 = oy + number();
                    float x2 = ox + number(), y2 = oy + number();
                    x = ox + number();
                    y = oy + number();
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    ctrlX = x2;
                    ctrlY = y2;
                    break;
                }
                case 'S': {
                    char p = Character.toUpperCase(previous);
                    float x1 = (p == 'C' || p == 'S') ? 2 * x - ctrlX : x;
                    float y1 = (p == 'C' || p == 'S') ? 2 * y - ctrlY : y;
                    float x2 = ox + number(), y2 = oy + number();
                    x = ox + number();
                    y = oy + number();
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    ctrlX = x2;
                    ctrlY = y2;
                    break;
                }
                case 'Z':
                    path.close();
                    x = startX;
                    y = startY;
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported path command " + command);
            }
            previous = command;
        }
        return path;
    }

    private void skipSeparators() {
        while (index < data.length()) {
            char c = data.charAt(index);
            if (c != ' ' && c != ',') break;
            index++;
        }
    }

    private float number() {
        skipSeparators();
        int start = index;
        if (index < data.length() && (data.charAt(index) == '-' || data.charAt(index) == '+')) index++;
        boolean dot = false;
        while (index < data.length()) {
            char c = data.charAt(index);
            if (c == '.') {
                if (dot) break; // "1.1.9" is 1.1 followed by .9
                dot = true;
            } else if (!Character.isDigit(c)) {
                break;
            }
            index++;
        }
        return Float.parseFloat(data.substring(start, index));
    }
}

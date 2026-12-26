package app.methos.pixelcamera.extension.voice;

import android.graphics.Rect;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.Checkable;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Finds buttons and options on the camera screen by what they are called, and taps them.
 *
 * Pixel Camera's screen mixes classic views and Jetpack Compose. Views are read directly (their
 * text or content description). Compose content is read through the same node tree TalkBack uses
 * (the view's AccessibilityNodeProvider), and tapped with the click action TalkBack uses. A label
 * on a part that can't be tapped by itself taps the nearest tappable thing around it.
 */
final class ScreenControls {
    private static final String TAG = "MorpheVoice";
    private static final int NO_ID = -1; // AccessibilityNodeProvider.HOST_VIEW_ID
    private static final int MAX_NODES = 3000;
    /** Tag on the views this feature adds, so they are never matched. */
    static final String OWN_VIEW = "morphe_voice";

    /** Something on screen with a name. */
    static final class Item {
        final String label;
        final String[] words;
        /** What a tap goes to: a view, or a view's Compose node. */
        final View view;
        final AccessibilityNodeProvider provider;
        final int virtualId;
        /** Containers around the item, nearest first: views, or Long(view hash << 32 | node id). */
        final List<Object> ancestors;
        /** Whether it is on or off, or null when it isn't a switch. */
        final Boolean checked;

        Item(String label, View view, AccessibilityNodeProvider provider, int virtualId, List<Object> ancestors, Boolean checked) {
            this.label = label;
            this.words = words(label);
            this.view = view;
            this.provider = provider;
            this.virtualId = virtualId;
            this.ancestors = ancestors;
            this.checked = checked;
        }

        boolean click() {
            try {
                if (provider != null) {
                    return provider.performAction(virtualId, AccessibilityNodeInfo.ACTION_CLICK, (Bundle) null);
                }
                return view.performClick();
            } catch (Throwable t) {
                Log.w(TAG, "Could not tap " + label, t);
                return false;
            }
        }

        boolean sameTarget(Item other) {
            return other != null && other.view == view && other.virtualId == virtualId;
        }
    }

    private ScreenControls() {
    }

    // region Reading the screen

    static List<Item> items(View root) {
        List<Item> items = new ArrayList<Item>();
        if (root != null) collect(root, new ArrayList<Object>(), null, items, new int[1]);
        return items;
    }

    private static void collect(View view, List<Object> ancestors, View clickableAncestor, List<Item> out, int[] count) {
        if (count[0]++ > MAX_NODES) return;
        if (view.getVisibility() != View.VISIBLE || OWN_VIEW.equals(view.getTag())) return;
        if (view.getWidth() <= 0 || view.getHeight() <= 0) return;
        if (!view.getGlobalVisibleRect(new Rect())) return;

        View clickable = view.isClickable() || view.isLongClickable() ? view : clickableAncestor;

        AccessibilityNodeProvider provider = null;
        try {
            provider = view.getAccessibilityNodeProvider();
        } catch (Throwable ignored) {
        }
        if (provider != null) {
            collectVirtual(view, provider, ancestors, out, count);
        }

        String label = labelOf(view);
        if (label != null && clickable != null) {
            Boolean checked = view instanceof Checkable ? Boolean.valueOf(((Checkable) view).isChecked()) : null;
            out.add(new Item(label, clickable, null, NO_ID, new ArrayList<Object>(ancestors), checked));
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            List<Object> inner = new ArrayList<Object>(ancestors.size() + 1);
            inner.add(view);
            inner.addAll(ancestors);
            for (int i = 0; i < group.getChildCount(); i++) {
                collect(group.getChildAt(i), inner, clickable, out, count);
            }
        }
    }

    private static String labelOf(View view) {
        CharSequence description = view.getContentDescription();
        if (description != null && description.length() > 0) return description.toString();
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (text != null && text.length() > 0) return text.toString();
        }
        return null;
    }

    // Compose: the node tree TalkBack reads.

    private static Method childIdMethod;
    private static boolean childIdFailed;

    private static void collectVirtual(View host, AccessibilityNodeProvider provider, List<Object> ancestors,
                                       List<Item> out, int[] count) {
        try {
            AccessibilityNodeInfo root = provider.createAccessibilityNodeInfo(NO_ID);
            if (root == null) return;
            walkVirtual(host, provider, root, NO_ID, ancestors, -1, out, count, 0);
        } catch (Throwable t) {
            Log.w(TAG, "Could not read " + host.getClass().getName(), t);
        }
    }

    private static void walkVirtual(View host, AccessibilityNodeProvider provider, AccessibilityNodeInfo node, int id,
                                    List<Object> ancestors, int clickableId, List<Item> out, int[] count, int depth) {
        if (count[0]++ > MAX_NODES || depth > 60) return;
        if (!node.isVisibleToUser()) return;
        boolean clickable = node.isClickable() || hasClick(node);
        int target = clickable ? id : clickableId;

        String label = null;
        CharSequence description = node.getContentDescription();
        if (description != null && description.length() > 0) label = description.toString();
        CharSequence text = node.getText();
        if (text != null && text.length() > 0) label = label == null ? text.toString() : label + " " + text;
        if (label != null && target != NO_ID) {
            Boolean checked = node.isCheckable() ? Boolean.valueOf(node.isChecked()) : null;
            out.add(new Item(label, host, provider, target, new ArrayList<Object>(ancestors), checked));
        }

        int children = node.getChildCount();
        if (children == 0) return;
        List<Object> inner = new ArrayList<Object>(ancestors.size() + 1);
        inner.add(Long.valueOf(((long) System.identityHashCode(host) << 32) | (id & 0xFFFFFFFFL)));
        inner.addAll(ancestors);
        for (int i = 0; i < children; i++) {
            int childId = childId(node, i);
            if (childId == Integer.MIN_VALUE) continue;
            AccessibilityNodeInfo child = provider.createAccessibilityNodeInfo(childId);
            if (child == null) continue;
            walkVirtual(host, provider, child, childId, inner, target, out, count, depth + 1);
        }
    }

    private static boolean hasClick(AccessibilityNodeInfo node) {
        try {
            List<AccessibilityNodeInfo.AccessibilityAction> actions = node.getActionList();
            if (actions == null) return false;
            for (AccessibilityNodeInfo.AccessibilityAction action : actions) {
                if (action.getId() == AccessibilityNodeInfo.ACTION_CLICK) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * The virtual id of a node's child. AccessibilityNodeInfo keeps child ids as (virtual id << 32 |
     * view id); getChild() only works inside an accessibility service, so the id is read directly.
     */
    private static int childId(AccessibilityNodeInfo node, int index) {
        if (childIdFailed) return Integer.MIN_VALUE;
        try {
            if (childIdMethod == null) {
                childIdMethod = AccessibilityNodeInfo.class.getMethod("getChildId", int.class);
            }
            long id = (Long) childIdMethod.invoke(node, index);
            return (int) (id >> 32);
        } catch (Throwable t) {
            childIdFailed = true;
            Log.w(TAG, "Can't read Compose controls on this Android version", t);
            return Integer.MIN_VALUE;
        }
    }

    // endregion

    // region Matching

    /** Lower case words; letters and digits apart ("3s" as "3 s"), "×" as "x". */
    static String[] words(String label) {
        String t = label.toLowerCase(Locale.ROOT).replace('×', 'x')
                .replaceAll("(?<=\\d)(?=[a-z])|(?<=[a-z])(?=\\d)", " ")
                .replaceAll("[^a-z0-9.:]+", " ")
                .replaceAll("(?<!\\d)\\.|\\.(?!\\d)", " ")
                .trim();
        if (t.isEmpty()) return new String[0];
        return t.split(" ");
    }

    private static boolean sameWord(String a, String b) {
        if (a.equals(b)) return true;
        if (a.matches("[0-9.:]+") || b.matches("[0-9.:]+")) {
            try {
                return Float.parseFloat(a) == Float.parseFloat(b);
            } catch (NumberFormatException e) {
                return false;
            }
        }
        // shadow/shadows, second/seconds, sec/seconds
        if (a.length() >= 3 && b.length() >= 3 && (a.startsWith(b) || b.startsWith(a))) return true;
        return false;
    }

    private static boolean containsWord(String[] haystack, String word) {
        for (String w : haystack) if (sameWord(w, word)) return true;
        return false;
    }

    /** Filler words that may be said but aren't on screen, or are on screen but not said. */
    private static boolean filler(String word) {
        return word.matches("the|a|an|to|mode|button|option|on|s|sec|secs|second|seconds|x");
    }

    /**
     * How well a label matches what was said: 100 same words, 80+ every word said is in the label,
     * 50+ every word of the label was said, 0 no match.
     */
    static int score(String[] said, Item item) {
        String[] label = item.words;
        if (label.length == 0 || said.length == 0) return 0;
        int saidWords = 0;
        boolean allSaid = true;
        for (String word : said) {
            if (filler(word) && !containsWord(label, word)) continue;
            saidWords++;
            if (!containsWord(label, word)) {
                allSaid = false;
                break;
            }
        }
        int labelWords = 0;
        boolean allLabel = true;
        for (String word : label) {
            if (filler(word) && !containsWord(said, word)) continue;
            labelWords++;
            if (!containsWord(said, word)) allLabel = false;
        }
        if (saidWords == 0 || labelWords == 0) return 0;
        if (allSaid && allLabel) return 100;
        if (allSaid) return Math.max(80, 95 - (labelWords - saidWords) * 3);
        if (allLabel) return 50 + Math.min(25, labelWords * 8);
        return 0;
    }

    /** The best match for what was said with at least [minimum] score, or null. */
    static Item find(List<Item> items, String said, int minimum) {
        String[] words = words(said);
        Item best = null;
        int bestScore = minimum - 1;
        for (Item item : items) {
            int score = score(words, item);
            if (score > bestScore) {
                best = item;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * For "flash off", "timer 3": the [option] next to the [setting] (in the same row or group), or
     * null.
     */
    static Item findOption(List<Item> items, Item setting, String option) {
        String[] words = words(option);
        for (int level = 0; level < Math.min(4, setting.ancestors.size()); level++) {
            Object group = setting.ancestors.get(level);
            Item best = null;
            int bestScore = 79;
            for (Item item : items) {
                if (item.sameTarget(setting) || !item.ancestors.contains(group)) continue;
                int score = score(words, item);
                if (score > bestScore) {
                    best = item;
                    bestScore = score;
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    /** The first view of a class whose name ends with [suffix], or null. */
    static View findViewOfClass(View view, String suffix) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (view.getClass().getName().endsWith(suffix)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findViewOfClass(group.getChildAt(i), suffix);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** For the log: what is on screen. */
    static String describe(List<Item> items) {
        StringBuilder text = new StringBuilder();
        for (Item item : items) {
            if (text.length() > 0) text.append(" | ");
            text.append(item.label.replace('\n', ' '));
        }
        return text.toString();
    }

    // endregion
}

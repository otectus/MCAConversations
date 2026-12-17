package dev.otectus.mcaconversations.compat.heartstead;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Decodes Heartstead ({@code com.delirium.pueblovivo.L}) encoded strings containing control markers
 * ({@code \u0001}, {@code \u0002}, {@code \u0003}, {@code \u0005...\u0006}, and {@code ⟪...⟫})
 * into plain human-readable text.
 */
public final class HeartsteadTextDecoder {

    private static final char OPEN = '\u0001';
    private static final char SEP = '\u0002';
    private static final char CLOSE = '\u0003';
    private static final char KEY = '\u0005';
    private static final char KEY_END = '\u0006';
    private static final char ITEM = '⟪';
    private static final char ITEM_END = '⟫';

    private HeartsteadTextDecoder() {
    }

    public static String decode(@Nullable String raw, @Nullable MethodHandle lStrHandle, @Nullable MethodHandle lEsHandle) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        if (containsControlMarkers(raw)) {
            if (lStrHandle != null) {
                try {
                    Object res = lStrHandle.invoke(raw);
                    if (res instanceof String s && !containsControlMarkers(s)) {
                        return s.trim();
                    }
                } catch (Throwable ignored) {
                }
            }
            if (lEsHandle != null) {
                try {
                    Object res = lEsHandle.invoke(raw);
                    if (res instanceof String s && !containsControlMarkers(s)) {
                        return s.trim();
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return decodePureJava(raw);
    }

    public static boolean containsControlMarkers(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        return raw.indexOf(OPEN) >= 0
                || raw.indexOf(SEP) >= 0
                || raw.indexOf(CLOSE) >= 0
                || raw.indexOf(KEY) >= 0
                || raw.indexOf(KEY_END) >= 0
                || raw.indexOf(ITEM) >= 0;
    }

    /** Pure-Java fallback decoder that works even on unit-test JVMs or after Heartstead removal. */
    public static String decodePureJava(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length());
        int[] idx = new int[]{0};
        decodeSeq(raw, idx, out, false);
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    private static void decodeSeq(String raw, int[] pos, StringBuilder out, boolean stopAtDelimiter) {
        while (pos[0] < raw.length()) {
            char c = raw.charAt(pos[0]);
            if (stopAtDelimiter && (c == SEP || c == CLOSE)) {
                return;
            }
            if (c == OPEN) {
                pos[0]++;
                decodeTemplate(raw, pos, out);
            } else if (c == KEY) {
                pos[0]++;
                int end = raw.indexOf(KEY_END, pos[0]);
                if (end < 0) {
                    out.append(prettifyToken(raw.substring(pos[0])));
                    pos[0] = raw.length();
                } else {
                    out.append(prettifyToken(raw.substring(pos[0], end)));
                    pos[0] = end + 1;
                }
            } else if (c == ITEM) {
                pos[0]++;
                int end = raw.indexOf(ITEM_END, pos[0]);
                if (end < 0) {
                    out.append(prettifyToken(raw.substring(pos[0])));
                    pos[0] = raw.length();
                } else {
                    out.append(prettifyToken(raw.substring(pos[0], end)));
                    pos[0] = end + 1;
                }
            } else if (c == SEP || c == CLOSE || c == KEY_END || c == ITEM_END) {
                pos[0]++;
            } else {
                out.append(c);
                pos[0]++;
            }
        }
    }

    private static void decodeTemplate(String raw, int[] pos, StringBuilder out) {
        StringBuilder tmpl = new StringBuilder();
        decodeSeq(raw, pos, tmpl, true);
        List<String> args = new ArrayList<>();
        while (pos[0] < raw.length() && raw.charAt(pos[0]) == SEP) {
            pos[0]++;
            StringBuilder arg = new StringBuilder();
            decodeSeq(raw, pos, arg, true);
            args.add(arg.toString());
        }
        if (pos[0] < raw.length() && raw.charAt(pos[0]) == CLOSE) {
            pos[0]++;
        }
        out.append(formatArgs(tmpl.toString(), args));
    }

    private static String formatArgs(String template, List<String> args) {
        if (args.isEmpty()) {
            return template.replace("%%", "%");
        }
        StringBuilder out = new StringBuilder(template.length() + 16);
        int seqArg = 0;
        for (int i = 0; i < template.length(); i++) {
            char c = template.charAt(i);
            if (c == '%' && i + 1 < template.length()) {
                char next = template.charAt(i + 1);
                if (next == '%') {
                    out.append('%');
                    i++;
                    continue;
                }
                if (next == 's') {
                    if (seqArg < args.size()) {
                        out.append(args.get(seqArg));
                    }
                    seqArg++;
                    i++;
                    continue;
                }
                int j = i + 1;
                while (j < template.length() && Character.isDigit(template.charAt(j))) {
                    j++;
                }
                if (j > i + 1 && j + 1 < template.length()
                        && template.charAt(j) == '$' && template.charAt(j + 1) == 's') {
                    int idx = Integer.parseInt(template.substring(i + 1, j)) - 1;
                    if (idx >= 0 && idx < args.size()) {
                        out.append(args.get(idx));
                    }
                    i = j + 1;
                    continue;
                }
            }
            out.append(c);
        }
        return out.toString();
    }

    private static String prettifyToken(String token) {
        if (token == null || token.isBlank()) {
            return "";
        }
        String t = token.trim();
        int colon = t.indexOf(':');
        if (colon >= 0 && colon + 1 < t.length()) {
            t = t.substring(colon + 1);
        }
        int dot = t.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < t.length()) {
            t = t.substring(dot + 1);
        }
        return t.replace('_', ' ').toLowerCase(Locale.ROOT);
    }
}

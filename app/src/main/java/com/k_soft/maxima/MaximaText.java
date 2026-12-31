/*
    Copyright (C) 2012-2019 Yasuaki Honda (yasuaki.honda@gmail.com)
	Copyright (C) 2026-2027 Karen Kharatian (https://github.com/karen-kharatian)

    This file is part of Maxima on Android.
    Originally developed by Yasuaki Honda.
    This fork is developed and maintained by Karen Kharatian.

    This program is free software: you can redistribute it and/or modify
	it under the terms of the GNU General Public License as published by
	the Free Software Foundation, either version 3 of the License, or
	(at your option) any later version.

	This program is distributed in the hope that it will be useful,
	but WITHOUT ANY WARRANTY; without even the implied warranty of
	MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
	GNU General Public License for more details.

	You should have received a copy of the GNU General Public License
	along with this program. If not, see https://www.gnu.org/licenses/.
*/

package com.k_soft.maxima;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text processing between the input field, Maxima and the web views. Plain
 * Java without Android dependencies, so that it is covered by JVM unit tests.
 */
final class MaximaText {
    private static final Pattern OLD_MANUAL_URL =
            Pattern.compile("maxima-doc/(?:en/)?([A-Za-z_]+)/maxima\\.html$");
    private static final Pattern MBOX_VERB =
            Pattern.compile("\\\\\\\\mbox\\{\\\\\\\\verb\\|(.)\\|\\}");
    private static final Pattern TRAILING_PROMPT =
            Pattern.compile("(?:^|\\n)(\\([^()\\s]+\\d+\\) )\\z");

    private MaximaText() {
    }

    private static boolean isTrailingWhitespace(char c) {
        return Character.isWhitespace(c)
                || c == '\u00A0'
                || c == '\u2007'
                || c == '\u202F'
                || c == '\u200B';
    }

    private static int trimmedEnd(String s) {
        int i = s.length() - 1;
        while (i >= 0 && isTrailingWhitespace(s.charAt(i))) {
            i--;
        }
        return i;
    }

    private static String trimSegment(String cmd, int start, int end) {
        while (start < end && isTrailingWhitespace(cmd.charAt(start))) {
            start++;
        }
        while (end > start && isTrailingWhitespace(cmd.charAt(end - 1))) {
            end--;
        }
        return cmd.substring(start, end);
    }

    private static boolean isLispCommand(String cmd, int start, int end) {
        if (!cmd.regionMatches(true, start, ":lisp", 0, 5)) {
            return false;
        }
        if (start + 5 >= end || isTrailingWhitespace(cmd.charAt(start + 5))) {
            return true;
        }
        return cmd.regionMatches(true, start, ":lisp-quiet", 0, 11)
                && (start + 11 >= end || isTrailingWhitespace(cmd.charAt(start + 11)));
    }

    /** Removes trailing whitespace (including CR/LF and NBSP). */
    static String trimTrailingWhitespace(String cmd) {
        return cmd.substring(0, trimmedEnd(cmd) + 1);
    }

    /**
     * Returns Maxima's trailing input prompt (e.g. "(%i2) ") from a plain-text
     * output chunk, or null if the chunk does not end with one.
     */
    static String extractTrailingPrompt(String output) {
        Matcher m = TRAILING_PROMPT.matcher(output);
        return m.find() ? m.group(1) : null;
    }

    private static boolean isEscaped(String s, int index) {
        int backslashes = 0;
        for (int i = index - 1; i >= 0 && s.charAt(i) == '\\'; i--) {
            backslashes++;
        }
        return (backslashes % 2) == 1;
    }

    /**
     * Terminates a command with ';' unless its last non-whitespace character is
     * an unescaped ';' or '$'. Trailing whitespace (including CR/LF and NBSP)
     * is removed. Returns "" for empty or whitespace-only input.
     */
    static String terminateCommand(String cmd) {
        int i = trimmedEnd(cmd);
        if (i < 0) {
            return "";
        }
        char c = cmd.charAt(i);
        if ((c == ';' || c == '$') && !isEscaped(cmd, i)) {
            return cmd.substring(0, i + 1);
        } else {
            return cmd.substring(0, i + 1) + ';';
        }
    }

    /**
     * Splits input into individual top-level Maxima commands so each command
     * can be sent and read up to its own 0x04 prompt marker without shifting
     * subsequent outputs. Respects strings, nested block comments, escaped
     * characters, and newline-terminated ':' / '?' commands.
     *
     * Empty or comment-only segments (including redundant terminators such as
     * the second ';' in "42;;") are dropped so they do not produce stray
     * syntax errors or extra prompts.
     */
    static List<String> splitCommands(String cmd) {
        List<String> commands = new ArrayList<String>();
        int end = trimmedEnd(cmd) + 1;
        boolean inString = false;
        int commentDepth = 0;
        boolean hasCode = false;
        boolean inLineCmd = false;
        boolean inLispCmd = false;
        int lispParenDepth = 0;
        int segStart = 0;

        for (int i = 0; i < end; i++) {
            char c = cmd.charAt(i);
            if (commentDepth > 0) {
                if (c == '/' && i + 1 < end && cmd.charAt(i + 1) == '*') {
                    commentDepth++;
                    i++;
                } else if (c == '*' && i + 1 < end && cmd.charAt(i + 1) == '/') {
                    commentDepth--;
                    i++;
                }
                continue;
            }
            if (inString) {
                if (c == '\\') {
                    if (i + 1 < end) {
                        i++;
                    }
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (inLineCmd) {
                if (inLispCmd) {
                    if (c == ';') {
                        // Lisp line comment runs to end of line.
                        while (i < end && cmd.charAt(i) != '\n' && cmd.charAt(i) != '\r') {
                            i++;
                        }
                        c = i < end ? cmd.charAt(i) : '\n';
                    } else if (c == '"') {
                        inString = true;
                        continue;
                    } else if (c == '#' && i + 1 < end && cmd.charAt(i + 1) == '\\') {
                        // Skip Lisp character literal (e.g. #\(, #\), #\;).
                        i += 2;
                        continue;
                    } else if (c == '(') {
                        lispParenDepth++;
                        continue;
                    } else if (c == ')' && lispParenDepth > 0) {
                        lispParenDepth--;
                        continue;
                    }
                }
                if ((c == '\n' || c == '\r') && (!inLispCmd || lispParenDepth == 0)) {
                    String seg = trimSegment(cmd, segStart, i);
                    if (!seg.isEmpty()) {
                        commands.add(seg);
                    }
                    if (c == '\r' && i + 1 < end && cmd.charAt(i + 1) == '\n') {
                        i++;
                    }
                    segStart = i + 1;
                    hasCode = false;
                    inLineCmd = false;
                    inLispCmd = false;
                    lispParenDepth = 0;
                }
                continue;
            }
            if (c == '\\') {
                hasCode = true;
                if (i + 1 < end) {
                    i++;
                }
                continue;
            }
            if (c == '"') {
                hasCode = true;
                inString = true;
                continue;
            }
            if (c == '/' && i + 1 < end && cmd.charAt(i + 1) == '*') {
                commentDepth = 1;
                i++;
                continue;
            }
            if (c == ';' || c == '$') {
                if (hasCode) {
                    String seg = trimSegment(cmd, segStart, i + 1);
                    if (!seg.isEmpty()) {
                        commands.add(seg);
                    }
                }
                segStart = i + 1;
                hasCode = false;
                continue;
            }
            if (!isTrailingWhitespace(c)) {
                if (!hasCode && (c == ':' || c == '?')) {
                    inLineCmd = true;
                    inLispCmd = (c == ':') && isLispCommand(cmd, i, end);
                    lispParenDepth = 0;
                }
                hasCode = true;
            }
        }

        if (hasCode) {
            String seg = trimSegment(cmd, segStart, end);
            if (!seg.isEmpty()) {
                commands.add(inLineCmd ? seg : terminateCommand(seg));
            }
        }
        return commands;
    }

    /**
     * Detects lexically incomplete input that would make Maxima's parser block
     * forever waiting for more characters on an interactive pipe (an unclosed
     * string, an unclosed nested block comment, or a trailing unescaped
     * backslash). Returns an error message to show, or null if input is safe.
     */
    static String findUnclosedInputError(String cmd) {
        int end = trimmedEnd(cmd) + 1;
        boolean inString = false;
        int commentDepth = 0;
        for (int i = 0; i < end; i++) {
            char c = cmd.charAt(i);
            if (commentDepth > 0) {
                if (c == '/' && i + 1 < end && cmd.charAt(i + 1) == '*') {
                    commentDepth++;
                    i++;
                } else if (c == '*' && i + 1 < end && cmd.charAt(i + 1) == '/') {
                    commentDepth--;
                    i++;
                }
            } else if (inString) {
                if (c == '\\') {
                    if (i + 1 >= end) {
                        return "incorrect syntax: unclosed string.";
                    }
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
            } else {
                if (c == '\\') {
                    if (i + 1 >= end) {
                        return "incorrect syntax: trailing backslash.";
                    }
                    i++;
                } else if (c == '"') {
                    inString = true;
                } else if (c == '/' && i + 1 < end && cmd.charAt(i + 1) == '*') {
                    commentDepth = 1;
                    i++;
                }
            }
        }
        if (inString) {
            return "incorrect syntax: unclosed string.";
        }
        if (commentDepth > 0) {
            return "incorrect syntax: unclosed comment.";
        }
        return null;
    }

    /**
     * Extracts the input commands from a manual example such as
     * "(%i1) expand((x+y)^2);\n(%o1) ...\n(%i2) factor(%);" -- one entry per
     * (%iN) line, cut after its last ';' or '$'.
     */
    static String[] exampleCommands(String example) {
        String[] parts = example.split("\n\\(%");
        parts[0] = parts[0].replaceFirst("^\\(%", "");
        List<String> commands = new ArrayList<String>();
        for (String part : parts) {
            part = part.replaceAll("\n", " ");
            if (!part.startsWith("i")) {
                continue;
            }
            String cmd = part.substring(part.indexOf(" ") + 1);
            int end = cmd.lastIndexOf(";");
            if (end <= 0) {
                end = cmd.lastIndexOf("$");
            }
            if (end > 0) {
                cmd = cmd.substring(0, end + 1); // keep the terminator
            }
            commands.add(cmd);
        }
        return commands.toArray(new String[0]);
    }

    /** Escapes single quotes for a JavaScript string literal in single quotes. */
    static String escapeQuotes(String text) {
        return text.replace("'", "\\'");
    }

    /**
     * Escapes user command text for a single-quoted JavaScript literal passed
     * to window.UpdateInput(...), converting line breaks to <br>.
     */
    static String escapeForJsInput(String text) {
        return text
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r\n", "<br>")
                .replace("\r", "<br>")
                .replace("\n", "<br>")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029");
    }

    /** Replaces every occurrence of pattern (literally). */
    static String substitute(String input, String pattern, String replacement) {
        return input.replace(pattern, replacement);
    }

    /**
     * Inside \mbox{...}, turns line breaks into "}\\ \mbox{" so that a
     * multi-line text box becomes one box per line (with the backslashes
     * doubled, as the result goes into a JavaScript string literal).
     */
    static String splitMboxLines(String tex) {
        StringBuilder result = new StringBuilder();
        String rest = tex;
        int p;
        while ((p = rest.indexOf("mbox{")) != -1) {
            result.append(rest, 0, p).append("mbox{");
            int close = rest.indexOf("}", p + 5);
            if (close < 0) { // unbalanced: keep the rest unchanged
                return result.append(rest.substring(p + 5)).toString();
            }
            result.append(substitute(rest.substring(p + 5, close), "\n",
                    "}\\\\\\\\ \\\\mbox{"));
            rest = rest.substring(close);
        }
        return result.append(rest).toString();
    }

    /**
     * Merges a run of \\mbox{\\verb|c|} (one character each, as Maxima's tex
     * produces for strings) into a single \\text{...}.
     */
    static String mergeVerbChars(String tex) {
        Matcher m = MBOX_VERB.matcher(tex);
        if (!m.find()) {
            return tex;
        }
        StringBuffer sb = new StringBuffer();
        m.appendReplacement(sb, "\\\\\\\\text{$1");
        while (m.find()) {
            m.appendReplacement(sb, "$1");
        }
        m.appendTail(sb);
        return sb.toString() + "}";
    }

    /**
     * Maps a manual URL stored by MoA 3.x (maxima-doc/[en/]<lang>/maxima.html)
     * to the current layout (maxima-doc/<lang>/index.html); null if the URL
     * needs no change.
     */
    static String migratedManualUrl(String url) {
        Matcher m = OLD_MANUAL_URL.matcher(url);
        if (!m.find()) {
            return null;
        }
        return "file:///android_asset/maxima-doc/" + m.group(1) + "/index.html";
    }
}

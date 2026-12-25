package com.k_soft.maxima;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MaximaTextTest {

    @Test
    public void terminateCommandAddsSemicolon() {
        assertEquals("2+2;", MaximaText.terminateCommand("2+2"));
        assertEquals("2+2;", MaximaText.terminateCommand("2+2  \t"));
    }

    @Test
    public void terminateCommandKeepsExistingTerminator() {
        assertEquals("a:1$", MaximaText.terminateCommand("a:1$"));
        assertEquals("f(x);", MaximaText.terminateCommand("f(x);   "));
        assertEquals("42;", MaximaText.terminateCommand("42\n"));
        assertEquals("42;", MaximaText.terminateCommand("42;\n"));
        assertEquals("42$", MaximaText.terminateCommand("42$\n"));
        assertEquals("42;", MaximaText.terminateCommand("42\r\n"));
        assertEquals("42;", MaximaText.terminateCommand("42;\u00A0"));
        assertEquals("", MaximaText.terminateCommand("   \n\t"));
        assertEquals("42\\;;", MaximaText.terminateCommand("42\\;"));
        assertEquals("42\\\\;", MaximaText.terminateCommand("42\\\\;"));
    }

    @Test
    public void splitCommandsSplitsMultipleTopLevelStatements() {
        String drawCmd = "load(draw)$\n"
                + "draw3d(\n"
                + "    enhanced3d = true,\n"
                + "    explicit(sin(sqrt(x^2 + y^2)) / sqrt(x^2 + y^2), x, -10, 10, y, -10, 10)\n"
                + ");";
        assertEquals(
                Arrays.asList(
                        "load(draw)$",
                        "draw3d(\n"
                                + "    enhanced3d = true,\n"
                                + "    explicit(sin(sqrt(x^2 + y^2)) / sqrt(x^2 + y^2), x, -10, 10, y, -10, 10)\n"
                                + ");"),
                MaximaText.splitCommands(drawCmd));
        assertEquals(Arrays.asList("a: 1$", "b: 2;"), MaximaText.splitCommands("a: 1$ b: 2"));
        assertEquals(Arrays.asList("42;"), MaximaText.splitCommands("42;;"));
        assertEquals(Arrays.asList("load(draw)$"), MaximaText.splitCommands("load(draw)$$"));
        assertEquals(Collections.<String>emptyList(), MaximaText.splitCommands("   \n\t  "));
        assertEquals(Collections.<String>emptyList(), MaximaText.splitCommands("/* only comment */"));
        assertEquals(Arrays.asList("42;"), MaximaText.splitCommands("42; /* trailing comment */"));
    }

    @Test
    public void splitCommandsRespectsStringsCommentsEscapesAndLineCommands() {
        assertEquals(
                Arrays.asList("print(\"a; b$ c\");", "42;"),
                MaximaText.splitCommands("print(\"a; b$ c\"); 42;"));
        assertEquals(
                Arrays.asList("/* /* ; */ $ */ a: 1$", "b: 2;"),
                MaximaText.splitCommands("/* /* ; */ $ */ a: 1$ b: 2;"));
        assertEquals(
                Arrays.asList("42\\;;"),
                MaximaText.splitCommands("42\\;"));
        assertEquals(
                Arrays.asList("42\\\\;"),
                MaximaText.splitCommands("42\\\\;"));
        assertEquals(
                Arrays.asList(":lisp (+ 1 2)", "42;"),
                MaximaText.splitCommands(":lisp (+ 1 2)\n42"));
        assertEquals(
                Arrays.asList(":lisp (progn\n  (+ 1 2))", "42;"),
                MaximaText.splitCommands(":lisp (progn\n  (+ 1 2))\n42"));
        assertEquals(
                Arrays.asList("? sin", "42;"),
                MaximaText.splitCommands("? sin\n42;"));
        assertEquals(
                Arrays.asList("for i:1 thru 3 do print(i);", "42;"),
                MaximaText.splitCommands("for i:1 thru 3 do print(i); 42;"));
    }

    @Test
    public void findUnclosedInputErrorDetectsBlockingInputs() {
        assertNull(MaximaText.findUnclosedInputError("42$;"));
        assertNull(MaximaText.findUnclosedInputError("print(\"a\\\"b\");"));
        assertNull(MaximaText.findUnclosedInputError("print(\"a\\\\\");"));
        assertNull(MaximaText.findUnclosedInputError("/* /* nested */ ok */ 42;"));
        assertNull(MaximaText.findUnclosedInputError("/* quote \" ignored */ 42;"));
        assertNull(MaximaText.findUnclosedInputError("\"/* not comment\";"));
        assertNull(MaximaText.findUnclosedInputError("42\\\\"));
        assertEquals("incorrect syntax: unclosed string.",
                MaximaText.findUnclosedInputError("\"hello"));
        assertEquals("incorrect syntax: unclosed string.",
                MaximaText.findUnclosedInputError("\"hello\\"));
        assertEquals("incorrect syntax: unclosed comment.",
                MaximaText.findUnclosedInputError("/* hello"));
        assertEquals("incorrect syntax: unclosed comment.",
                MaximaText.findUnclosedInputError("/* /* nested */"));
        assertEquals("incorrect syntax: unclosed comment.",
                MaximaText.findUnclosedInputError("/*/*/"));
        assertEquals("incorrect syntax: trailing backslash.",
                MaximaText.findUnclosedInputError("42\\   \n"));
    }

    @Test
    public void escapeForJsInputEscapesBackslashesQuotesAndNewlines() {
        assertEquals("a\\\\b<br>\\'c\\'<br>d",
                MaximaText.escapeForJsInput("a\\b\n'c'\r\nd"));
    }

    @Test
    public void extractTrailingPromptMatchesMaximaPromptsOnly() {
        assertEquals("(%i1) ", MaximaText.extractTrailingPrompt("(%i1) "));
        assertEquals("(%i2) ",
                MaximaText.extractTrailingPrompt("incorrect syntax: ;\n;\n^\n(%i2) "));
        assertEquals("(%foo12) ", MaximaText.extractTrailingPrompt("done\n(%foo12) "));
        assertNull(MaximaText.extractTrailingPrompt("(%i2) extra"));
        assertNull(MaximaText.extractTrailingPrompt("(%i2) \n"));
        assertNull(MaximaText.extractTrailingPrompt("(note 1) "));
        assertNull(MaximaText.extractTrailingPrompt("no prompt"));
    }

    @Test
    public void trimTrailingWhitespaceRemovesNewlinesAndNbsp() {
        assertEquals("\"hello", MaximaText.trimTrailingWhitespace("\"hello \r\n\u00A0"));
        assertEquals("", MaximaText.trimTrailingWhitespace("   \n\t"));
    }

    @Test
    public void exampleCommandsTakesInputLinesOnly() {
        String example = "(%i1) expand((x+y)^2);\n"
                + "                          2            2\n"
                + "(%o1)                    y  + 2 x y + x\n"
                + "(%i2) factor(%);\n"
                + "(%o2)                       (y + x)";
        assertArrayEquals(new String[] {"expand((x+y)^2);", "factor(%);"},
                MaximaText.exampleCommands(example));
    }

    @Test
    public void exampleCommandsJoinsContinuationLinesAndKeepsDollar() {
        String example = "(%i1) a: [1,\n2, 3]$\n(%i2) length(a);\n(%o2) 3";
        assertArrayEquals(new String[] {"a: [1, 2, 3]$", "length(a);"},
                MaximaText.exampleCommands(example));
    }

    @Test
    public void exampleCommandsWithoutInputLines() {
        assertArrayEquals(new String[0], MaximaText.exampleCommands("(%o1) 42"));
    }

    @Test
    public void escapeQuotesForJavaScript() {
        assertEquals("diff(f(x),x,1) \\' and \\'", MaximaText.escapeQuotes("diff(f(x),x,1) ' and '"));
    }

    @Test
    public void substituteReplacesAllOccurrences() {
        assertEquals("a<br>b<br><br>c", MaximaText.substitute("a\nb\n\nc", "\n", "<br>"));
        assertEquals("unchanged", MaximaText.substitute("unchanged", "\n", "<br>"));
    }

    @Test
    public void substituteHandlesLongOutput() {
        // The previous recursive implementation used one stack frame per match.
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 200000; i++) {
            sb.append("x\n");
        }
        String result = MaximaText.substitute(sb.toString(), "\n", "<br>");
        assertEquals(200000 * "x<br>".length(), result.length());
    }

    @Test
    public void splitMboxLinesBreaksMultiLineBoxes() {
        // The inserted break has its backslashes doubled: the TeX is then put
        // into a JavaScript string literal.
        assertEquals("\\mbox{ab}\\\\\\\\ \\\\mbox{cd} + x",
                MaximaText.splitMboxLines("\\mbox{ab\ncd} + x"));
        assertEquals("x^2", MaximaText.splitMboxLines("x^2"));
    }

    @Test
    public void splitMboxLinesToleratesUnclosedBox() {
        assertEquals("\\mbox{ab\ncd", MaximaText.splitMboxLines("\\mbox{ab\ncd"));
    }

    @Test
    public void mergeVerbCharsJoinsSingleCharacters() {
        // As it arrives from Maxima's tex for a string, backslashes doubled.
        String tex = "\\\\mbox{\\\\verb|a|}\\\\mbox{\\\\verb|b|}\\\\mbox{\\\\verb|c|}";
        assertEquals("\\\\text{abc}", MaximaText.mergeVerbChars(tex));
        assertEquals("x+1", MaximaText.mergeVerbChars("x+1"));
    }

    @Test
    public void migratedManualUrlMapsMoA3Layout() {
        String base = "file:///android_asset/maxima-doc/";
        assertEquals(base + "en/index.html", MaximaText.migratedManualUrl(base + "en/maxima.html"));
        assertEquals(base + "de/index.html", MaximaText.migratedManualUrl(base + "en/de/maxima.html"));
        assertEquals(base + "pt_BR/index.html", MaximaText.migratedManualUrl(base + "en/pt_BR/maxima.html"));
        assertEquals(base + "ja/index.html", MaximaText.migratedManualUrl(base + "ja/maxima.html"));
    }

    @Test
    public void migratedManualUrlLeavesCurrentUrlsAlone() {
        assertNull(MaximaText.migratedManualUrl("file:///android_asset/maxima-doc/es/index.html"));
        assertNull(MaximaText.migratedManualUrl("file:///android_asset/maxima-doc/en/Integration.html"));
    }
}

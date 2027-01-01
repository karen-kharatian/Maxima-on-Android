package com.k_soft.maxima;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MaximaCompletionTokenizerTest {
    private final MaximaCompletionTokenizer tokenizer = new MaximaCompletionTokenizer();

    @Test
    public void tokenStartsAfterDelimiter() {
        String text = "integrate(sin";
        assertEquals("integrate(".length(), tokenizer.findTokenStart(text, text.length()));
    }

    @Test
    public void tokenStartSkipsLeadingBlanks() {
        String text = "x+  fac";
        assertEquals("x+  ".length(), tokenizer.findTokenStart(text, text.length()));
    }

    @Test
    public void tokenStartAtBeginningOfInput() {
        assertEquals(0, tokenizer.findTokenStart("expand", 6));
    }

    @Test
    public void tokenEndsAtDelimiter() {
        assertEquals(3, tokenizer.findTokenEnd("sin+cos", 0));
        assertEquals(6, tokenizer.findTokenEnd("factor", 0));
    }

    @Test
    public void tokenEndsAtOpeningParenthesis() {
        // '(' is the first character of the delimiter list.
        assertEquals(3, tokenizer.findTokenEnd("sin(x)", 0));
    }

    @Test
    public void tokenStartsAfterSpace() {
        String text = "for i:1 th";
        assertEquals("for i:1 ".length(), tokenizer.findTokenStart(text, text.length()));
    }

    @Test
    public void tokenEndsAtSpace() {
        String text = "for i:1 thru 10 do";
        assertEquals("for i:1 thru".length(), tokenizer.findTokenEnd(text, "for i:1 ".length()));
    }

    @Test
    public void tokenStartsAfterLineBreak() {
        String text = "a: 1\nexp";
        assertEquals("a: 1\n".length(), tokenizer.findTokenStart(text, text.length()));
        String crlfText = "a: 1\r\nexp";
        assertEquals("a: 1\r\n".length(), tokenizer.findTokenStart(crlfText, crlfText.length()));
    }

    @Test
    public void tokenEndsAtLineBreak() {
        assertEquals(3, tokenizer.findTokenEnd("sin\ncos", 0));
        assertEquals(3, tokenizer.findTokenEnd("sin\r\ncos", 0));
    }

    @Test
    public void tokenStartsAfterTab() {
        String text = "a: 1;\tfac";
        assertEquals("a: 1;\t".length(), tokenizer.findTokenStart(text, text.length()));
    }

    @Test
    public void terminateTokenAddsNothing() {
        assertEquals("expand", tokenizer.terminateToken("expand").toString());
    }
}

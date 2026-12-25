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
    public void terminateTokenAddsNothing() {
        assertEquals("expand", tokenizer.terminateToken("expand").toString());
    }
}

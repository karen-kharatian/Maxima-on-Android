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

import android.widget.MultiAutoCompleteTextView;

/**
 * Created by yasube on 2017/03/08.
 */

public class MaximaCompletionTokenizer implements MultiAutoCompleteTextView.Tokenizer {
    // Include space, tab, and line breaks as delimiters so autocompletion triggers on keywords
    // after spaces (e.g. "thru" and "do" in "for i:1 thru 10 do ...") and on new lines in
    // multi-line command input.
    String delimiter = "()[],.;:+*/-=<>`!#$%&'^ \n\r\t";
    public int findTokenStart(CharSequence text, int cursor) {
        int i = cursor;
        while (i > 0 && delimiter.indexOf(text.charAt(i - 1))== -1) {
            i--;
        }
        return i;
    }
    public int findTokenEnd(CharSequence text, int cursor) {
        int i = cursor;
        int len = text.length();
        while (i < len) {
            if (delimiter.indexOf(text.charAt(i)) >= 0) {
                return i;
            } else {
                i++;
            }
        }
        return len;
    }
    public CharSequence terminateToken(CharSequence text) {
        return text;
    }
}

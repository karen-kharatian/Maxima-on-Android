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

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.io.IOException;
import java.io.OutputStream;
import android.os.Build;

public class InteractiveProcess {
	StringBuilder sb = new StringBuilder(); // output buffer
	ProcessBuilder builder = null;
	volatile Process process;
	volatile InputStream is;
	volatile Reader reader;
	volatile OutputStream os;
	private volatile boolean eof = false;
	private volatile boolean destroyed = false;

	public void execCommand(List<String> commandList) throws IOException,
			Exception {
		execCommand(commandList, Collections.<String, String>emptyMap(), null);
	}

	public void execCommand(List<String> commandList, Map<String, String> env,
			File directory) throws IOException, Exception {
		builder = new ProcessBuilder(commandList);
		if (directory != null) {
			builder.directory(directory);
		}
		builder.environment().putAll(env);
		// Maxima reports e.g. syntax errors on stderr; show them like other output.
		builder.redirectErrorStream(true);
		// process starts
		process = builder.start();
		if (destroyed) {
			eof = true;
			destroyForcibly();
			return;
		}
		is = process.getInputStream();
		if (destroyed) {
			eof = true;
			destroyForcibly();
			return;
		}
		// Decode Maxima output incrementally as UTF-8 so multi-byte characters are not corrupted.
		reader = new InputStreamReader(is, StandardCharsets.UTF_8);
		try {
			while (true) {
				int c = reader.read();
				if (c == -1) {
					eof = true;
					closeStreams();
					break;
				}
				if (c == 0x04) {
					break;
				}
				this.sb.append((char) c);
			}
		} catch (IOException e) {
			if (destroyed) {
				eof = true;
				return;
			}
			throw e;
		}
	}

	public void maximaCmd(String mcmd) throws IOException, Exception {
		if (destroyed || process == null || is == null || reader == null) {
			return;
		}
		try {
			if (!mcmd.equals("")) {
				// obtain process standard output stream
				os = process.getOutputStream();
				os.write(mcmd.getBytes(StandardCharsets.UTF_8));
				os.flush();
			}
			while (true) {
				int c = reader.read();
				if (c == 0x04) {
					/* 0x04 is the prompt indicator */
					break;
				} else if (c == -1) {
					eof = true;
					closeStreams();
					break;
				} else if (c == 0x5c) { // 0x5c needs to be escaped by 0x5c, the
										// backslash.
					this.sb.append((char) c);
					this.sb.append((char) c);
				} else if (c == 0x27) { // 0x27 needs to be escaped as it is q
										// single quote.
					this.sb.append((char) 0x5c);
					this.sb.append((char) c);
				} else {
					this.sb.append((char) c);
				}
			}
		} catch (IOException e) {
			if (destroyed) {
				eof = true;
				return;
			}
			throw e;
		}
	}

	public String getProcessResult() {
		return (new String(this.sb));
	}

	/** Returns true after the process closed its output stream (EOF). */
	public boolean isEof() {
		return eof;
	}

	public void clearStringBuilder() {
		this.sb.delete(0, this.sb.length());
	}

	/** Forcefully terminates the process and closes pipes so blocking I/O unblocks immediately. */
	public void destroyForcibly() {
		destroyed = true;
		Process p = process;
		if (p != null) {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				p.destroyForcibly();
			} else {
				p.destroy();
			}
		}
		// Close the raw streams directly (not reader) to avoid blocking on InputStreamReader's lock
		// while reader.read() is waiting for pipe input; closing is also releases inherited descriptors.
		closeStreams();
	}

	private void closeStreams() {
		InputStream in = is;
		if (in != null) {
			try {
				in.close();
			} catch (IOException ignored) {
			}
		}
		OutputStream out = os;
		if (out != null) {
			try {
				out.close();
			} catch (IOException ignored) {
			}
		}
	}
}
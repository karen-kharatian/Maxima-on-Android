/*
    Copyright (C) 2012-2019 Yasuaki Honda (yasuaki.honda@gmail.com)
	Copyright (C) 2026 Karen Kharatian (https://github.com/karen-kharatian)

    This file is part of MaximaOnAndroid.
    Originally developed by Yasuaki Honda.
	This fork is maintained and further developed by Karen Kharatian.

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
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.io.IOException;
import java.io.OutputStream;
import android.os.Build;

public class CommandExec {
	StringBuilder sb = new StringBuilder(); // output buffer
	ProcessBuilder builder = null;
	Process process;
	InputStream is;
	OutputStream os;

	public void execCommand(List<String> commandList) throws IOException,
			Exception {
		execCommand(commandList, Collections.<String, String>emptyMap(), null);
	}

	public void execCommand(List<String> commandList, Map<String, String> env)
			throws IOException, Exception {
		execCommand(commandList, env, null);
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
		is = process.getInputStream();
		while (true) {
			int c = is.read();
			if (c == -1) {
				is.close();
				break;
			}
			if (c == 0x04) {
				break;
			}
			this.sb.append((char) c);
		}
	}

	public void maximaCmd(String mcmd) throws IOException, Exception {
		if (process == null || is == null) {
			return;
		}
		if (!mcmd.equals("")) {
			// obtain process standard output stream
			os = process.getOutputStream();
			os.write(mcmd.getBytes("UTF-8"));
			os.flush();
		}
		while (true) {
			int c = is.read();
			if (c == 0x04) {
				/* 0x04 is the prompt indicator */
				/*
				 * if (is.available()==0) { break; }
				 */
				break;
			} else if (c == -1) {
				is.close();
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
	}

	public String getProcessResult() {
		return (new String(this.sb));
	}

	public void clearStringBuilder() {
		this.sb.delete(0, this.sb.length());
	}

	/** Stops the process (if it was started). */
	public void destroy() {
		if (process != null) {
			process.destroy();
		}
	}

	/** Forcefully terminates the process so any blocking I/O unblocks immediately. */
	public void destroyForcibly() {
		if (process != null) {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				process.destroyForcibly();
			} else {
				process.destroy();
			}
		}
	}
}
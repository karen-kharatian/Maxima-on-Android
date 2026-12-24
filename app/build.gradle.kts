/*
    Copyright (C) 2026 Karen Kharatian (https://github.com/karen-kharatian)

    This file is part of MaximaOnAndroid.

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

import com.android.build.api.variant.DeviceTestBuilder
import java.io.FileInputStream
import java.net.URI
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipInputStream

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.k_soft.maxima"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.k_soft.maxima"
        minSdk = 24
        targetSdk = 37
        versionCode = 8
        versionName = "5.50.0-10"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Omit Git/VCS metadata (META-INF/version-control-info.textproto) from release builds.
            vcsInfo {
                include = false
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.txt",
            )
        }
    }

    packaging {
        resources {
            excludes += setOf(
                // Coroutine debugger metadata pulled in transitively by AndroidX; unused at runtime.
                "DebugProbesKt.bin",
                // Only needed by kotlin-reflect; the app is pure Java (remove this line if Kotlin reflection is added).
                "kotlin/**",
                // Build-time version markers for AndroidX and kotlinx.coroutines; unused at runtime.
                "META-INF/*.version",
            )
            // Note: META-INF/**/LICENSE.txt files are intentionally kept to comply with Apache 2.0.
        }
        jniLibs {
            // The lib*.so files are executables (maxima, gnuplot, qepcad) that are run
            // from nativeLibraryDir, so they must be extracted at install time and left as-is.
            useLegacyPackaging = true
            keepDebugSymbols += "**/*.so"
        }
    }

    lint {
        // The build (lintDebug, check) fails on any lint error.
        abortOnError = true
    }

    buildFeatures {
        // Generate BuildConfig so BuildConfig.VERSION_NAME stays in sync with defaultConfig.versionName.
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core)
    testImplementation(libs.junit)
}

// ---------------------------------------------------------------------------
// Native binaries (maxima, gnuplot, qepcad) and their data files are built by
// https://github.com/karen-kharatian/Maxima-on-Android-native from pinned
// upstream sources and shipped as one archive, moa-native.zip. Each variant
// gets them as generated jniLibs/assets.
// ---------------------------------------------------------------------------
abstract class PrepareNativeBundle : DefaultTask() {
    /** A local moa-native.zip (from -Pmoa.nativeDir); otherwise the release is downloaded. */
    @get:Optional
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val localBundle: RegularFileProperty

    @get:Input
    abstract val url: Property<String>

    @get:Input
    abstract val sha256: Property<String>

    @get:Internal
    abstract val cacheDir: DirectoryProperty

    @get:OutputDirectory
    abstract val jniLibsDir: DirectoryProperty

    @get:OutputDirectory
    abstract val assetsDir: DirectoryProperty

    @TaskAction
    fun prepare() {
        val bundle = if (localBundle.isPresent) localBundle.get().asFile else download()
        extract(bundle, "jniLibs/", jniLibsDir.get().asFile)
        extract(bundle, "assets/", assetsDir.get().asFile)
    }

    private fun download(): File {
        val expected = sha256.get().trim().lowercase()
        if (expected.isEmpty()) {
            throw GradleException(
                "nativeSha256 is empty for ${url.get()}; " +
                    "set it from the Maxima-on-Android-native release or build with -Pmoa.nativeDir=<dir>"
            )
        }
        val cached = File(cacheDir.get().asFile, "$expected.zip")
        if (cached.isFile && sha256Of(cached) == expected) {
            return cached
        }
        cached.parentFile.mkdirs()
        val part = File("${cached.path}.part")
        logger.lifecycle("Downloading ${url.get()}")
        URI.create(url.get()).toURL().openStream().use { input ->
            part.outputStream().use { output -> input.copyTo(output) }
        }
        val actual = sha256Of(part)
        if (actual != expected) {
            part.delete()
            throw GradleException("Checksum mismatch for ${url.get()}: expected $expected, got $actual")
        }
        if (!part.renameTo(cached)) {
            throw GradleException("Cannot move $part to $cached")
        }
        return cached
    }

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1 shl 16)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return HexFormat.of().formatHex(md.digest())
    }

    /** Unpacks the entries under prefix into dest (replacing its contents). */
    private fun extract(zip: File, prefix: String, dest: File) {
        dest.deleteRecursively()
        dest.mkdirs()
        val root = dest.canonicalPath + File.separator
        ZipInputStream(FileInputStream(zip)).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                if (entry.isDirectory || !entry.name.startsWith(prefix)) continue
                val out = File(dest, entry.name.substring(prefix.length))
                if (!out.canonicalPath.startsWith(root)) {
                    throw GradleException("Bad entry in $zip: ${entry.name}")
                }
                out.parentFile.mkdirs()
                out.outputStream().use { zin.copyTo(it) }
            }
        }
    }
}

val nativeRepo = "karen-kharatian/Maxima-on-Android-native"
val nativeTag = "r4"
val nativeSha256 = "b62ff2f607043f219436a3eddc3e0c7540d379706189aacda8849aac1c5ff6e6"
val nativeDir = providers.gradleProperty("moa.nativeDir")

androidComponents {
    // Disable the androidTest component across all variants so instrumented tests
    // are excluded from Gradle configuration and build tasks.
    beforeVariants(selector().all()) { variantBuilder ->
        variantBuilder.deviceTests[DeviceTestBuilder.ANDROID_TEST_TYPE]?.enable = false
    }
    onVariants(selector().all()) { variant ->
        val variantName = variant.name.replaceFirstChar { it.uppercaseChar() }
        val task = tasks.register<PrepareNativeBundle>("prepare${variantName}NativeBundle") {
            if (nativeDir.isPresent) {
                localBundle.set(rootProject.layout.projectDirectory.file("${nativeDir.get()}/moa-native.zip"))
            }
            url.set(
                "https://github.com/$nativeRepo/releases/download/$nativeTag/moa-native.zip"
            )
            sha256.set(nativeSha256)
            cacheDir.set(File(gradle.gradleUserHomeDir, "caches/moa-native"))
        }
        variant.sources.jniLibs?.addGeneratedSourceDirectory(task, PrepareNativeBundle::jniLibsDir)
        variant.sources.assets?.addGeneratedSourceDirectory(task, PrepareNativeBundle::assetsDir)
    }
}
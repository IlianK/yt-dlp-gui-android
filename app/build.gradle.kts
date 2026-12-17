import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile as CZipFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing comes from keystore.properties (not committed); without it, release builds stay unsigned.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "io.github.iliank.ytdlpgui"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.iliank.ytdlpgui"
        minSdk = 24
        targetSdk = 35
        versionCode = 4
        versionName = "0.1.0"
        // The bundled Python and ffmpeg are per-ABI native code; current phones are all arm64.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 keeps the APK small (Material icons alone are several MB); rules for the yt-dlp bridge are in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // youtubedl-android runs Python and ffmpeg straight from the native library folder.
    packaging { jniLibs { useLegacyPackaging = true } }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("roborazzi.test.record", "true")
                it.maxHeapSize = "3g"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin { jvmToolchain(17) }

/**
 * youtubedl-android ships ffmpeg and Python as zip archives (libffmpeg.zip.so, libpython.zip.so) that it
 * unpacks on first start. The ffmpeg one is a general-purpose build: half of it is libraries nothing ever
 * loads. This copies both archives without those parts and packages the copies in their place.
 *
 * What ffmpeg keeps is worked out, not listed: the ELF dependencies (DT_NEEDED) of ffmpeg, ffprobe, Python
 * and every library they pull in, resolved in the order the library sets LD_LIBRARY_PATH (Python's
 * usr/lib first, then ffmpeg's). Python only loses build leftovers and test modules.
 */
abstract class SlimNativeArchives : DefaultTask() {
    @get:InputFiles abstract val aars: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    private val abi = "arm64-v8a"

    // Never loaded on the phone: a static library from the JS runtime's build, headers, docs, and
    // Python's test suite, 2to3, IDLE and Tk.
    private val pythonDrop = listOf(
        "usr/lib/quickjs/", "usr/include/", "usr/share/doc/", "usr/share/man/", "usr/lib/pkgconfig/",
        "usr/lib/python3.12/test/", "usr/lib/python3.12/lib2to3/", "usr/lib/python3.12/idlelib/",
        "usr/lib/python3.12/tkinter/", "usr/lib/python3.12/turtledemo/", "usr/lib/python3.12/ensurepip/",
    )

    private fun pythonKeeps(name: String): Boolean {
        if (pythonDrop.any { name.startsWith(it) }) return false
        if (name.endsWith(".a")) return false
        val base = name.substringAfterLast('/')
        return !(name.startsWith("usr/lib/python3.12/lib-dynload/") &&
            (base.startsWith("_test") || base.startsWith("xxlimited") || base.startsWith("_xxtest") || base.startsWith("_ctypes_test")))
    }

    /** DT_NEEDED entries of a 64-bit little-endian ELF file; empty for anything else. */
    private fun needed(b: ByteArray): List<String> {
        if (b.size < 64 || b[0] != 0x7f.toByte() || b[1] != 'E'.code.toByte() || b[4] != 2.toByte() || b[5] != 1.toByte()) return emptyList()
        val buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val shoff = buf.getLong(0x28).toInt()
        val shentsize = buf.getShort(0x3A).toInt()
        val shnum = buf.getShort(0x3C).toInt()
        for (i in 0 until shnum) {
            val sh = shoff + i * shentsize
            if (buf.getInt(sh + 4) != 6) continue // SHT_DYNAMIC
            val off = buf.getLong(sh + 0x18).toInt()
            val size = buf.getLong(sh + 0x20).toInt()
            val strtab = buf.getLong(shoff + buf.getInt(sh + 0x28) * shentsize + 0x18).toInt()
            val out = mutableListOf<String>()
            var p = off
            while (p + 16 <= off + size) {
                val tag = buf.getLong(p)
                if (tag == 0L) break
                if (tag == 1L) { // DT_NEEDED
                    var e = strtab + buf.getLong(p + 8).toInt()
                    val s = e
                    while (b[e] != 0.toByte()) e++
                    out += String(b, s, e - s)
                }
                p += 16
            }
            return out
        }
        return emptyList()
    }

    @TaskAction
    fun run() {
        val work = temporaryDir.apply { deleteRecursively(); mkdirs() }
        val jni = mutableMapOf<String, File>()
        aars.files.forEach { aar ->
            ZipFile(aar).use { z ->
                z.entries().asSequence().filter { it.name.startsWith("jni/$abi/") && !it.isDirectory }.forEach { e ->
                    val f = File(work, e.name.substringAfterLast('/'))
                    z.getInputStream(e).use { input -> f.outputStream().use { input.copyTo(it) } }
                    jni[f.name] = f
                }
            }
        }
        val names = listOf("libpython.zip.so", "libffmpeg.zip.so", "libffmpeg.so", "libffprobe.so", "libpython.so", "libqjs.so")
        names.forEach { require(it in jni) { "youtubedl-android no longer ships $it for $abi; update SlimNativeArchives" } }

        @Suppress("DEPRECATION") val python = CZipFile(jni.getValue("libpython.zip.so"))
        @Suppress("DEPRECATION") val ffmpeg = CZipFile(jni.getValue("libffmpeg.zip.so"))
        try {
            val archives = listOf(python, ffmpeg) // LD_LIBRARY_PATH order
            fun bytes(z: CZipFile, e: ZipArchiveEntry) = z.getInputStream(e).use { it.readBytes() }
            // soname → (archive, entry) for files directly in usr/lib, first archive wins like the loader.
            val index = linkedMapOf<String, Pair<CZipFile, ZipArchiveEntry>>()
            archives.forEach { z ->
                z.entries.asSequence().filter { it.name.startsWith("usr/lib/") && it.name.count { c -> c == '/' } == 2 && !it.isDirectory }
                    .forEach { index.putIfAbsent(it.name.removePrefix("usr/lib/"), z to it) }
            }
            val keep = mutableMapOf(python to mutableSetOf<String>(), ffmpeg to mutableSetOf())
            val queue = ArrayDeque<ByteArray>()
            fun require(soname: String) {
                var (z, e) = index[soname] ?: return // system library (libc, libm, libandroid…)
                var hops = 0
                while (e.isUnixSymlink && hops++ < 8) {
                    keep.getValue(z) += e.name
                    val target = "usr/lib/" + bytes(z, e).decodeToString().substringAfterLast('/')
                    e = z.getEntry(target) ?: error("${e.name} points at missing $target")
                }
                if (keep.getValue(z).add(e.name)) queue += bytes(z, e)
            }
            listOf("libffmpeg.so", "libffprobe.so", "libpython.so", "libqjs.so").forEach { queue += jni.getValue(it).readBytes() }
            // Python's own extension modules load libraries too (ssl, sqlite, lzma…).
            python.entries.asSequence().filter { !it.isDirectory && !it.isUnixSymlink && pythonKeeps(it.name) && it.name.contains(".so") }
                .forEach { queue += bytes(python, it) }
            while (queue.isNotEmpty()) needed(queue.removeFirst()).forEach(::require)

            val out = outputDir.get().asFile.resolve(abi).apply { deleteRecursively(); mkdirs() }
            fun write(z: CZipFile, name: String, keeps: (ZipArchiveEntry) -> Boolean) {
                ZipArchiveOutputStream(File(out, name)).use { o ->
                    z.entriesInPhysicalOrder.asSequence().filter(keeps).forEach { e -> o.addRawArchiveEntry(e, z.getRawInputStream(e)) }
                }
            }
            write(python, "libpython.zip.so") { it.isDirectory || pythonKeeps(it.name) }
            val ffKeep = keep.getValue(ffmpeg)
            write(ffmpeg, "libffmpeg.zip.so") { it.isDirectory || it.name in ffKeep }
            logger.lifecycle(
                "SlimNativeArchives: ffmpeg %.1f → %.1f MB, python %.1f → %.1f MB".format(
                    jni.getValue("libffmpeg.zip.so").length() / 1048576.0, File(out, "libffmpeg.zip.so").length() / 1048576.0,
                    jni.getValue("libpython.zip.so").length() / 1048576.0, File(out, "libpython.zip.so").length() / 1048576.0,
                ),
            )
        } finally {
            python.close(); ffmpeg.close()
        }
    }
}

val slimNativeArchives = tasks.register<SlimNativeArchives>("slimNativeArchives") {
    aars.from(
        configurations.detachedConfiguration(
            dependencies.create("${libs.youtubedl.library.get()}@aar"),
            dependencies.create("${libs.youtubedl.ffmpeg.get()}@aar"),
        ).apply { isTransitive = false },
    )
    outputDir.set(layout.buildDirectory.dir("generated/slimNatives"))
}

// The slimmed copies share their path with the library's originals. AGP packages the app module's file and
// says so with a "2 files found for path" warning; check the slimNativeArchives sizes if that ever changes.
androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(slimNativeArchives, SlimNativeArchives::outputDir)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

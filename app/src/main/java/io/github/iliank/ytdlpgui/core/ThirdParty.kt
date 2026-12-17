// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui.core

/**
 * The open-source software inside the APK, shown under Settings → About → Open-source licenses.
 *
 * The engine binaries (Python, ffmpeg and the libraries they load) are Termux builds that youtubedl-android
 * repackages; the licenses below follow each upstream project. When youtubedl-android is updated, check the
 * libraries `slimNativeArchives` keeps (app/build/generated/slimNatives) against this list.
 */
data class License(val id: String, val name: String, val bundled: Boolean) {
    /** Full text inside the APK (assets/licenses/), or the canonical text on spdx.org. */
    val asset get() = if (bundled) "licenses/$id.txt" else null
    val url get() = "https://spdx.org/licenses/$id.html"
}

object Licenses {
    // Kept inside the object: a top-level helper would initialise THIRD_PARTY (same file class) while these are still null.
    private fun lic(id: String, name: String = id, bundled: Boolean = true) = License(id, name, bundled)

    val GPL3 = lic("GPL-3.0", "GPL-3.0")
    val GPL2 = lic("GPL-2.0", "GPL-2.0")
    val LGPL21 = lic("LGPL-2.1", "LGPL-2.1")
    val LGPL3 = lic("LGPL-3.0", "LGPL-3.0")
    val MPL2 = lic("MPL-2.0")
    val APACHE2 = lic("Apache-2.0")
    val PSF = lic("PSF-2.0", "Python Software Foundation License")
    val OFL = lic("OFL-1.1", "SIL Open Font License 1.1")
    val MIT = lic("MIT")
    val BSD2 = lic("BSD-2-Clause")
    val BSD3 = lic("BSD-3-Clause")
    val ISC = lic("ISC")
    val ZERO_BSD = lic("0BSD")
    val ZLIB = lic("Zlib")
    val UNLICENSE = lic("Unlicense")
    val LIBPNG = lic("libpng-2.0", "libpng License", bundled = false)
    val FTL = lic("FTL", "FreeType License", bundled = false)
    val BZIP2 = lic("bzip2-1.0.6", "bzip2 License", bundled = false)
    val BSD3_CLEAR = lic("BSD-3-Clause-Clear", bundled = false)
    val BSD2_PATENT = lic("BSD-2-Clause-Patent", bundled = false)
    val WTFPL = lic("WTFPL", bundled = false)
    val LLVM_EXCEPTION = lic("LLVM-exception", "LLVM Exception", bundled = false)

    val ALL = listOf(
        GPL3, GPL2, LGPL21, LGPL3, MPL2, APACHE2, PSF, OFL, MIT, BSD2, BSD3, ISC, ZERO_BSD, ZLIB, UNLICENSE,
        LIBPNG, FTL, BZIP2, BSD3_CLEAR, BSD2_PATENT, WTFPL, LLVM_EXCEPTION,
    )
}

/** [terms] says how the licenses combine, e.g. "GPL-3.0-or-later"; [licenses] are the texts to show. */
data class Component(val name: String, val role: String, val terms: String, val licenses: List<License>, val source: String)

data class ComponentGroup(val title: String, val note: String, val items: List<Component>)

private fun c(name: String, role: String, terms: String, source: String, vararg l: License) = Component(name, role, terms, l.toList(), source)

private const val TERMUX = "https://github.com/termux/termux-packages"

val THIRD_PARTY: List<ComponentGroup> = with(Licenses) {
    listOf(
        ComponentGroup(
            "Download engine",
            "yt-dlp, Python and QuickJS come from youtubedl-android, which repackages Termux builds. Their build recipes " +
                "and sources: $TERMUX.",
            listOf(
                c("yt-dlp", "the downloader itself", "Unlicense", "https://github.com/yt-dlp/yt-dlp", UNLICENSE),
                c("youtubedl-android", "runs yt-dlp, Python and ffmpeg on Android", "GPL-3.0", "https://github.com/JunkFood02/youtubedl-android", GPL3),
                c("Python 3.12", "runs yt-dlp", "PSF-2.0", "https://www.python.org", PSF),
                c("QuickJS", "JavaScript engine yt-dlp uses for YouTube", "MIT", "https://bellard.org/quickjs/", MIT),
                c("PyCryptodome (pycryptodomex)", "decryption for some sites", "BSD-2-Clause, partly public domain", "https://www.pycryptodome.org", BSD2),
                c("Mutagen", "writes tags and cover art", "GPL-2.0-or-later", "https://github.com/quodlibet/mutagen", GPL2),
                c("OpenSSL", "secure connections", "Apache-2.0", "https://www.openssl.org", APACHE2),
                c("SQLite", "database module in Python", "public domain", "https://www.sqlite.org"),
                c("zlib", "compression", "Zlib", "https://www.zlib.net", ZLIB),
                c("bzip2", "compression", "bzip2-1.0.6", "https://sourceware.org/bzip2/", BZIP2),
                c("XZ Utils (liblzma)", "compression", "0BSD", "https://tukaani.org/xz/", ZERO_BSD),
                c("Expat", "XML parsing", "MIT", "https://libexpat.github.io", MIT),
                c("libffi", "Python's C bridge", "MIT", "https://sourceware.org/libffi/", MIT),
                c("ncurses", "terminal library Python links", "MIT-style (X11)", "https://invisible-island.net/ncurses/", MIT),
                c("GNU Readline", "line editing Python links", "GPL-3.0-or-later", "https://tiswww.case.edu/php/chet/readline/rltop.html", GPL3),
                c("GNU dbm", "key-value store Python links", "GPL-3.0-or-later", "https://www.gnu.org.ua/software/gdbm/", GPL3),
                c("libcrypt", "password hashing Python links", "BSD-2-Clause", "$TERMUX/tree/master/packages/libcrypt", BSD2),
                c("LLVM libc++", "C++ runtime", "Apache-2.0 WITH LLVM-exception", "https://libcxx.llvm.org", APACHE2, LLVM_EXCEPTION),
                c("Termux libandroid-support", "Android compatibility shims", "Apache-2.0 and MIT", "https://github.com/termux/libandroid-support", APACHE2, MIT),
                c("Termux libandroid-posix-semaphore", "Android compatibility shim", "MIT", "$TERMUX/tree/master/packages/libandroid-posix-semaphore", MIT),
            ),
        ),
        ComponentGroup(
            "ffmpeg",
            "ffmpeg 7.1 as built by Termux with --enable-gpl --enable-version3, so the build as a whole is under the " +
                "GPL-3.0-or-later. The libraries it loads keep their own licenses. Build recipes and sources: $TERMUX.",
            listOf(
                c("FFmpeg", "merging, converting, embedding", "GPL-3.0-or-later (this build)", "https://ffmpeg.org", GPL3),
                c("x264", "H.264 encoder", "GPL-2.0-or-later", "https://www.videolan.org/developers/x264.html", GPL2),
                c("x265", "H.265 encoder", "GPL-2.0-or-later", "https://www.x265.org", GPL2),
                c("Xvid", "MPEG-4 encoder", "GPL-2.0-or-later", "https://www.xvid.com", GPL2),
                c("FFTW", "fast Fourier transforms", "GPL-2.0-or-later", "http://www.fftw.org", GPL2),
                c("Rubber Band", "time stretching", "GPL-2.0-or-later", "https://breakfastquay.com/rubberband/", GPL2),
                c("vid.stab", "video stabilization", "GPL-2.0-or-later", "https://github.com/georgmartius/vid.stab", GPL2),
                c("FreeType", "font rendering", "FTL or GPL-2.0-or-later", "https://freetype.org", FTL, GPL2),
                c("GLib", "utility library", "LGPL-2.1-or-later", "https://gitlab.gnome.org/GNOME/glib", LGPL21),
                c("GnuTLS", "secure connections", "LGPL-2.1-or-later", "https://www.gnutls.org", LGPL21),
                c("Nettle", "cryptography", "LGPL-3.0-or-later or GPL-2.0-or-later", "https://www.lysator.liu.se/~nisse/nettle/", LGPL3, GPL3, GPL2),
                c("GMP", "arbitrary precision arithmetic", "LGPL-3.0-or-later or GPL-2.0-or-later", "https://gmplib.org", LGPL3, GPL3, GPL2),
                c("libidn2", "internationalized domain names", "LGPL-3.0-or-later or GPL-2.0-or-later", "https://www.gnu.org/software/libidn/#libidn2", LGPL3, GPL3, GPL2),
                c("libunistring", "Unicode strings", "LGPL-3.0-or-later or GPL-2.0-or-later", "https://www.gnu.org/software/libunistring/", LGPL3, GPL3, GPL2),
                c("GNU libiconv", "character set conversion", "LGPL-2.1-or-later", "https://www.gnu.org/software/libiconv/", LGPL21),
                c("libbluray", "Blu-ray reading", "LGPL-2.1-or-later", "https://code.videolan.org/videolan/libbluray", LGPL21),
                c("libudfread", "UDF reading", "LGPL-2.1-or-later", "https://code.videolan.org/videolan/libudfread", LGPL21),
                c("FriBidi", "bidirectional text", "LGPL-2.1-or-later", "https://github.com/fribidi/fribidi", LGPL21),
                c("Graphite", "font shaping", "LGPL-2.1-or-later, MPL-2.0 or GPL-2.0-or-later", "https://github.com/silnrsi/graphite", LGPL21, MPL2, GPL2),
                c("Game Music Emu", "game music formats", "LGPL-2.1-or-later", "https://github.com/libgme/game-music-emu", LGPL21),
                c("LAME", "MP3 encoder", "LGPL-2.0-or-later", "https://lame.sourceforge.io", LGPL21),
                c("mpg123", "MP3 decoder", "LGPL-2.1", "https://mpg123.org", LGPL21),
                c("SoX Resampler", "audio resampling", "LGPL-2.1-or-later", "https://sourceforge.net/projects/soxr/", LGPL21),
                c("libssh", "SSH connections", "LGPL-2.1", "https://www.libssh.org", LGPL21),
                c("SRT", "SRT streaming", "MPL-2.0", "https://github.com/Haivision/srt", MPL2),
                c("ZeroMQ", "messaging", "MPL-2.0", "https://zeromq.org", MPL2),
                c("OpenCORE AMR", "AMR audio", "Apache-2.0", "https://sourceforge.net/projects/opencore-amr/", APACHE2),
                c("VisualOn AMR-WB encoder", "AMR-WB audio", "Apache-2.0", "https://sourceforge.net/projects/opencore-amr/", APACHE2),
                c("libaom", "AV1 codec", "BSD-2-Clause", "https://aomedia.googlesource.com/aom/", BSD2),
                c("dav1d", "AV1 decoder", "BSD-2-Clause", "https://code.videolan.org/videolan/dav1d", BSD2),
                c("rav1e", "AV1 encoder", "BSD-2-Clause", "https://github.com/xiph/rav1e", BSD2),
                c("SVT-AV1", "AV1 encoder", "BSD-3-Clause-Clear", "https://gitlab.com/AOMediaCodec/SVT-AV1", BSD3_CLEAR),
                c("VMAF", "video quality metric", "BSD-2-Clause-Patent", "https://github.com/Netflix/vmaf", BSD2_PATENT),
                c("libsamplerate", "audio resampling", "BSD-2-Clause", "https://libsndfile.github.io/libsamplerate/", BSD2),
                c("ocl-icd", "OpenCL loader", "BSD-2-Clause", "https://github.com/OCL-dev/ocl-icd", BSD2),
                c("libvpx", "VP8/VP9 codec", "BSD-3-Clause", "https://www.webmproject.org", BSD3),
                c("libwebp", "WebP images", "BSD-3-Clause", "https://github.com/webmproject/libwebp", BSD3),
                c("Opus", "Opus audio", "BSD-3-Clause", "https://opus-codec.org", BSD3),
                c("Ogg", "Ogg container", "BSD-3-Clause", "https://xiph.org/ogg/", BSD3),
                c("Vorbis", "Vorbis audio", "BSD-3-Clause", "https://xiph.org/vorbis/", BSD3),
                c("Theora", "Theora video", "BSD-3-Clause", "https://www.theora.org", BSD3),
                c("libopenmpt", "tracker music formats", "BSD-3-Clause", "https://lib.openmpt.org/libopenmpt/", BSD3),
                c("PCRE2", "regular expressions", "BSD-3-Clause WITH PCRE2-exception", "https://github.com/PCRE2Project/pcre2", BSD3),
                c("Termux libandroid-glob", "Android compatibility shim", "BSD-3-Clause", "$TERMUX/tree/master/packages/libandroid-glob", BSD3),
                c("libass", "subtitle rendering", "ISC", "https://github.com/libass/libass", ISC),
                c("libsodium", "cryptography", "ISC", "https://libsodium.org", ISC),
                c("HarfBuzz", "text shaping", "MIT", "https://harfbuzz.github.io", MIT),
                c("Fontconfig", "font configuration", "MIT", "https://www.freedesktop.org/wiki/Software/fontconfig/", MIT),
                c("Little CMS", "color management", "MIT", "https://www.littlecms.com", MIT),
                c("libxml2", "XML parsing", "MIT", "https://gitlab.gnome.org/GNOME/libxml2", MIT),
                c("Brotli", "compression", "MIT", "https://github.com/google/brotli", MIT),
                c("libpng", "PNG images", "libpng-2.0", "http://www.libpng.org/pub/png/libpng.html", LIBPNG),
                c("zimg", "image scaling", "WTFPL", "https://github.com/sekrit-twc/zimg", WTFPL),
            ),
        ),
        ComponentGroup(
            "App",
            "Libraries the app's own code is built with.",
            listOf(
                c("Kotlin standard library, kotlinx.coroutines, kotlinx.serialization", "language runtime", "Apache-2.0", "https://github.com/JetBrains/kotlin", APACHE2),
                c("AndroidX, Jetpack Compose, Material 3", "user interface", "Apache-2.0", "https://developer.android.com/jetpack/androidx", APACHE2),
                c("Coil", "thumbnails", "Apache-2.0", "https://github.com/coil-kt/coil", APACHE2),
                c("OkHttp, Okio", "thumbnail downloads", "Apache-2.0", "https://github.com/square/okhttp", APACHE2),
                c("Inter", "typeface, © 2016 The Inter Project Authors", "OFL-1.1", "https://github.com/rsms/inter", OFL),
            ),
        ),
    )
}

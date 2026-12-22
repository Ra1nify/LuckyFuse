package io.github.ra1nify.luckyfuse.xposed.hooks.bbshow

import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTrackedClassInitializer

import io.github.libxposed.api.XposedModule
import java.io.File
import java.lang.reflect.Method
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

/**
 * Neutralizes the bbshow native guard state after its library loads.
 */
object BBShowNativeHiding {

    private const val TAG = "BBShowNativeHiding"

    private const val PT_LOAD = 1L
    private const val PT_NOTE = 4L

    /** `PT_LOAD` flag bit: the segment is writable. */
    private const val PF_W = 2

    private const val NT_GNU_BUILD_ID = 3L

    private const val PAGE = 0x1000L

    /** Section that holds the guard state. */
    private const val SECTION_DATA = ".data"

    /** One word to neutralize, as a virtual address inside the library image. */
    private class Word(val offset: Long, val value: Long)

    /** A library build whose internal layout is known. */
    private class Build(val fingerprint: String, val size: Long, val words: List<Word>)

    /** Fallback offsets for builds whose section headers cannot be read. */
    private val BUILDS = listOf(
        Build(
            fingerprint = "build-id:5a180747c19c4849433f51799b3997f2c3c30444",
            size = 195_944L,
            words = listOf(
                // Loop counter and atomic flag.
                Word(0x32b60L, 0L),
                // Poll deadline.
                Word(0x32b68L, Long.MAX_VALUE)
            )
        )
    )

    private val applied = AtomicBoolean(false)

    /** True after a definitive failure; later stages skip. */
    private val settled = AtomicBoolean(false)

    private val initializerHooked = AtomicBoolean(false)

    /** Hooks the guard loader class initializer and runs install after it completes. */
    fun hookLoaderInitializer(
        module: XposedModule,
        classLoader: ClassLoader,
        guard: BBShowGuardLoader,
        apkPath: String?
    ) {
        if (!initializerHooked.compareAndSet(false, true)) return
        val className = guard.className ?: run {
            initializerHooked.set(false)
            return
        }
        val clazz = runCatching { Class.forName(className, false, classLoader) }.getOrNull()
        if (clazz == null) {
            initializerHooked.set(false)
            LuckyLog.w(TAG, "HookPoint[guard-hide] state=ERROR cannot load $className; relying on stage retries")
            return
        }
        runCatching {
            module.hookTrackedClassInitializer(clazz, "bbshow-native-0").intercept { chain ->
                val result = chain.proceed()
                install(guard.libraryName, apkPath)
                result
            }
            LuckyLog.i(TAG, "HookPoint[guard-hide] armed on $className.<clinit>")
        }.onFailure { e ->
            initializerHooked.set(false)
            LuckyLog.w(TAG, "HookPoint[guard-hide] state=ERROR cannot hook $className.<clinit>: ${e.message}")
        }
    }

    /** Neutralizes the guard state once per process; returns true on success. */
    fun install(libraryName: String, apkPath: String?): Boolean {
        if (applied.get() || settled.get()) return false
        synchronized(this) {
            if (applied.get() || settled.get()) return false
            val ok = runCatching { apply(libraryName, apkPath) }
                .getOrElse { e ->
                    LuckyLog.w(TAG, "HookPoint[guard-hide] state=ERROR ${e.javaClass.simpleName}: ${e.message}")
                    false
                }
            if (ok) applied.set(true)
            return ok
        }
    }

    private fun apply(libraryName: String, apkPath: String?): Boolean {
        val fileName = if (libraryName.endsWith(".so")) libraryName else "lib$libraryName.so"
        val maps = ProcessMaps.read()
        if (maps.isEmpty()) return fail("state=ERROR cannot read /proc/self/maps")
        val mapped = maps.firstOrNull { it.path?.endsWith("/$fileName") == true }
            ?: return fail("state=WAITING $fileName is not mapped")

        val elf = Elf.load(fileName, apkPath, mapped.path)
            ?: return fail("state=ERROR cannot read $fileName as ELF64")
        val bias = mapped.start - elf.minLoadVaddr

        val fingerprint = elf.fingerprint()

        // Prefer section-derived offsets; fall back to BUILDS.
        val derived = elf.sectionOffsets()
        val words: List<Word>
        val source: String
        if (derived != null) {
            words = derived
            source = "sections"
        } else {
            val build = BUILDS.firstOrNull { it.fingerprint == fingerprint }
                ?: return giveUp(
                    "state=MISSING unknown build ${fingerprint ?: "?"} size=${elf.size}; " +
                        "no section table and no offsets known, nothing written"
                )
            if (build.size != elf.size) {
                return giveUp(
                    "state=ERROR ${build.fingerprint} expected ${build.size} bytes but read ${elf.size}"
                )
            }
            words = build.words
            source = build.fingerprint
        }

        // Validate all words before writing.
        for (word in words) {
            if (!elf.isWritable(word.offset)) {
                return giveUp(
                    "state=ERROR 0x${word.offset.toString(16)} is outside a writable PT_LOAD " +
                        "of ${fingerprint ?: "?"}"
                )
            }
            val address = bias + word.offset
            val map = maps.containing(address, 8)
                ?: return giveUp("state=ERROR 0x${address.toString(16)} is not mapped")
            if (!map.isWritable() || !map.isPrivate()) {
                return giveUp("state=ERROR 0x${address.toString(16)} is not a writable private mapping")
            }
        }

        for (word in words) {
            val address = bias + word.offset
            if (!UnsafeAccess.writeLong(address, word.value)) {
                return giveUp("state=ERROR cannot write 0x${address.toString(16)}")
            }
        }
        val wrong = words.firstOrNull { UnsafeAccess.readLong(bias + it.offset) != it.value }
        if (wrong != null) {
            return giveUp("state=ERROR 0x${wrong.offset.toString(16)} did not read back")
        }

        LuckyLog.i(
            TAG,
            "HookPoint[guard-hide] state=APPLIED lib=$fileName ${fingerprint ?: "?"} " +
                "source=$source base=0x${bias.toString(16)} neutralized ${words.size} words"
        )
        return true
    }

    private fun fail(message: String): Boolean {
        LuckyLog.w(TAG, "HookPoint[guard-hide] $message")
        return false
    }

    /** Logs a definitive failure and stops later stages. */
    private fun giveUp(message: String): Boolean {
        settled.set(true)
        LuckyLog.w(TAG, "HookPoint[guard-hide] $message")
        return false
    }

    // ---------------------------------------------------------------- ELF

    /** Parsed ELF64 metadata used to locate the guard state. */
    private class Elf(
        private val data: ByteArray,
        val minLoadVaddr: Long,
        private val writable: List<LongArray>,
        private val notes: List<LongArray>,
        /** Section name to virtual address. */
        private val sections: Map<String, Long>,
        /** `[fileOffset, vaddr, fileSize]` per `PT_LOAD` that occupies file space. */
        private val fileLoads: List<LongArray>
    ) {
        val size: Long get() = data.size.toLong()

        fun isWritable(offset: Long): Boolean =
            writable.any { offset >= it[0] && offset + 8 <= it[0] + it[1] }

        /** Derives guard-state words from section-relative offsets; null on layout mismatch. */
        fun sectionOffsets(): List<Word>? {
            val dataBase = sections[SECTION_DATA] ?: return null

            // Require an 8-byte aligned .data whose first word is zero.
            if (dataBase % 8L != 0L) return null
            if (u64At(data, fileOffsetOf(dataBase, 8) ?: return null) != 0L) return null

            return listOf(
                Word(dataBase + 0x00L, 0L),
                Word(dataBase + 0x08L, Long.MAX_VALUE)
            )
        }

        /** File offset of a virtual address, for sections that occupy file space. */
        private fun fileOffsetOf(vaddr: Long, size: Int): Int? {
            for (segment in fileLoads) {
                val segStart = segment[0]
                val segVaddr = segment[1]
                val segFileSize = segment[2]
                if (vaddr >= segVaddr && vaddr + size <= segVaddr + segFileSize) {
                    val at = segStart + (vaddr - segVaddr)
                    return if (at >= 0 && at + size <= data.size) at.toInt() else null
                }
            }
            return null
        }

        /** `build-id:<hex>` when the file carries a GNU build-id, otherwise `sha256:<hex>`. */
        fun fingerprint(): String? {
            buildId()?.let { return "build-id:$it" }
            return sha256()?.let { "sha256:$it" }
        }

        private fun sha256(): String? = runCatching {
            val digest = MessageDigest.getInstance("SHA-256").digest(data)
            val out = StringBuilder(digest.size * 2)
            for (byte in digest) {
                val v = byte.toInt() and 0xff
                out.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0f])
            }
            out.toString()
        }.getOrNull()

        private fun buildId(): String? {
            for (range in notes) {
                var at = range[0]
                val end = range[0] + range[1]
                while (at + 12 <= end) {
                    val namesz = u32(at.toInt())
                    val descsz = u32((at + 4).toInt())
                    val type = u32((at + 8).toInt())
                    val nameAt = at + 12
                    val descAt = nameAt + align4(namesz)
                    val next = descAt + align4(descsz)
                    if (namesz <= 0 || descsz <= 0 || next > end) break
                    if (type == NT_GNU_BUILD_ID && namesz == 4L &&
                        String(data, nameAt.toInt(), 3, Charsets.US_ASCII) == "GNU"
                    ) {
                        return hex(descAt.toInt(), descsz.toInt())
                    }
                    at = next
                }
            }
            return null
        }

        private fun align4(value: Long): Long = (value + 3L) and 0x3L.inv()

        private fun hex(offset: Int, length: Int): String {
            val out = StringBuilder(length * 2)
            for (i in 0 until length) {
                val v = data[offset + i].toInt() and 0xff
                out.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0f])
            }
            return out.toString()
        }

        private fun u32(at: Int): Long =
            (data[at].toLong() and 0xff) or
                ((data[at + 1].toLong() and 0xff) shl 8) or
                ((data[at + 2].toLong() and 0xff) shl 16) or
                ((data[at + 3].toLong() and 0xff) shl 24)

        companion object {
            fun load(fileName: String, apkPath: String?, mappedPath: String?): Elf? {
                val bytes = readFromMaps(mappedPath) ?: readFromApk(fileName, apkPath) ?: return null
                return parse(bytes)
            }

            /** Reads the mapped file at the path resolved from the caller's maps snapshot. */
            private fun readFromMaps(mappedPath: String?): ByteArray? {
                if (mappedPath == null) return null
                return runCatching { File(mappedPath).readBytes() }.getOrNull()
            }

            private fun readFromApk(fileName: String, apkPath: String?): ByteArray? {
                if (apkPath == null) return null
                return runCatching {
                    ZipFile(apkPath).use { zip ->
                        val entry = zip.entries().asSequence()
                            .firstOrNull { it.name.endsWith("/$fileName") }
                            ?: return@use null
                        zip.getInputStream(entry).use { it.readBytes() }
                    }
                }.getOrNull()
            }

            private fun parse(data: ByteArray): Elf? {
                if (data.size < 64) return null
                if (data[0] != 0x7f.toByte() || data[1] != 0x45.toByte() ||
                    data[2] != 0x4c.toByte() || data[3] != 0x46.toByte()
                ) {
                    return null
                }
                if (data[4] != 2.toByte()) return null // ELFCLASS64 only

                val phoff = u64At(data, 0x20)
                val phentsize = u16At(data, 0x36)
                val phnum = u16At(data, 0x38)
                if (phnum <= 0 || phentsize < 56) return null

                var minVaddr = Long.MAX_VALUE
                var sawLoad = false
                val writable = ArrayList<LongArray>(2)
                val notes = ArrayList<LongArray>(1)
                val fileLoads = ArrayList<LongArray>(3)
                for (i in 0 until phnum) {
                    val at = (phoff + i.toLong() * phentsize).toInt()
                    if (at < 0 || at + 56 > data.size) return null
                    when (u32At(data, at)) {
                        PT_LOAD -> {
                            sawLoad = true
                            val offset = u64At(data, at + 8)
                            val vaddr = u64At(data, at + 16)
                            val filesz = u64At(data, at + 32)
                            val memsz = u64At(data, at + 40)
                            if (vaddr < minVaddr) minVaddr = vaddr
                            if (filesz > 0) {
                                fileLoads.add(longArrayOf(offset, vaddr, filesz))
                            }
                            if (memsz > 0 && (u32At(data, at + 4).toInt() and PF_W) != 0) {
                                writable.add(longArrayOf(vaddr, memsz))
                            }
                        }

                        PT_NOTE -> {
                            val offset = u64At(data, at + 8)
                            val size = u64At(data, at + 32)
                            if (size > 0 && offset >= 0 && offset + size <= data.size) {
                                notes.add(longArrayOf(offset, size))
                            }
                        }
                    }
                }
                if (!sawLoad) return null

                val parsed = parseSections(data)
                return Elf(
                    data = data,
                    minLoadVaddr = minVaddr - (minVaddr % PAGE),
                    writable = writable,
                    notes = notes,
                    sections = parsed,
                    fileLoads = fileLoads
                )
            }

            /** Reads section headers and returns the `.data` virtual address; empty when unusable. */
            private fun parseSections(data: ByteArray): Map<String, Long> {
                val shoff = u64At(data, 0x28)
                val shentsize = u16At(data, 0x3a)
                val shnum = u16At(data, 0x3c)
                val shstrndx = u16At(data, 0x3e)
                if (shoff <= 0 || shnum <= 0 || shentsize < 64) return emptyMap()
                if (shstrndx >= shnum) return emptyMap()

                fun entryAt(index: Int): Int? {
                    val at = (shoff + index.toLong() * shentsize).toInt()
                    return if (at < 0 || at + 64 > data.size) null else at
                }

                // shstrtab header holds the name blob offset and size.
                val strHeader = entryAt(shstrndx) ?: return emptyMap()
                val strOffset = u64At(data, strHeader + 24)
                val strSize = u64At(data, strHeader + 32)
                if (strOffset <= 0 || strSize <= 0) return emptyMap()
                if (strOffset + strSize > data.size) return emptyMap()

                val addrs = HashMap<String, Long>(2)
                for (i in 0 until shnum) {
                    val at = entryAt(i) ?: continue
                    val nameOffset = u32At(data, at)
                    if (nameOffset <= 0 || nameOffset >= strSize) continue
                    val nameAt = (strOffset + nameOffset).toInt()
                    val end = (strOffset + strSize).toInt()
                    if (nameAt < 0 || nameAt >= end) continue
                    var stop = nameAt
                    while (stop < end && data[stop] != 0.toByte()) stop++
                    val name = String(data, nameAt, stop - nameAt, Charsets.US_ASCII)
                    if (name == SECTION_DATA) {
                        addrs[name] = u64At(data, at + 16) // sh_addr
                        break
                    }
                }
                return addrs
            }

            private fun u16At(data: ByteArray, at: Int): Int =
                (data[at].toInt() and 0xff) or ((data[at + 1].toInt() and 0xff) shl 8)

            private fun u32At(data: ByteArray, at: Int): Long =
                (data[at].toLong() and 0xff) or
                    ((data[at + 1].toLong() and 0xff) shl 8) or
                    ((data[at + 2].toLong() and 0xff) shl 16) or
                    ((data[at + 3].toLong() and 0xff) shl 24)

            private fun u64At(data: ByteArray, at: Int): Long =
                u32At(data, at) or (u32At(data, at + 4) shl 32)
        }
    }

    // -------------------------------------------------------------- memory

    /** Writes the library's writable pages via `sun.misc.Unsafe`. */
    private object UnsafeAccess {

        private val instance: Any? = runCatching {
            val unsafe = Class.forName("sun.misc.Unsafe")
            unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        }.getOrNull()

        private val getLong: Method? = runCatching {
            Class.forName("sun.misc.Unsafe").getMethod("getLong", Long::class.javaPrimitiveType)
        }.getOrNull()

        private val putLong: Method? = runCatching {
            Class.forName("sun.misc.Unsafe").getMethod(
                "putLong",
                Long::class.javaPrimitiveType,
                Long::class.javaPrimitiveType
            )
        }.getOrNull()

        fun readLong(address: Long): Long? {
            val target = instance ?: return null
            val method = getLong ?: return null
            return runCatching { method.invoke(target, address) as Long }.getOrNull()
        }

        fun writeLong(address: Long, value: Long): Boolean {
            val target = instance ?: return false
            val method = putLong ?: return false
            return runCatching { method.invoke(target, address, value) }.isSuccess
        }
    }

    // -------------------------------------------------------------- maps

    private class MapEntry(
        val start: Long,
        val end: Long,
        val perms: String,
        val path: String?
    ) {
        fun isWritable() = perms.length > 1 && perms[1] == 'w'
        fun isPrivate() = perms.length > 3 && perms[3] == 'p'
        fun contains(address: Long, size: Long) = address >= start && address + size <= end
    }

    private object ProcessMaps {

        fun read(): List<MapEntry> {
            val out = ArrayList<MapEntry>(256)
            val file = File("/proc/self/maps")
            if (!file.canRead()) return out
            return runCatching {
                file.forEachLine { line ->
                    parse(line)?.let(out::add)
                }
                out
            }.getOrDefault(out)
        }

        private fun parse(line: String): MapEntry? {
            val parts = line.split(' ', limit = 6)
            if (parts.size < 5) return null
            val bounds = parts[0].split('-')
            if (bounds.size != 2) return null
            val start = bounds[0].toLongOrNull(16) ?: return null
            val end = bounds[1].toLongOrNull(16) ?: return null
            val perms = parts[1]
            if (perms.length < 4) return null
            val path = parts.getOrNull(5)?.trim()?.takeIf { it.startsWith("/") }
            return MapEntry(start, end, perms, path)
        }
    }

    private fun List<MapEntry>.containing(address: Long, size: Long): MapEntry? =
        firstOrNull { it.contains(address, size) }
}

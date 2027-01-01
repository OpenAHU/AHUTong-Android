package com.ahu.ahutong.ui.plugin

import java.io.File
import java.util.zip.ZipInputStream

/** h5.zip 的校验与解包：入口在根目录，路径只允许相对路径，总量与单文件都受限。 */
internal object H5Package {
    const val MAX_ZIP_BYTES = 25_000_000
    const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
    const val MAX_FILE_BYTES = 16 * 1024 * 1024
    const val MAX_ENTRIES = 2000
    const val ENTRY = "index.html"

    class Info(val entries: Int, val totalBytes: Long)

    fun validate(bytes: ByteArray): Info {
        require(bytes.size <= MAX_ZIP_BYTES) { "h5.zip 过大" }
        var count = 0
        var total = 0L
        var hasEntry = false
        val seen = HashSet<String>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(isSafePath(entry.name)) { "h5.zip 含非法路径" }
                require(seen.add(entry.name)) { "h5.zip 含重复条目" }
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                count++
                require(count <= MAX_ENTRIES) { "h5.zip 文件数过多" }
                total += zip.readLimited(MAX_FILE_BYTES).size
                require(total <= MAX_TOTAL_BYTES) { "h5.zip 解压总量过大" }
                if (entry.name == ENTRY) hasEntry = true
                zip.closeEntry()
            }
        }
        require(hasEntry) { "h5.zip 缺少 $ENTRY" }
        return Info(count, total)
    }

    /** 调用前必须已通过 [validate]；文件写成只读。 */
    fun extract(bytes: ByteArray, dir: File) {
        val root = dir.canonicalPath + File.separator
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                require(isSafePath(entry.name)) { "h5.zip 含非法路径" }
                val target = File(dir, entry.name)
                require(target.canonicalPath.startsWith(root)) { "h5.zip 含非法路径" }
                target.parentFile?.mkdirs()
                target.outputStream().use { it.write(zip.readLimited(MAX_FILE_BYTES)) }
                target.setReadOnly()
                zip.closeEntry()
            }
        }
    }

    private fun isSafePath(name: String): Boolean {
        if (name.isEmpty() || name.startsWith("/") || name.contains('\\') || name.contains('\u0000')) return false
        return name.removeSuffix("/").split('/').none { it.isEmpty() || it == ".." }
    }
}

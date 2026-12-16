package com.ahu.ahutong.data.annualreport

import java.io.File
import java.util.zip.ZipFile

/** 在线包的解压：只认普通文件条目，防 zip-slip，限制条目数和总大小；入口文件必须在包里。 */
object AnnualReportZip {
    const val MAX_ENTRIES = 2000
    const val MAX_TOTAL_BYTES = 60L * 1024 * 1024

    /** 安全解压到 target（一个空目录）；成功返回 null，失败返回原因。 */
    fun extract(zipFile: File, target: File, entry: String): String? = runCatching {
        val root = target.canonicalFile
        ZipFile(zipFile).use { archive ->
            var count = 0
            var total = 0L
            var foundEntry = false
            val buffer = ByteArray(64 * 1024)
            val entries = archive.entries()
            while (entries.hasMoreElements()) {
                val item = entries.nextElement()
                if (++count > MAX_ENTRIES) return "压缩包条目过多"
                val raw = item.name
                if (raw.startsWith("/") || raw.contains('\\') || raw.split('/').any { it == ".." }) return "压缩包含非法路径"
                var name = raw
                while (name.startsWith("./")) name = name.substring(2)
                if (item.isDirectory || name.isEmpty()) continue
                val out = File(root, name)
                if (out.canonicalPath != root.path + File.separator + name.replace('/', File.separatorChar)) return "压缩包含非法路径"
                out.parentFile?.mkdirs()
                archive.getInputStream(item).use { input ->
                    out.outputStream().use { stream ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_TOTAL_BYTES) return "压缩包解压后过大"
                            stream.write(buffer, 0, read)
                        }
                    }
                }
                if (name == entry) foundEntry = true
            }
            if (!foundEntry) "压缩包里没有 $entry" else null
        }
    }.getOrElse { "解压失败" }
}

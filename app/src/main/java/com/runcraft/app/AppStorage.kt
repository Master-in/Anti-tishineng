package com.runcraft.app

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** 只管理已知的可再生数据，不遍历整个应用沙盒或读写账号、路线。 */
internal class AppStorage(filesDir: File, cacheDir: File, externalFilesDir: File?) {
    private val legacyMaps = listOfNotNull(externalFilesDir, cacheDir).distinct().map { it.resolve("amap") }
    private val cachedMap = cacheDir.resolve("amap2d")
    private val dryRun = filesDir.resolve("rc_payload.json")
    private val oldUpdate = filesDir.resolve("update/app-release.apk.idsig")

    // 高德 2D 会在指定目录内再创建 Amap 子目录，不复用 3D 引擎的数据文件。
    fun mapDirectory(): File = cachedMap

    data class Usage(val mapBytes: Long, val extraBytes: Long, val legacyBytes: Long = 0L)

    private fun legacyCaches(): List<File> = legacyMaps.flatMap { base ->
        if (!Files.isDirectory(base.toPath(), LinkOption.NOFOLLOW_LINKS)) emptyList()
        else listOf("data_v6", "mapcache", "VM3DRes").map { base.resolve(it) }
    }

    fun measure(): Usage {
        return Usage(
            mapBytes = visitCache(cachedMap, delete = false),
            extraBytes = dryRun.length() + oldUpdate.length(),
            legacyBytes = legacyCaches().sumOf { visitCache(it, delete = false) },
        )
    }

    /** 仅用户点击后执行。不要用 SDK 的默认清理路径：外部存储未挂载时它可能指向 filesDir。 */
    fun clearMapCache() {
        visitCache(cachedMap, delete = true)
        legacyCaches().forEach { visitCache(it, delete = true) }
    }

    private fun visitCache(root: File, delete: Boolean): Long {
        val path = root.toPath()
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) return 0L
        var bytes = 0L
        // walkFileTree 默认不跟随符号链接，统计与清理始终使用相同的目录边界。
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isRegularFile) bytes += attrs.size()
                if (delete) Files.deleteIfExists(file)
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                if (delete) Files.deleteIfExists(dir)
                return FileVisitResult.CONTINUE
            }
        })
        return bytes
    }
}

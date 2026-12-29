package com.jmcomiccu.data.local

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.ReaderChapter
import com.jmcomiccu.comic.ReaderPage
import com.jmcomiccu.data.TextStore
import com.jmcomiccu.platform.AppEnvironment
import com.jmcomiccu.platform.PickedLocalFile
import com.jmcomiccu.platform.extractPdfJpegs
import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime
import io.kazusa.jmcomic.core.image.ImagePlan
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.deleteQuietly
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.listChildren
import io.kazusa.jmcomic.core.platform.writeBytesAtomic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip
import okio.use

/** One imported local comic. */
@Immutable
@Serializable
data class LocalComic(
    val id: String,
    val title: String,
    val addedAt: Long = 0L,
    val format: String = "",
    /** Page paths relative to the local_comics directory. */
    val pages: List<String> = emptyList(),
) {
    val albumId: String get() = "local:$id"
    val chapterId: String get() = "local:$id|0"
    val pageCount: Int get() = pages.size
}

/** Result of importing local files/folders. */
data class LocalImportResult(
    val added: Int = 0,
    val skipped: Int = 0,
    val failed: List<String> = emptyList(),
)

/** Local comic library persisted on the device. */
class LocalComicRepository(
    private val store: TextStore,
    private val filesRoot: Path = AppEnvironment.filesDirectory.toPath().child("local_comics"),
) {
    private val format = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(decode(store.read()))

    val comics: StateFlow<List<LocalComic>> = state.asStateFlow()

    fun comic(id: String): LocalComic? =
        state.value.firstOrNull { it.id == id } ?: state.value.firstOrNull { it.albumId == id }

    fun coverFile(comic: LocalComic): String? =
        comic.pages.firstOrNull()?.let { filesRoot.child(it).toString() }

    /** Pages of a local chapter; [ReaderPage.url] uses the file:// scheme read by LocalFileFetcher. */
    fun readerChapter(chapterId: String): ReaderChapter? {
        if (!chapterId.startsWith("local:")) return null
        val albumId = chapterId.substringBefore('|')
        val comic = comic(albumId.removePrefix("local:")) ?: return null
        val pages = comic.pages.mapIndexed { index, relative ->
            val path = filesRoot.child(relative)
            val url = "file://$path"
            ReaderPage(
                index = index,
                url = url,
                plan = ImagePlan(
                    sourceUrl = url,
                    albumId = 0,
                    scrambleId = 0,
                    filename = path.name,
                    extension = null,
                    displayFilename = "page-${index + 1}",
                    isGif = false,
                    segmentCount = 1,
                    cacheKey = "local:${comic.id}:$relative:${comic.addedAt}",
                ),
                headers = emptyMap(),
            )
        }
        return if (pages.isEmpty()) null else ReaderChapter(chapterId, pages)
    }

    suspend fun importFiles(files: List<PickedLocalFile>): LocalImportResult = withContext(Dispatchers.Default) {
        if (files.isEmpty()) return@withContext LocalImportResult()
        val added = ArrayList<LocalComic>()
        val failed = ArrayList<String>()
        var skipped = 0
        val images = ArrayList<PickedLocalFile>()
        for (file in files) {
            val ext = extensionOf(file.name)
            when {
                isImageExtension(ext) -> images += file
                ext == "pdf" -> {
                    val pages = extractPdfJpegs(file.bytes)
                    if (pages.isNullOrEmpty()) {
                        failed += file.name
                    } else {
                        val comic = saveComic(baseName(file.name), "PDF", pages)
                        if (comic != null) added += comic else failed += file.name
                    }
                }
                ext in ZipExtensions -> {
                    val pages = runCatching { unzipImages(file.bytes) }.getOrElse { emptyList() }
                    if (pages.isEmpty()) {
                        failed += file.name
                    } else {
                        val comic = saveComic(baseName(file.name), ext.uppercase(), pages)
                        if (comic != null) added += comic else failed += file.name
                    }
                }
                else -> {
                    skipped++
                    failed += file.name
                }
            }
        }
        if (images.isNotEmpty()) {
            val sorted = images.sortedWith { a, b -> naturalCompare(a.relativePath, b.relativePath) }
            val title = if (sorted.size == 1) baseName(sorted.first().name) else baseName(sorted.first().name)
            val comic = saveComic(title, "IMAGES", sorted.map { it.bytes })
            if (comic != null) added += comic else failed += sorted.map { it.name }
        }
        if (added.isNotEmpty()) persist(state.value + added)
        val failedNames = failed.filter { name -> added.none { it.title == baseName(name) } }
        LocalImportResult(added = added.size, skipped = skipped, failed = failedNames)
    }

    suspend fun importFolder(files: List<PickedLocalFile>): LocalImportResult = withContext(Dispatchers.Default) {
        val images = files.filter { isImageExtension(extensionOf(it.name)) }
        if (images.isEmpty()) return@withContext LocalImportResult(failed = files.map { it.name }.take(1))
        val sorted = images.sortedWith { a, b -> naturalCompare(a.relativePath, b.relativePath) }
        val rootName = sorted.firstOrNull()?.relativePath?.substringBefore('/')?.takeIf { it.isNotBlank() }
        val title = rootName ?: baseName(sorted.first().name)
        val comic = saveComic(title, "FOLDER", sorted.map { it.bytes })
        if (comic == null) return@withContext LocalImportResult(skipped = files.size, failed = listOf(title))
        persist(state.value + comic)
        LocalImportResult(added = 1)
    }

    fun delete(id: String) {
        val target = state.value.firstOrNull { it.id == id } ?: return
        persist(state.value.filterNot { it.id == id })
        val dir = filesRoot.child(id)
        runCatching {
            dir.listChildren().forEach { it.deleteQuietly() }
        }
        runCatching { dir.deleteQuietly() }
    }

    private fun saveComic(title: String, formatName: String, pageBytes: List<ByteArray>): LocalComic? {
        if (pageBytes.isEmpty()) return null
        val now = platformCurrentTimeMillis()
        val id = "l${now}_${platformNanoTime() % 1_000_000L}"
        val dir = filesRoot.child(id)
        return runCatching {
            filesRoot.ensureDirectory()
            dir.ensureDirectory()
            val relativePages = pageBytes.mapIndexed { index, bytes ->
                val relative = "$id/page-${(index + 1).toString().padStart(4, '0')}.img"
                filesRoot.child(relative).writeBytesAtomic(bytes)
                relative
            }
            LocalComic(
                id = id,
                title = title.ifBlank { "Local comic" },
                addedAt = now,
                format = formatName,
                pages = relativePages,
            )
        }.getOrNull()
    }

    private fun persist(list: List<LocalComic>) {
        state.value = list
        store.write(if (list.isEmpty()) null else runCatching { format.encodeToString(list) }.getOrNull())
    }

    private fun decode(text: String?): List<LocalComic> =
        text?.let { runCatching { format.decodeFromString<List<LocalComic>>(it) }.getOrNull() }.orEmpty()

    private fun unzipImages(bytes: ByteArray): List<ByteArray> {
        val tmpDir = AppEnvironment.cacheDirectory.toPath()
        tmpDir.ensureDirectory()
        val tmpZip = tmpDir.child("import_${platformNanoTime()}.zip")
        try {
            tmpZip.writeBytesAtomic(bytes)
            val zip = FileSystem.SYSTEM.openZip(tmpZip)
            val entries = ArrayList<Pair<String, ByteArray>>()
            fun walk(dir: Path, prefix: String) {
                zip.list(dir).forEach { child ->
                    val meta = zip.metadata(child)
                    val relative = prefix + child.name
                    if (meta.isDirectory) {
                        walk(child, "$relative/")
                    } else if (isImageExtension(extensionOf(relative))) {
                        val data = zip.source(child).buffer().use { it.readByteArray() }
                        entries += relative to data
                    }
                }
            }
            walk("/".toPath(), "")
            return entries.sortedWith { a, b -> naturalCompare(a.first, b.first) }.map { it.second }
        } finally {
            tmpZip.deleteQuietly()
        }
    }

    private fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase()

    private fun baseName(name: String): String =
        name.substringAfterLast('/').substringBeforeLast('.').ifBlank { name.substringAfterLast('/') }

    private fun isImageExtension(ext: String): Boolean =
        ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "jfif")

    private fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ni = i
                var nj = j
                while (ni < a.length && a[ni].isDigit()) ni++
                while (nj < b.length && b[nj].isDigit()) nj++
                val na = a.substring(i, ni).trimStart('0')
                val nb = b.substring(j, nj).trimStart('0')
                if (na.length != nb.length) return na.length.compareTo(nb.length)
                val cmp = na.compareTo(nb)
                if (cmp != 0) return cmp
                i = ni
                j = nj
            } else {
                if (ca != cb) return ca.lowercaseChar().compareTo(cb.lowercaseChar())
                i++
                j++
            }
        }
        return (a.length - i).compareTo(b.length - j)
    }

    private companion object {
        val ZipExtensions = setOf("zip", "cbz", "epub")
    }
}

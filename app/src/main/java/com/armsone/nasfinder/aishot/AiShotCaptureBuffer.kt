package com.armsone.nasfinder.aishot

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Untrimmed footage stays in a per-project, app-private folder. Only finished clips enter the review shelf. */
internal class AiShotCaptureBuffer private constructor(private val folder: File) {
    val raw = File(folder, "capture.mp4")
    private val journal = File(folder, "trigger.bin")
    private val target = folder.parentFile!!.parentFile!!
    private data class Range(val sequence: Long, val trigger: Double, val before: Double, val after: Double)
    fun protect(sequence: Long, trigger: Double, before: Double, after: Double) {
        RandomAccessFile(journal, "rw").use { file ->
            file.seek(4); file.writeLong(sequence); file.writeDouble(trigger); file.writeDouble(before); file.writeDouble(after)
            file.fd.sync()
            file.seek(0); file.writeInt(MAGIC); file.fd.sync()
        }
    }
    private fun range(): Range? = runCatching {
        RandomAccessFile(journal, "r").use { file ->
            if (file.readInt() != MAGIC) return null
            Range(file.readLong(), file.readDouble(), file.readDouble(), file.readDouble())
        }
    }.getOrNull()

    suspend fun finish(context: Context): File = writer.withLock {
        val timing = checkNotNull(range()) { "스윙 구간을 읽을 수 없습니다." }
        val timestamp = folder.name.substringBefore('-')
        val id = folder.name.substringAfter('-')
        val result = File(target, "aishot-$timestamp-${timing.sequence}-$id.mp4")
        if (result.exists()) check(result.isFile && result.length() > 0L) { "후보 저장 위치를 확인해 주세요." }
        else AiShotVideoTrimmer.saveCandidate(context, raw, result, timing.trigger, timing.before, timing.after)
        discard()
        result
    }
    fun discard() { raw.delete(); journal.delete(); folder.delete() }

    companion object {
        private const val MAGIC = 0x41534831
        private val writer = Mutex()
        fun create(target: File): AiShotCaptureBuffer {
            val root = File(target, ".capture")
            val folder = File(root, "${System.currentTimeMillis()}-${UUID.randomUUID()}")
            check(folder.mkdirs()) { "촬영 저장 공간이 부족합니다." }
            val take = AiShotCaptureBuffer(folder)
            try {
                // Reserve the small journal before recording, including when the disk becomes full mid-swing.
                RandomAccessFile(take.journal, "rw").use { it.write(ByteArray(36)); it.fd.sync() }
            } catch (failure: Exception) { take.discard(); throw failure }
            return take
        }
        suspend fun pending(target: File): List<AiShotCaptureBuffer> = withContext(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
            File(target, ".capture").listFiles().orEmpty().filter(File::isDirectory).mapNotNull { folder ->
                val take = AiShotCaptureBuffer(folder)
                if (take.range() != null) take else {
                    if (maxOf(folder.lastModified(), take.raw.lastModified()) < cutoff) take.discard()
                    null
                }
            }.sortedBy { it.folder.name }
        }
    }
}

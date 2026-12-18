package tr.ktu.fotobul.indexing

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class IndexProgress(
    val running: Boolean,
    val done: Int,
    val total: Int,
    val avgMsPerPhoto: Float,
    val failed: Int,
)

/** İndeksleme işini başlatır ve ilerlemesini akış olarak verir. */
class IndexingManager(context: Context) {
    private val wm = WorkManager.getInstance(context)

    /** Zaten çalışıyorsa yenisini başlatmaz. */
    fun start() {
        wm.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<IndexWorker>().build())
    }

    val progress: Flow<IndexProgress> = wm.getWorkInfosForUniqueWorkFlow(WORK_NAME).map { infos ->
        val info = infos.firstOrNull() ?: return@map IndexProgress(false, 0, 0, 0f, 0)
        val data = if (info.state == WorkInfo.State.RUNNING) info.progress else info.outputData
        IndexProgress(
            running = info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED,
            done = data.getInt(IndexWorker.KEY_DONE, 0),
            total = data.getInt(IndexWorker.KEY_TOTAL, 0),
            avgMsPerPhoto = data.getFloat(IndexWorker.KEY_AVG_MS, 0f),
            failed = data.getInt(IndexWorker.KEY_FAILED, 0),
        )
    }

    companion object {
        private const val WORK_NAME = "galeri-indeksleme"
    }
}

package ca.pkay.rcloneexplorer.workmanager

import android.content.Context
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.UUID
import java.util.concurrent.ExecutionException

class NotificationRetryWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val origin = inputData.getString(ORIGINAL_WORK_ID)?.let(UUID::fromString)
            ?: return Result.failure()
        val manager = WorkManager.getInstance(applicationContext)
        try {
            when (manager.getWorkInfoById(origin).get()?.state) {
                WorkInfo.State.RUNNING -> return Result.retry()
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.SUCCEEDED ->
                    return Result.success()
                else -> Unit
            }
            val taskId = inputData.getLong(SyncWorker.TASK_ID, -1L)
            if (taskId >= 0) {
                SyncManager(applicationContext).queue(taskId).result.get()
            } else {
                val retryId = UUID.nameUUIDFromBytes("notification-operation-$origin".toByteArray())
                if (manager.getWorkInfoById(retryId).get() != null) return Result.success()
                val originalInput = Data.Builder()
                    .putAll(inputData.keyValueMap.filterKeys { it != ORIGINAL_WORK_ID })
                    .build()
                val request = if (originalInput.getString(SyncWorker.TASK_EPHEMERAL) != null) {
                    OneTimeWorkRequestBuilder<SyncWorker>()
                        .addTag(SyncManager.SYNC_WORK_TAG)
                } else {
                    OneTimeWorkRequestBuilder<EphemeralWorker>()
                        .addTag(EphemeralTaskManager.EPHEMERAL_WORK_TAG)
                }
                manager.enqueue(request.setId(retryId).setInputData(originalInput).build()).result.get()
            }
            return Result.success()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return Result.retry()
        } catch (_: ExecutionException) {
            return Result.retry()
        }
    }

    companion object {
        const val ORIGINAL_WORK_ID = "notification_retry_original_work_id"
    }
}

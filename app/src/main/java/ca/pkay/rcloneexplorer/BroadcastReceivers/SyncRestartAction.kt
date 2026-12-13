package ca.pkay.rcloneexplorer.BroadcastReceivers

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import ca.pkay.rcloneexplorer.workmanager.NotificationRetryWorker
import ca.pkay.rcloneexplorer.workmanager.SyncManager
import ca.pkay.rcloneexplorer.workmanager.SyncWorker
import java.util.UUID

class SyncRestartAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val payload = intent.getByteArrayExtra(RETRY_INPUT)
        if (payload == null) {
            // Accept saved-sync actions created before the app was updated.
            val taskId = intent.getLongExtra(SyncWorker.EXTRA_TASK_ID, -1L)
            if (taskId >= 0) SyncManager(context).queue(taskId)
            return
        }

        val origin = intent.data?.schemeSpecificPart ?: return
        val request = OneTimeWorkRequestBuilder<NotificationRetryWorker>()
            .setInputData(Data.fromByteArray(payload))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("notification-retry-$origin", ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        private const val RETRY_INPUT = "retry_input"

        fun pendingIntent(context: Context, workId: UUID, input: Data): PendingIntent? {
            val payload = try {
                Data.Builder().putAll(input)
                    .putString(NotificationRetryWorker.ORIGINAL_WORK_ID, workId.toString())
                    .build().toByteArray()
            } catch (_: IllegalStateException) {
                // A request already at WorkManager's input limit has no room for retry metadata.
                return null
            }
            val intent = Intent(context, SyncRestartAction::class.java)
                .setData(Uri.fromParts("cloudbridge-retry", workId.toString(), null))
                .putExtra(RETRY_INPUT, payload)
            return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
        }
    }
}

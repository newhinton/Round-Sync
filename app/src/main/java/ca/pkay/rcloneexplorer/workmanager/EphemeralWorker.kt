package ca.pkay.rcloneexplorer.workmanager

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Parcel
import androidx.annotation.StringRes
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.preference.PreferenceManager
import androidx.work.ForegroundInfo
import androidx.work.WorkInfo
import androidx.work.Worker
import androidx.work.WorkerParameters
import ca.pkay.rcloneexplorer.BroadcastReceivers.SyncRestartAction
import ca.pkay.rcloneexplorer.Items.FileItem
import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.Log2File
import ca.pkay.rcloneexplorer.ProcessRegistry
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.notifications.prototypes.WorkerNotification
import ca.pkay.rcloneexplorer.notifications.support.StatusObject
import ca.pkay.rcloneexplorer.util.FLog
import ca.pkay.rcloneexplorer.util.SyncLog
import ca.pkay.rcloneexplorer.util.TransferLocks
import ca.pkay.rcloneexplorer.util.WifiConnectivitiyUtil
import de.schuelken.cloudbridge.extensions.tag
import de.schuelken.cloudbridge.notifications.implementations.DownloadWorkerNotification
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.InterruptedIOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random
import android.util.Log
import android.webkit.MimeTypeMap
import de.schuelken.cloudbridge.notifications.implementations.DeleteWorkerNotification
import de.schuelken.cloudbridge.notifications.implementations.MoveWorkerNotification
import de.schuelken.cloudbridge.notifications.implementations.UploadWorkerNotification


class EphemeralWorker (private var mContext: Context, workerParams: WorkerParameters): Worker(mContext, workerParams) {


    companion object {
        const val EPHEMERAL_TYPE = "TASK_EPHEMERAL_TYPE"
        const val REMOTE = "REMOTE"

        const val DOWNLOAD_TARGETPATH = "DOWNLOAD_TARGETPATH"
        const val DOWNLOAD_SOURCE = "DOWNLOAD_SOURCE"

        const val UPLOAD_FILE = "UPLOAD_FILE"
        const val DELETE_STAGED_UPLOAD = "DELETE_STAGED_UPLOAD"
        const val UPLOAD_TARGETPATH = "UPLOAD_TARGETPATH"

        const val MOVE_FILE = "MOVE_FILE"
        const val MOVE_TARGETPATH = "MOVE_TARGETPATH"
        const val MOVE_SOURCEPATH = "MOVE_SOURCEPATH"
        const val DELETE_PATH = "DELETE_PATH"

        const val DELETE_MANIFEST = "DELETE_MANIFEST"

        const val BATCH_MANIFEST = "BATCH_MANIFEST"
        const val BATCH_SOURCE_PARENT = "BATCH_SOURCE_PARENT"
    }

    internal enum class FAILURE_REASON {
        NO_FAILURE, NO_UNMETERED, NO_CONNECTION, RCLONE_ERROR, CONNECTIVITY_CHANGED, CANCELLED, NO_TASK
    }

    // Objects
    private var mNotificationManager: WorkerNotification? = null
    private val mPreferences = PreferenceManager.getDefaultSharedPreferences(mContext)


    private var log2File: Log2File? = Log2File(mContext)


    // States
    private val sIsLoggingEnabled = mPreferences.getBoolean(getString(R.string.pref_key_logs), false)
    private val rcloneProcess = TransferProcess()

    // A batch delete runs several rclone processes one after another; spawn thunks keep later
    // processes from starting (and piling up on the remote) until the previous one is done.
    private val sPendingProcesses = ArrayDeque<() -> Process?>()
    private var deleteManifest: File? = null
    private var sDeleteEntries: List<DeleteEntry> = emptyList()
    private val statusObject = StatusObject(mContext)
    @Volatile private var failureReason = FAILURE_REASON.NO_FAILURE
    private val endNotificationAlreadyPosted = AtomicBoolean()
    private val ongoingNotificationID = Random.nextInt(1, Int.MAX_VALUE)


    private var mTitle: String = mNotificationManager?.initialTitle ?: ""

    override fun doWork(): Result {
        registerBroadcastReceivers()
        val batchManifest = inputData.getString(BATCH_MANIFEST)?.let { name ->
            File(File(mContext.noBackupFilesDir, "transfer-batches"), name).also {
                EphemeralTaskManager.cleanBatchOnCompletion(mContext, id, it)
            }
        }
        try {
            return runOperation(batchManifest)
        } finally {
            mContext.unregisterReceiver(connectivityChangeBroadcastReceiver)
            // A system stop can re-enqueue this same request with its original input paths.
            if (!isStopped || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP)) {
                deleteManifest?.delete()
                if (inputData.getBoolean(DELETE_STAGED_UPLOAD, false)) {
                    inputData.getString(UPLOAD_FILE)?.let {
                        val staged = File(it)
                        val parent = staged.parentFile
                        if (parent?.parentFile == File(mContext.cacheDir, "share_staging")) {
                            staged.delete()
                            parent.delete()
                        }
                    }
                }
            }
        }
    }

    private fun runOperation(batchManifest: File?): Result {

        if (inputData.keyValueMap.containsKey(EPHEMERAL_TYPE)){
            val type = Type.valueOf(inputData.getString(EPHEMERAL_TYPE) ?: "")
            mNotificationManager = prepareNotificationManager(type)
            mNotificationManager?.generateChannels()

            val remoteItem = getRemoteitemFromParcel(REMOTE)
            if(remoteItem == null){
                log("$REMOTE: No valid remote was passed!")
                return Result.failure()
            }

            // The title and the first foreground promotion need the notification manager, which
            // is still null earlier. Promoting here keeps short-lived jobs (deletes!) in the
            // foreground instead of losing their slot to the background job time limit.
            mTitle = mNotificationManager?.initialTitle ?: ""
            updateForegroundNotification(mNotificationManager?.updateNotification(
                mTitle,
                mTitle,
                ArrayList(),
                0,
                ongoingNotificationID
            ))

            mNotificationManager?.setCancelId(id)
            if(preconditionsMet()) {
                // do not instantiate rclone when you dont want it to run.
                // It will immediately run!
                val transferLocks = TransferLocks.acquire(mContext, "ephemeral")
                var filesFrom: File? = null
                try {
                    if (batchManifest != null) {
                        handleBatch(type, remoteItem, batchManifest)
                    } else when (type) {
                    Type.DOWNLOAD -> {
                        val target = inputData.getString(DOWNLOAD_TARGETPATH)
                        val fileItem = getFileitemFromParcel(DOWNLOAD_SOURCE)

                        if(fileItem == null){
                            log("$DOWNLOAD_SOURCE: No valid target was passed!")
                            return Result.failure()
                        }

                        sPendingProcesses.add { Rclone(mContext).downloadFile(
                            remoteItem,
                            fileItem,
                            target
                        ) }
                    }
                    Type.UPLOAD -> {
                        val target = inputData.getString(UPLOAD_TARGETPATH)
                        val file = inputData.getString(UPLOAD_FILE)

                        sPendingProcesses.add { Rclone(mContext).uploadFile(
                            remoteItem,
                            target,
                            file
                        ) }
                    }
                    Type.MOVE -> {
                        val target = inputData.getString(MOVE_TARGETPATH)
                        val fileItem = getFileitemFromParcel(MOVE_FILE)

                        if(fileItem == null){
                            log("$MOVE_FILE: No valid target was passed!")
                            return Result.failure()
                        }

                        sPendingProcesses.add { Rclone(mContext).moveTo(
                            remoteItem,
                            fileItem,
                            target
                        ) }
                    }
                    Type.DELETE -> {
                        val manifestFile = File(inputData.getString(DELETE_MANIFEST) ?: "")
                        if (!manifestFile.exists()) {
                            log("$DELETE_MANIFEST: the delete manifest is missing!")
                            return Result.failure()
                        }
                        // Keep the manifest until the batch finishes: if the process dies
                        // mid-batch, WorkManager re-runs the worker and needs it again.
                        deleteManifest = manifestFile
                        val entries = DeleteManifest.decode(manifestFile.readText())
                        if (entries.isEmpty()) {
                            log("$DELETE_MANIFEST: no deletable items were passed!")
                            return Result.failure()
                        }
                        sDeleteEntries = entries

                        // Plain files go into one `rclone delete --files-from` run; directories
                        // and names unusable in a line-based list get individual processes.
                        val partition = DeleteManifest.partition(entries)
                        val rclone = Rclone(mContext)
                        if (partition.batchableFiles.isNotEmpty()) {
                            val listFile = File.createTempFile("delete-files-from-", ".txt", mContext.cacheDir)
                            filesFrom = listFile
                            listFile.writeText(DeleteManifest.filesFromLines(partition.batchableFiles).joinToString("\n"))
                            sPendingProcesses.add { rclone.deleteFilesFrom(remoteItem, listFile) }
                        }
                        for (dir in partition.dirs) {
                            sPendingProcesses.add { rclone.purgeItem(remoteItem, dir.path) }
                        }
                        for (file in partition.fallbackFiles) {
                            sPendingProcesses.add { rclone.deleteItems(remoteItem, file.path) }
                        }
                        if (sPendingProcesses.isEmpty()) {
                            failureReason = FAILURE_REASON.RCLONE_ERROR
                            log("Delete: no rclone process could be started")
                        }
                    }
                }
                    if (batchManifest == null) handleSync(mTitle)
                } finally {
                    transferLocks?.release()
                    filesFrom?.delete()
                }
            } else {
                log("Preconditions are not met!")
                postSync()
                return Result.failure()
            }

            // Operations can partially change a directory even if rclone later fails or is stopped.
            when (type) {
                Type.UPLOAD -> sendUploadFinishedBroadcast(remoteItem.name, inputData.getString(UPLOAD_TARGETPATH))
                Type.MOVE -> sendUploadFinishedBroadcast(remoteItem.name, inputData.getString(MOVE_TARGETPATH), inputData.getString(MOVE_SOURCEPATH))
                Type.DELETE -> sendUploadFinishedBroadcast(remoteItem.name, inputData.getString(DELETE_PATH))
                else -> Unit
            }
            postSync()
            return if (failureReason == FAILURE_REASON.NO_FAILURE && !isStopped) Result.success()
                else Result.failure()
        }
        log("Critical: No valid ephemeral type passed!")
        return Result.failure()
    }

    private fun handleBatch(type: Type, remote: RemoteItem, manifest: File) {
        val targetKey = when (type) {
            Type.DOWNLOAD -> DOWNLOAD_TARGETPATH
            Type.UPLOAD -> UPLOAD_TARGETPATH
            else -> error("Unsupported transfer batch type: $type")
        }
        val target = inputData.getString(targetKey)
        val sourceParent = inputData.getString(BATCH_SOURCE_PARENT)
        if (target == null || sourceParent == null) {
            failureReason = FAILURE_REASON.RCLONE_ERROR
            log("Transfer batch is missing its source or destination")
            return
        }

        try {
            val names = manifest.readLines()
            if (names.isEmpty()) {
                failureReason = FAILURE_REASON.RCLONE_ERROR
                log("Transfer batch is empty")
                return
            }
            val report = File(manifest.parentFile, "$id.report")
            try {
                val rclone = Rclone(mContext)
                sPendingProcesses.add {
                    if (type == Type.DOWNLOAD) {
                        rclone.downloadFilesFrom(remote, sourceParent, target, manifest, report)
                    } else {
                        rclone.uploadFilesFrom(remote, sourceParent, target, manifest, report)
                    }
                }
                handleSync(mTitle)
                if (failureReason == FAILURE_REASON.NO_FAILURE && !isStopped) {
                    val missing = report.useLines { TransferBatch.missingSources(names, it) }
                    if (missing.isNotEmpty()) {
                        failureReason = FAILURE_REASON.RCLONE_ERROR
                        log("Transfer batch skipped ${missing.size} selected items")
                    }
                }
            } finally {
                report.delete()
            }
        } catch (e: IOException) {
            failureReason = FAILURE_REASON.RCLONE_ERROR
            FLog.e(tag(), "Could not read or report transfer batch", e)
        }
    }

    override fun onStopped() {
        super.onStopped()
        rcloneProcess.stop()
        SyncLog.info(mContext, mTitle, mContext.getString(R.string.operation_sync_cancelled))
        SyncLog.info(mContext, mTitle, statusObject.toString())
        failureReason = FAILURE_REASON.CANCELLED
        postSync()
    }

    fun prepareNotificationManager(type: Type): WorkerNotification {
        return when(type){
            Type.DOWNLOAD -> DownloadWorkerNotification(mContext)
            Type.UPLOAD -> UploadWorkerNotification(mContext)
            Type.DELETE -> DeleteWorkerNotification(mContext)
            Type.MOVE -> MoveWorkerNotification(mContext)
        }
    }

    private fun handleSync(title: String) {
        if (sPendingProcesses.isEmpty()) {
            failureReason = FAILURE_REASON.RCLONE_ERROR
            log("Sync: No Rclone Process!")
            mNotificationManager?.cancelSyncNotification(ongoingNotificationID)
            return
        }
        val totalProcs = sPendingProcesses.size.coerceAtLeast(1)
        var procIndex = 0
        while (!isStopped && sPendingProcesses.isNotEmpty()) {
            // Fold the finished process's deletions into the running total; its stats are
            // replaced as soon as the next process starts reporting.
            statusObject.accumulateDeletions()
            val basePercent = (procIndex * 100) / totalProcs
            procIndex++
            if (rcloneProcess.run(sPendingProcesses.removeFirst()) { process ->
                ProcessRegistry.updateProgress(
                    process,
                    title,
                    basePercent,
                    totalProcs > 1,
                    title,
                    "",
                    "",
                    emptyList()
                )
                readProcess(process, title)
            } == null && !isStopped) {
                failureReason = FAILURE_REASON.RCLONE_ERROR
                log("Sync: Rclone process could not be started")
            }
        }
        mNotificationManager?.cancelSyncNotification(ongoingNotificationID)
    }

    private fun readProcess(localProcessReference: Process, title: String) {
        try {
            val reader = BufferedReader(InputStreamReader(localProcessReference.errorStream))
            val iterator = reader.lineSequence().iterator()
            // Throttle notification rebuilds: rclone emits a stats line roughly every second,
            // but with -vvv there can be many more log lines. Rebuilding a Notification and
            // calling setForegroundAsync() on every line wastes CPU that the transfer needs.
            var lastNotifyMs = 0L
            val minNotifyIntervalMs = 500L
            while(iterator.hasNext()) {
                val line = iterator.next()
                try {
                    val logline = JSONObject(line)
                    //todo: migrate this to StatusObject, so that we can handle everything properly.
                    if (logline.getString("level") == "error") {
                        if (sIsLoggingEnabled) {
                            log2File?.log(line)
                        }
                    }

                    // Process all log lines so stats/progress advance the notification
                    statusObject.parseLoglineToStatusObject(logline)
                    if (statusObject.notificationContent.isNotEmpty() || statusObject.notificationPercent > 0) {
                        ProcessRegistry.updateFromStatusObject(localProcessReference, title, statusObject)
                    }

                    // Only rebuild when there is content to show, and at most once per
                    // minNotifyIntervalMs to avoid notification churn on busy logs.
                    if (statusObject.notificationContent.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= minNotifyIntervalMs) {
                            lastNotifyMs = now
                            updateForegroundNotification(mNotificationManager?.updateNotification(
                                title,
                                statusObject.notificationContent,
                                statusObject.notificationBigText,
                                statusObject.notificationPercent,
                                ongoingNotificationID
                            ))
                        }
                    }
                } catch (e: JSONException) {
                    Log.e(tag(), "Error: the offending line: $line")
                    //FLog.e(TAG, "onHandleIntent: error reading json", e)
                }
            }
        } catch (e: InterruptedIOException) {
            FLog.e(tag(), "onHandleIntent: I/O interrupted, stream closed", e)
        } catch (e: IOException) {
            FLog.e(tag(), "onHandleIntent: error reading stdout", e)
        }
        try {
            if (localProcessReference.waitFor() != 0 && failureReason == FAILURE_REASON.NO_FAILURE) {
                failureReason = FAILURE_REASON.RCLONE_ERROR
            }
        } catch (e: InterruptedException) {
            if (failureReason == FAILURE_REASON.NO_FAILURE) failureReason = FAILURE_REASON.RCLONE_ERROR
            Thread.currentThread().interrupt()
            FLog.e(tag(), "onHandleIntent: error waiting for process", e)
        }
    }

    private fun postSync() {
        if (!endNotificationAlreadyPosted.compareAndSet(false, true)) {
            return
        }

        val notificationId = System.currentTimeMillis().toInt()

        var content = mContext.getString(R.string.operation_failed_unknown, mTitle)
        when (if (isStopped) FAILURE_REASON.CANCELLED else failureReason) {
            FAILURE_REASON.NO_FAILURE -> {
                showSuccessNotification(notificationId)
                return
            }
            FAILURE_REASON.CANCELLED -> {
                showCancelledNotification(notificationId)
                return
            }
            FAILURE_REASON.NO_TASK -> {
                content = getString(R.string.operation_failed_notask)
            }
            FAILURE_REASON.CONNECTIVITY_CHANGED -> {
                content = mContext.getString(R.string.operation_failed_data_change, mTitle)
            }
            FAILURE_REASON.NO_UNMETERED -> {
                content = mContext.getString(R.string.operation_failed_no_unmetered, mTitle)
            }
            FAILURE_REASON.NO_CONNECTION -> {
                content = mContext.getString(R.string.operation_failed_no_connection, mTitle)
            }
            FAILURE_REASON.RCLONE_ERROR -> {
                content = mContext.getString(R.string.operation_failed_unknown_rclone_error, mTitle)
            }
        }
        showFailNotification(notificationId, content)
    }

    private fun retryAction(notificationId: Int): PendingIntent? {
        val type = inputData.getString(EPHEMERAL_TYPE)
        // These operations consume temporary inputs or can partially change source paths.
        if (type != Type.UPLOAD.name && type != Type.DOWNLOAD.name) return null
        if (inputData.getString(BATCH_MANIFEST) != null || inputData.getBoolean(DELETE_STAGED_UPLOAD, false)) {
            return null
        }
        return SyncRestartAction.pendingIntent(mContext, id, inputData, notificationId)
    }

    private fun showCancelledNotification(notificationId: Int) {
        SyncLog.info(mContext, mTitle, mContext.getString(R.string.operation_failed_cancelled))
        // The title inside the notification is the type-specific serviceCancelled string
        // ("Delete cancelled" etc.); the content names the operation instead of the misleading
        // generic "Sync was cancelled" that was shown for every worker type.
        mNotificationManager?.showCancelledNotification(
            mTitle,
            mTitle,
            notificationId,
            retryAction(notificationId)
        )
    }

    private fun showSuccessNotification(notificationId: Int) {
        //Todo: Show sync-errors in notification. Also see line 169
        //Todo: This should be context dependend on the type. It is currently not!


        var message = if (inputData.getString(BATCH_MANIFEST) != null) {
            val plural = if (inputData.getString(EPHEMERAL_TYPE) == Type.UPLOAD.name) {
                R.plurals.worker_upload_success_message
            } else {
                R.plurals.worker_download_success_message
            }
            val transferred = statusObject.getTransfers()
            mContext.resources.getQuantityString(plural, transferred, transferred.toString())
        } else {
            mNotificationManager?.generateSuccessMessage(statusObject, getCurrentFile()) ?: "error"
        }

        mNotificationManager?.showSuccessNotification(
            mTitle,
            message,
            notificationId
        )

        message += """
                        
        Est. Speed: ${statusObject.getEstimatedAverageSpeed()}
        Avg. Speed: ${statusObject.getLastItemAverageSpeed()}
                        """.trimIndent()
        //SyncLog.info(mContext, mContext.getString(R.string.operation_success, mTitle), message)
    }

    private fun showFailNotification(notificationId: Int, content: String, wasCancelled: Boolean = false) {
        var text = content
        //Todo: check if we should also add errors on success
        statusObject.printErrors()
        val errors = statusObject.getAllErrorMessages()
        if (errors.isNotEmpty()) {
            text += """
                        
                        
                        
                        ${statusObject.getAllErrorMessages()}
                        """.trimIndent()
        }

        var notifyTitle = mContext.getString(R.string.operation_failed)
        if (wasCancelled) {
            notifyTitle = mContext.getString(R.string.operation_failed_cancelled)
        }
        SyncLog.error(mContext, notifyTitle, "$mTitle: $text")
        mNotificationManager?.showFailedNotification(
            mTitle,
            text,
            notificationId,
            retryAction(notificationId)
        )
    }

    private fun preconditionsMet(): Boolean {
        val wifiOnly = mPreferences.getBoolean(mContext.getString(R.string.pref_key_wifi_only_transfers), false)
        val connection = WifiConnectivitiyUtil.dataConnection(this.applicationContext)
        if (wifiOnly && connection === WifiConnectivitiyUtil.Connection.METERED) {
            failureReason = FAILURE_REASON.NO_UNMETERED
            return false
        } else if (connection === WifiConnectivitiyUtil.Connection.DISCONNECTED || connection === WifiConnectivitiyUtil.Connection.NOT_AVAILABLE) {
            failureReason = FAILURE_REASON.NO_CONNECTION
            return false
        }

        return true
    }

    private fun sendUploadFinishedBroadcast(remote: String, path: String?, path2: String? = null) {
        val cacheManager = de.schuelken.cloudbridge.cache.CacheManager.getInstance(mContext)
        cacheManager.invalidateDirectory(remote, path)
        if (path2 != null) {
            cacheManager.invalidateDirectory(remote, path2)
        }
        val intent = Intent()
        intent.action = getString(R.string.background_service_broadcast)
        intent.putExtra(getString(R.string.background_service_broadcast_data_remote), remote)
        intent.putExtra(getString(R.string.background_service_broadcast_data_path), path)
        intent.putExtra(getString(R.string.background_service_broadcast_data_path2), path2)
        LocalBroadcastManager.getInstance(mContext).sendBroadcast(intent)
    }

    // Creates an instance of ForegroundInfo which can be used to update the
    // ongoing notification.
    private fun updateForegroundNotification(notification: Notification?) {
        notification?.let {
            try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ForegroundInfo(ongoingNotificationID, it, FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                } else {
                    ForegroundInfo(ongoingNotificationID, it)
                }
                setForegroundAsync(info)
            } catch (e: Exception) {
                FLog.w(tag(), "Failed to update foreground notification", e)
            }
        }
    }


    private fun log(message: String) {
        FLog.e(tag(), "EphemeralWorker: $message")
    }

    private fun getString(@StringRes resId: Int?): String {
        return if (resId == null) {
            "Error"
        } else {
            mContext.getString(resId)
        }
    }

    private fun registerBroadcastReceivers() {
        val intentFilter = IntentFilter()
        intentFilter.addAction(WifiManager.SUPPLICANT_CONNECTION_CHANGE_ACTION)
        mContext.registerReceiver(connectivityChangeBroadcastReceiver, intentFilter)
    }

    private val connectivityChangeBroadcastReceiver: BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (endNotificationAlreadyPosted.get()) {
                    return
                }
                val wifiOnly = mPreferences.getBoolean(mContext.getString(R.string.pref_key_wifi_only_transfers), false)
                if (!wifiOnly) {
                    return
                }
                if (intent.action == WifiManager.SUPPLICANT_CONNECTION_CHANGE_ACTION) {
                    val connected = intent.getBooleanExtra(WifiManager.EXTRA_NEW_STATE, true)
                    if (!connected) {
                        val connection = WifiConnectivitiyUtil.dataConnection(context.applicationContext)
                        if (connection != WifiConnectivitiyUtil.Connection.CONNECTED) {
                            failureReason = FAILURE_REASON.CONNECTIVITY_CHANGED
                            rcloneProcess.stop()
                        }
                    }
                }
            }
        }

    private fun getFileitemFromParcel(key: String): FileItem {

        val sourceParcelByteArray = inputData.getByteArray(key)
        if(sourceParcelByteArray == null){
            log("No valid target was passed!")
            throw NullPointerException("The passed FileItem was null. We cannot continue!")
        }

        val parcel = Parcel.obtain()
        try {
            parcel.unmarshall(sourceParcelByteArray, 0, sourceParcelByteArray.size)
            parcel.setDataPosition(0)
            return FileItem.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }

    private fun getRemoteitemFromParcel(key: String): RemoteItem? {

        val sourceParcelByteArray = inputData.getByteArray(key)
        if(sourceParcelByteArray == null){
            log("No valid target was passed!")
            return null
        }

        val parcel = Parcel.obtain()
        try {
            parcel.unmarshall(sourceParcelByteArray, 0, sourceParcelByteArray.size)
            parcel.setDataPosition(0)
            return RemoteItem.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }

    private fun getCurrentFile(): FileItem {
        return when(Type.valueOf(inputData.getString(EPHEMERAL_TYPE)?:Type.DOWNLOAD.name)){
            Type.DOWNLOAD -> {
                getFileitemFromParcel(DOWNLOAD_SOURCE)
            }
            Type.UPLOAD -> {
                val pathAndName = inputData.getString(UPLOAD_FILE) ?: ""
                val name = pathAndName.substring(pathAndName.lastIndexOf("/")+1, pathAndName.length)
                val path = pathAndName.substring(0, pathAndName.lastIndexOf("/")+1)
                val localFile = File(pathAndName)
                val size = localFile.length()
                val rfc3339 = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.getDefault())
                rfc3339.timeZone = TimeZone.getTimeZone("UTC")
                val modTime = rfc3339.format(Date(localFile.lastModified()))
                val dotIndex = name.lastIndexOf('.')
                val mimeType = if (dotIndex >= 0 && dotIndex < name.length - 1) {
                    val extension = name.substring(dotIndex + 1).lowercase()
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
                } else {
                    "application/octet-stream"
                }
                FileItem(
                        RemoteItem("", ""),
                        path,
                        name,
                        size,
                        modTime,
                        mimeType,
                        false,
                        false)
            }
            Type.MOVE -> {
                getFileitemFromParcel(MOVE_FILE)
            }
            Type.DELETE -> {
                val first = sDeleteEntries.firstOrNull()
                    ?: throw NullPointerException("No delete entry was passed. We cannot continue!")
                FileItem(
                        RemoteItem("", ""),
                        first.path,
                        first.name,
                        0,
                        "",
                        "",
                        first.isDir,
                        false)
            }
        }
    }
}

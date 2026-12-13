package ca.pkay.rcloneexplorer.BroadcastReceivers;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ca.pkay.rcloneexplorer.Database.DatabaseHandler;
import ca.pkay.rcloneexplorer.Items.Trigger;
import ca.pkay.rcloneexplorer.Services.TriggerService;
import ca.pkay.rcloneexplorer.util.FLog;
import ca.pkay.rcloneexplorer.workmanager.SyncManager;

public class TriggerReceiver extends BroadcastReceiver {

    private static final String TAG = "TriggerReceiver";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    @Override
    public void onReceive(Context context, Intent intent) {
        FLog.d(TAG, "Received Intent");
        if (context == null || intent == null || intent.getAction() == null) {
            return;
        }
        if (TriggerService.TRIGGER_RECIEVE.equals(intent.getAction())) {
            final long triggerId = intent.getLongExtra(TriggerService.TRIGGER_ID, -1);
            FLog.d(TAG, "Start Trigger: " + triggerId);
            if (triggerId == -1) {
                return;
            }

            final Context appContext = context.getApplicationContext();
            final PendingResult pendingResult = goAsync();
            EXECUTOR.execute(() -> {
                try {
                    DatabaseHandler dbHandler = new DatabaseHandler(appContext);
                    Trigger trigger = dbHandler.getTrigger(triggerId);
                    if (trigger == null) {
                        return;
                    }
                    if (TriggerService.shouldRunToday(trigger)) {
                        new SyncManager(appContext).queue(trigger);
                    }
                    if (trigger.getType() == Trigger.TRIGGER_TYPE_SCHEDULE) {
                        new TriggerService(appContext).queueSingleTrigger(trigger);
                    }
                } catch (Exception e) {
                    FLog.e(TAG, "Failed to process trigger " + triggerId, e);
                } finally {
                    pendingResult.finish();
                }
            });
        }
    }

}

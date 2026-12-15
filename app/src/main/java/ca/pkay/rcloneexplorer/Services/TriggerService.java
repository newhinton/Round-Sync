package ca.pkay.rcloneexplorer.Services;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.preference.PreferenceManager;

import java.util.Calendar;
import java.util.TimeZone;

import ca.pkay.rcloneexplorer.BroadcastReceivers.TriggerReceiver;
import ca.pkay.rcloneexplorer.Database.DatabaseHandler;
import ca.pkay.rcloneexplorer.Items.Trigger;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.notifications.AppErrorNotificationManager;
import ca.pkay.rcloneexplorer.util.PermissionManager;
import ca.pkay.rcloneexplorer.workmanager.SyncManager;

public class TriggerService extends Service {

    private DatabaseHandler dbHandler;
    private Context context;

    public static String TRIGGER_RECIEVE = "TRIGGER_RECIEVE";
    public static String TRIGGER_ID = "TRIGGER_ID";

    public static String CHANNEL_ID = "CHANNEL_ID";
    public static int SERVICE_NOTIFICATION_ID = 42;

    //Required for Servicecall
    public TriggerService() {}

    public TriggerService(Context c) {
        this.dbHandler = new DatabaseHandler(c);
        this.context = c;
    }

    public void queueTrigger(){
        for(Trigger t : dbHandler.getAllTrigger()){
            queueSingleTrigger(t);
        }
    }

    public void queueSingleTrigger(Trigger trigger){
        if(trigger.getType() == Trigger.TRIGGER_TYPE_SCHEDULE) {
            queueSingleScheduleTrigger(trigger);
        } else {
            queueSingleIntervalTrigger(trigger);
        }

    }

    @SuppressLint("ScheduleExactAlarm") // this is caught by the PermissionManager itself
    private void queueSingleScheduleTrigger(Trigger trigger){
        if(trigger.isEnabled()){
            long timeToTrigger = nextScheduleTime(System.currentTimeMillis(), trigger.getTime(), TimeZone.getDefault());

            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = getIntent(trigger.getId());
            am.cancel(pi);

            SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
            boolean allowWhileIdle = sharedPreferences.getBoolean(context.getString(R.string.shared_preferences_allow_sync_trigger_while_idle), false);

            if((new PermissionManager(context)).grantedAlarms()) {
                if (allowWhileIdle) {
                    am.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            timeToTrigger,
                            pi
                    );
                } else {
                    am.setExact(
                            AlarmManager.RTC_WAKEUP,
                            timeToTrigger,
                            pi
                    );
                }
            } else {
                new AppErrorNotificationManager(context).showNotification();
            }
        }
    }

    static long nextScheduleTime(long now, int minuteOfDay, TimeZone zone) {
        Calendar day = Calendar.getInstance(zone);
        day.setTimeInMillis(now);
        Calendar today = (Calendar) day.clone();
        setScheduleTime(today, minuteOfDay);
        if (today.getTimeInMillis() > now) {
            return today.getTimeInMillis();
        }

        // Advance the calendar date, then set the requested time again. A civil day can be
        // 23 or 25 hours, and a time skipped by DST today can exist normally tomorrow.
        day.add(Calendar.DAY_OF_MONTH, 1);
        setScheduleTime(day, minuteOfDay);
        return day.getTimeInMillis();
    }

    private static void setScheduleTime(Calendar day, int minuteOfDay) {
        day.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
        day.set(Calendar.MINUTE, minuteOfDay % 60);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
    }

    private void queueSingleIntervalTrigger(Trigger trigger){
        if(trigger.isEnabled()){

            int intervalMillis = trigger.getTime() * 60 * 1000;
            long timeToTrigger = System.currentTimeMillis();

            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = getIntent(trigger.getId());
            am.cancel(pi);
            am.setInexactRepeating(
                    AlarmManager.RTC_WAKEUP,
                    timeToTrigger+intervalMillis,
                    intervalMillis,
                    pi
            );
        }
    }

    public void cancelTrigger(long triggerID){
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        am.cancel(getIntent(triggerID));
    }

    public static boolean shouldRunToday(Trigger trigger) {
        //account for monday beeing 1 and sunday beeing 0. Therefor we need to offset by 2
        int day = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 2;

        //check for sundays. Calendar starts with sunday.
        if (day == -1) {
            return trigger.isEnabledAtDay(6);
        } else {
            return trigger.isEnabledAtDay(day);
        }
    }

    private void startTask(Trigger trigger){
        if (!shouldRunToday(trigger)) {
            return;
        }

        SyncManager sm = new SyncManager(this.context);
        sm.queue(trigger);
    }

    private PendingIntent getIntent(long triggerId){
        Intent i = new Intent(context, TriggerReceiver.class);
        i.setAction(TRIGGER_RECIEVE);
        i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra(TRIGGER_ID, triggerId);

        // Todo: Beacause of the long to int cast, this may fail when the user has more than Integer.MAX tasks.
        return PendingIntent.getBroadcast(context, (int) triggerId, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        createNotification();
        if (intent == null || !TRIGGER_RECIEVE.equals(intent.getAction())) {
            stopForeground(true);
            stopSelf(startId);
            return Service.START_NOT_STICKY;
        }
        long id = intent.getLongExtra(TRIGGER_ID, -1);
        if (id == -1) {
            stopForeground(true);
            stopSelf(startId);
            return Service.START_NOT_STICKY;
        }
        this.dbHandler = new DatabaseHandler(getBaseContext());
        this.context = getBaseContext();
        Trigger t = dbHandler.getTrigger(id);

        // this can happen if the trigger was scheduled, but then deleted.
        if(t == null) {
            stopForeground(true);
            stopSelf(startId);
            return Service.START_NOT_STICKY;
        }

        startTask(t);
        queueSingleTrigger(t);
        stopForeground(true);
        stopSelf(startId);
        return Service.START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotification(){
        createNotificationChannel();
        Notification notification;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            notification = new Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle(getText(R.string.notification_triggerservice_title))
                    .setContentText(getText(R.string.notification_triggerservice_description))
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .build();
        } else {
            NotificationCompat.Builder notificationBuilder = new NotificationCompat.Builder(this)
                    .setContentTitle(getText(R.string.notification_triggerservice_title))
                    .setContentText(getText(R.string.notification_triggerservice_description))
                    .setSmallIcon(R.drawable.ic_launcher_foreground);
            notification = notificationBuilder.build();
        }
        startForeground(SERVICE_NOTIFICATION_ID, notification);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_triggerservice_title),
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription(getString(R.string.notification_triggerservice_description));

            NotificationManager notificationManager = getSystemService(NotificationManager.class);
            notificationManager.createNotificationChannel(channel);
        }
    }

}

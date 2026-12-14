package ca.pkay.rcloneexplorer.RecyclerViewAdapters;


import static ca.pkay.rcloneexplorer.workmanager.SyncWorker.EXTRA_TASK_ID;
import static ca.pkay.rcloneexplorer.workmanager.SyncWorker.TASK_SYNC_ACTION;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import ca.pkay.rcloneexplorer.Activities.MainActivity;
import ca.pkay.rcloneexplorer.Activities.TaskActivity;
import ca.pkay.rcloneexplorer.Database.DatabaseHandler;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.Items.SyncDirectionObject;
import ca.pkay.rcloneexplorer.Items.Task;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.workmanager.SyncManager;

public class TasksRecyclerViewAdapter extends RecyclerView.Adapter<TasksRecyclerViewAdapter.ViewHolder>{

    private static final String clipboardID = "rclone_explorer_task_id";

    private List<Task> tasks;
    private View view;
    private final Context context;


    public TasksRecyclerViewAdapter(List<Task> tasks, Context context) {
        this.tasks = tasks;
        this.context = context;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        view = LayoutInflater.from(parent.getContext()).inflate(R.layout.fragment_tasks_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull final ViewHolder holder, final int position) {
        final Task selectedTask = tasks.get(position);
        String remoteName = selectedTask.getTitle();

        holder.taskName.setText(remoteName);

        RemoteItem remote = new RemoteItem(selectedTask.getRemoteId(), String.valueOf(selectedTask.getRemoteType()));

        holder.taskIcon.setImageDrawable(AppCompatResources.getDrawable(context, remote.getRemoteIcon(selectedTask.getRemoteType())));

        int direction = selectedTask.getDirection();

        // Reset to/from labels each bind; the bisync branch overrides them, and RecyclerView recycles views.
        holder.to.setText(this.context.getString(R.string.task_item_label_to));
        holder.from.setText(this.context.getString(R.string.task_item_label_from));

        if(direction == SyncDirectionObject.SYNC_LOCAL_TO_REMOTE || direction == SyncDirectionObject.COPY_LOCAL_TO_REMOTE){
            holder.fromPath.setText(selectedTask.getLocalPath());
            holder.toPath.setText(remotePath(selectedTask.getRemoteId(), selectedTask.getRemotePath()));
        }

        if(direction == SyncDirectionObject.SYNC_REMOTE_TO_LOCAL || direction == SyncDirectionObject.COPY_REMOTE_TO_LOCAL){
            holder.fromPath.setText(remotePath(selectedTask.getRemoteId(), selectedTask.getRemotePath()));
            holder.toPath.setText(selectedTask.getLocalPath());
        }

        if(direction == SyncDirectionObject.SYNC_REMOTE_TO_REMOTE || direction == SyncDirectionObject.COPY_REMOTE_TO_REMOTE){
            holder.fromPath.setText(remotePath(selectedTask.getRemoteId(), selectedTask.getRemotePath()));
            holder.toPath.setText(remotePath(selectedTask.getRemoteId2(), selectedTask.getRemotePath2()));
        }

        if(direction == SyncDirectionObject.SYNC_BIDIRECTIONAL || direction == SyncDirectionObject.SYNC_BIDIRECTIONAL_INITIAL){
            holder.fromPath.setText(remotePath(selectedTask.getRemoteId(), selectedTask.getRemotePath()));
            holder.toPath.setText(selectedTask.getLocalPath());

            holder.to.setText(this.context.getString(R.string.task_item_label_to_bisync));
            holder.from.setText(this.context.getString(R.string.task_item_label_from_bisync));
        }

        switch (direction){
            case SyncDirectionObject.COPY_LOCAL_TO_REMOTE:
            case SyncDirectionObject.COPY_REMOTE_TO_LOCAL:
            case SyncDirectionObject.COPY_REMOTE_TO_REMOTE:
                holder.taskSyncDirection.setText(view.getResources().getString(R.string.copy));
                break;
            case SyncDirectionObject.SYNC_BIDIRECTIONAL_INITIAL:
            case SyncDirectionObject.SYNC_BIDIRECTIONAL:
                holder.taskSyncDirection.setText(view.getResources().getString(R.string.bisync));
                break;
            default:
                holder.taskSyncDirection.setText(view.getResources().getString(R.string.sync));
                break;
        }

        holder.fileOptions.setOnClickListener(v-> {
            showFileMenu(v, selectedTask);
        });

    }

    public void addTask(Task data) {
        tasks.add(data);
        notifyItemInserted(tasks.size() - 1);
    }

    public void setList(ArrayList<Task> data) {
        tasks = data;
        notifyDataSetChanged();
    }

    private void startTask(Task task){
        SyncManager sm = new SyncManager(context);
        sm.queue(task);
    }

    private void editTask(Task task) {
        Intent intent = new Intent(context, TaskActivity.class);
        intent.putExtra(TaskActivity.ID_EXTRA, task.getId());
        context.startActivity(intent);
    }

    private void copyTask(Task task) {
        Task copy = new Task(0);
        copy.setTitle(task.getTitle() + context.getString(R.string.task_copy_suffix));
        copy.setRemoteId(task.getRemoteId());
        copy.setRemoteType(task.getRemoteType());
        copy.setRemotePath(task.getRemotePath());
        copy.setLocalPath(task.getLocalPath());
        copy.setRemoteId2(task.getRemoteId2());
        copy.setRemoteType2(task.getRemoteType2());
        copy.setRemotePath2(task.getRemotePath2());
        copy.setDirection(task.getDirection());
        copy.setMd5sum(task.getMd5sum());
        copy.setWifionly(task.getWifionly());
        copy.setFilterId(task.getFilterId());
        copy.setDeleteExcluded(task.getDeleteExcluded());
        copy.setOnFailFollowup(task.getOnFailFollowup());
        copy.setOnSuccessFollowup(task.getOnSuccessFollowup());
        copy.setTransfers(task.getTransfers());
        Task newTask = (new DatabaseHandler(context)).createTask(copy, false);
        tasks.add(newTask);
        notifyItemInserted(tasks.size() - 1);
    }

    public void removeItem(Task task) {
        int index = tasks.indexOf(task);
        if (index >= 0) {
            tasks.remove(index);
            notifyItemRemoved(index);
        }
    }

    @Override
    public int getItemCount() {
        if (tasks == null) {
            return 0;
        }
        return tasks.size();
    }

    private void showFileMenu(View view, final Task task) {
        PopupMenu popupMenu = new PopupMenu(context, view);
        popupMenu.getMenuInflater().inflate(R.menu.task_item_menu, popupMenu.getMenu());
        androidx.core.view.MenuCompat.setGroupDividerEnabled(popupMenu.getMenu(), true);
        popupMenu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case R.id.action_start_task:
                    startTask(task);
                    break;
                case R.id.action_edit_task:
                    editTask(task);
                    break;
                case R.id.action_copy_task:
                    copyTask(task);
                    break;
                case R.id.action_delete_task:
                    new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog)
                            .setTitle(R.string.delete)
                            .setMessage(context.getString(R.string.name_will_be_deleted, task.getTitle()))
                            .setPositiveButton(R.string.delete, (dialog, which) -> {
                                new DatabaseHandler(context).deleteTask(task.getId());
                                removeItem(task);
                            })
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                    break;
                case R.id.action_copy_id_task:
                    String id = String.valueOf(task.getId());
                    ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    ClipData clip = ClipData.newPlainText(clipboardID, id);
                    clipboard.setPrimaryClip(clip);
                    Toast.makeText(context, context.getResources().getString(R.string.task_copied_id_to_clipboard, id), Toast.LENGTH_SHORT).show();
                    break;
                case R.id.action_add_to_home_screen:
                    if (android.os.Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        createShortcut(context, task);
                    }
                    break;
                default:
                    return false;
            }
            return true;
        });
        popupMenu.show();
    }

    /** Remote locations are rendered in rclone notation (remote:path); local paths stay as-is. */
    private static String remotePath(String remoteId, String path) {
        return remoteId + ":" + path;
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {

        final View view;
        final ImageView taskIcon;
        final TextView taskName;
        final TextView to;
        final TextView from;
        final TextView toPath;
        final TextView fromPath;
        final ImageButton fileOptions;
        final TextView taskSyncDirection;

        ViewHolder(View itemView) {
            super(itemView);
            this.view = itemView;
            this.taskIcon = view.findViewById(R.id.taskIcon);
            this.taskName = view.findViewById(R.id.taskName);
            this.to = view.findViewById(R.id.toLabel);
            this.from = view.findViewById(R.id.fromLabel);
            this.toPath = view.findViewById(R.id.toPath);
            this.fromPath = view.findViewById(R.id.fromPath);
            this.taskSyncDirection = view.findViewById(R.id.task_sync_direction);
            this.fileOptions = view.findViewById(R.id.file_options);
        }
    }

    private static void createShortcut(Context c, Task task) {
        Intent intent = new Intent(TASK_SYNC_ACTION, Uri.EMPTY, c, MainActivity.class);
        intent.setAction(TASK_SYNC_ACTION);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra(EXTRA_TASK_ID, task.getId());
        intent.putExtra(MainActivity.EXTRA_TASK_SHORTCUT_TOKEN, MainActivity.getOrCreateTaskShortcutToken(c));

        String id = String.valueOf(task.getTitle()+task.getLocalPath()+task.getRemotePath()+task.getDirection());
        ShortcutInfoCompat shortcut = new ShortcutInfoCompat.Builder(c, id)
                .setShortLabel(task.getTitle())
                .setLongLabel(task.getRemotePath())
                .setIcon(IconCompat.createWithResource(c, R.drawable.ic_twotone_rounded_cloud_sync_24))
                .setIntent(intent)
                .build();

        ShortcutManagerCompat.requestPinShortcut(c, shortcut, null);

    }

}

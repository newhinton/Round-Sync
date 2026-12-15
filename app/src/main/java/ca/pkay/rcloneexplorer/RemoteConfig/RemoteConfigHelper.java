package ca.pkay.rcloneexplorer.RemoteConfig;

import android.content.Context;
import android.os.Environment;
import android.util.Log;
import android.widget.Toast;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.util.FLog;
import io.github.x0b.safdav.file.SafConstants;

import java.util.ArrayList;

public class RemoteConfigHelper {

    public static String getRemotePath(String path, RemoteItem selectedRemote) {
        String remotePath;
        if (selectedRemote.isRemoteType(RemoteItem.LOCAL)) {
            if (path.equals("//" + selectedRemote.getName())) {
                remotePath = Environment.getExternalStorageDirectory().getAbsolutePath() + "/";
            } else {
                remotePath = Environment.getExternalStorageDirectory().getAbsolutePath() + "/" + path;
            }
        } else {
            if (path.equals("//" + selectedRemote.getName())) {
                remotePath = selectedRemote.getName() + ":";
            } else {
                remotePath = selectedRemote.getName() + ":" + path;
            }
        }
        return remotePath;
    }

    public static boolean updateAndWait(Context context, ArrayList<String> options) {
        Rclone rclone = new Rclone(context);
        Process process = rclone.configUpdate(options);
        return rcloneRun(process, context, R.string.remote_update_success);
    }

    public static boolean setupAndWait(Context context, ArrayList<String> options) {
        Rclone rclone = new Rclone(context);
        Process process = rclone.configCreate(options);
        return rcloneRun(process, context, R.string.remote_creation_success);
    }

    private static boolean rcloneRun(Process process, Context context, int successMessage) {
        if (null == process) {
            Toast.makeText(context, context.getString(R.string.error_creating_remote), Toast.LENGTH_SHORT).show();
            return false;
        }
        
        // Drain stdout and stderr in background daemon threads to prevent pipe buffer deadlocks
        Thread outputReader = new Thread(() -> {
            try (java.io.InputStream input = process.getInputStream()) {
                byte[] buffer = new byte[4096];
                while (input.read(buffer) != -1) {
                    // discard stdout
                }
            } catch (java.io.IOException e) {
                Log.e("RemoteConfigHelper", "Error reading stdout", e);
            }
        }, "rclone-config-stdout");
        outputReader.setDaemon(true);
        outputReader.start();

        final StringBuilder errorOutput = new StringBuilder();
        Thread errorReader = new Thread(() -> {
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(process.getErrorStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    errorOutput.append(line).append("\n");
                }
            } catch (java.io.IOException e) {
                Log.e("RemoteConfigHelper", "Error reading stderr", e);
            }
        }, "rclone-config-stderr");
        errorReader.setDaemon(true);
        errorReader.start();

        int exitCode;
        while (true) {
            try {
                exitCode = process.waitFor();
                break;
            } catch (InterruptedException e) {
                try {
                    exitCode = process.exitValue();
                    break;
                } catch (IllegalThreadStateException ignored) {}
            }
        }

        // Wait for stream readers to finish
        try {
            outputReader.join(1000);
            errorReader.join(1000);
        } catch (InterruptedException ignored) {}
        
        if (0 != exitCode) {
            FLog.e("RemoteConfigHelper", "rclone config command failed with exit code: %d", exitCode);
            Toast.makeText(context, context.getString(R.string.error_creating_remote), Toast.LENGTH_SHORT).show();
            return false;
        }

        Toast.makeText(context, successMessage, Toast.LENGTH_SHORT).show();
        return true;
    }

    public static void enableSaf(Context context) {
        ArrayList<String> options = new ArrayList<>();
        options.add(SafConstants.SAF_REMOTE_NAME);
        options.add("webdav");
        options.add("url");
        options.add(SafConstants.SAF_REMOTE_URL);
        setupAndWait(context, options);
    }
}

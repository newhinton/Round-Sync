package ca.pkay.rcloneexplorer.Activities;

import static ca.pkay.rcloneexplorer.util.ActivityHelper.tryStartService;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.BadParcelableException;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.IntentCompat;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.List;

import ca.pkay.rcloneexplorer.BuildConfig;
import ca.pkay.rcloneexplorer.Dialogs.Dialogs;
import ca.pkay.rcloneexplorer.Dialogs.LoadingDialog;
import ca.pkay.rcloneexplorer.Fragments.ShareFragment;
import ca.pkay.rcloneexplorer.Fragments.ShareRemotesFragment;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.RuntimeConfiguration;
import ca.pkay.rcloneexplorer.util.ActivityHelper;
import ca.pkay.rcloneexplorer.util.FLog;
import ca.pkay.rcloneexplorer.workmanager.EphemeralTaskManager;

public class SharingActivity extends AppCompatActivity implements ShareRemotesFragment.OnRemoteClickListener,
        ShareFragment.OnShareDestinationSelected {

    private static final String TAG = "SharingActivity";
    private Fragment fragment;
    private List<String> uploadList;
    private volatile boolean isDataReady;
    private boolean uploadQueued;
    private CopyFile copyTask;

    @Override
    protected void onDestroy() {
        if (isDataReady && !uploadQueued && copyTask != null) {
            copyTask.clearStaging();
        }
        super.onDestroy();
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(RuntimeConfiguration.attach(this, newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ActivityHelper.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sharing);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        Rclone rclone = new Rclone(this);
        uploadList = Collections.synchronizedList(new ArrayList<>());

        if (rclone.isConfigEncrypted() || !rclone.isConfigFileCreated() || rclone.getRemotes().isEmpty()) {
            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog);
            builder
                    .setTitle(R.string.app_not_configured)
                    .setMessage(R.string.open_app_to_configure)
                    .setPositiveButton(R.string.ok, (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish())
                    .show();
            return;
        }

        Intent intent = getIntent();
        String action = intent.getAction();
        String type = intent.getType();

        if (Intent.ACTION_SEND.equals(action) && type != null) {
            copyFile(intent);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action) && type != null) {
            copyFiles(intent);
        } else {
            finish();
            return;
        }

        if (isFinishing()) {
            return;
        }

        if (savedInstanceState == null) {
            startRemotesFragment();
        } else {
            fragment = getSupportFragmentManager().findFragmentById(R.id.flFragment);
        }
    }

    @Override
    public void onBackPressed() {
        if (fragment != null && fragment instanceof ShareFragment) {
            if (((ShareFragment)fragment).onBackButtonPressed()) {
                return;
            }
        }
        super.onBackPressed();
    }

    private void startRemotesFragment() {
        fragment = ShareRemotesFragment.newInstance();
        FragmentManager fragmentManager = getSupportFragmentManager();

        for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
            fragmentManager.popBackStack();
        }

        fragmentManager.beginTransaction().replace(R.id.flFragment, fragment).commit();
    }

    @Override
    public void onRemoteClick(RemoteItem remote) {
        startRemote(remote);
    }

    private void startRemote(RemoteItem remoteItem) {
        fragment = ShareFragment.newInstance(remoteItem);
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.replace(R.id.flFragment, fragment);
        transaction.addToBackStack(null);
        transaction.commit();
    }

    @Override
    public void onShareDestinationSelected(RemoteItem remote, String path) {
        new UploadTask(this, remote, path).execute();
    }

    private void copyFile(Intent intent) {
        Uri uri;
        try {
            uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri.class);
        } catch (BadParcelableException | ClassCastException e) {
            FLog.e(TAG, "copyFile: invalid EXTRA_STREAM parcelable", e);
            finish();
            return;
        }
        if (uri == null) {
            finish();
            return;
        }
        isDataReady = false;
        copyTask = new CopyFile(this, uri);
        copyTask.execute();
    }

    private void copyFiles(Intent intent) {
        ArrayList<Uri> uris;
        try {
            uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri.class);
        } catch (BadParcelableException | ClassCastException e) {
            FLog.e(TAG, "copyFiles: invalid EXTRA_STREAM parcelable list", e);
            finish();
            return;
        }
        if (uris == null || uris.isEmpty()) {
            finish();
            return;
        }
        isDataReady = false;
        copyTask = new CopyFile(this, uris);
        copyTask.execute();
    }


    @SuppressLint("StaticFieldLeak")
    private class UploadTask extends AsyncTask<Void, Void, Void> {

        RemoteItem remote;
        String path;
        Context context;
        LoadingDialog loadingDialog;

        UploadTask(Context context, RemoteItem remote, String path) {
            this.context = context;
            this.remote = remote;
            this.path = path;
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            loadingDialog = new LoadingDialog()
                    .setTitle(R.string.loading)
                    .setNegativeButton(R.string.cancel)
                    .setOnNegativeListener(() -> {
                        cancel(true);
                        finish();
                    });
            loadingDialog.show(getSupportFragmentManager(), "loading dialog");
        }

        @Override
        protected Void doInBackground(Void... voids) {
            while (!isDataReady && !isCancelled()) {
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException e) {
                    FLog.e(TAG, "UploadTask/doInBackground: error waiting for data", e);
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            return null;
        }

        @Override
        protected void onCancelled() {
            super.onCancelled();
            Dialogs.dismissSilently(loadingDialog);
            if (!isFinishing() && !isDestroyed()) {
                finish();
            }
        }

        @Override
        protected void onPostExecute(Void aVoid) {
            super.onPostExecute(aVoid);
            Dialogs.dismissSilently(loadingDialog);

            if (isCancelled() || isFinishing() || isDestroyed()) return;
            uploadQueued = true;
            List<String> filesToUpload;
            synchronized (uploadList) {
                filesToUpload = new ArrayList<>(uploadList);
            }
            for (String uploadFile : filesToUpload) {
                EphemeralTaskManager.Companion.queueUpload(this.context, remote, uploadFile, path, true);
            }
            finish();
        }
    }

    @VisibleForTesting
    static boolean isAllowedShareScheme(@Nullable String scheme) {
        return "content".equalsIgnoreCase(scheme);
    }

    @VisibleForTesting
    @Nullable
    static String normalizeAuthority(@Nullable String rawAuthority) {
        if (rawAuthority == null || rawAuthority.isEmpty()) {
            return null;
        }
        int at = rawAuthority.lastIndexOf('@');
        String stripped = at >= 0 ? rawAuthority.substring(at + 1) : rawAuthority;
        return stripped.isEmpty() ? null : stripped.toLowerCase(Locale.ROOT);
    }

    @VisibleForTesting
    static boolean isOwnAuthority(@Nullable String rawAuthority, @NonNull Set<String> ownAuthorities) {
        String normalized = normalizeAuthority(rawAuthority);
        if (normalized == null) {
            return false;
        }
        for (String own : ownAuthorities) {
            if (own != null && normalized.equals(own.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    @VisibleForTesting
    static boolean isResolvedOwnProvider(
            @Nullable String resolvedPackageName,
            int resolvedUid,
            @NonNull String ownPackageName,
            int ownUid) {
        if (resolvedPackageName == null && resolvedUid < 0) {
            return false;
        }
        return ownPackageName.equals(resolvedPackageName) || (resolvedUid >= 0 && resolvedUid == ownUid);
    }

    private boolean isTrustedExternalContentUri(@NonNull Uri uri) {
        String authority = normalizeAuthority(uri.getAuthority());
        if (authority == null) {
            return false;
        }
        Set<String> ownAuthorities = new HashSet<>();
        ownAuthorities.add(BuildConfig.VCP_AUTHORITY);
        ownAuthorities.add(BuildConfig.APPLICATION_ID + ".fileprovider");
        String pkgName = getPackageName();
        ownAuthorities.add(pkgName + ".vcp");
        ownAuthorities.add(pkgName + ".fileprovider");
        PackageManager pm = getPackageManager();
        try {
            PackageInfo pkgInfo = pm.getPackageInfo(pkgName, PackageManager.GET_PROVIDERS);
            if (pkgInfo != null && pkgInfo.providers != null) {
                for (ProviderInfo providerInfo : pkgInfo.providers) {
                    if (providerInfo != null && providerInfo.authority != null) {
                        for (String part : providerInfo.authority.split(";")) {
                            String trimmed = part.trim();
                            if (!trimmed.isEmpty()) {
                                ownAuthorities.add(trimmed);
                            }
                        }
                    }
                }
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        if (isOwnAuthority(authority, ownAuthorities)) {
            return false;
        }
        ProviderInfo resolved = pm.resolveContentProvider(authority, 0);
        if (resolved != null) {
            int resolvedUid = resolved.applicationInfo != null ? resolved.applicationInfo.uid : -1;
            if (isResolvedOwnProvider(resolved.packageName, resolvedUid, pkgName, android.os.Process.myUid())) {
                return false;
            }
        }
        return true;
    }

    @VisibleForTesting
    @SuppressLint("SdCardPath")
    static boolean isInternalPrivatePath(
            @Nullable String canonicalSrc,
            @Nullable String internalDataDir,
            @Nullable String packageName) {
        return isInternalPrivatePath(canonicalSrc, internalDataDir, packageName, null, null);
    }

    @VisibleForTesting
    @SuppressLint("SdCardPath")
    static boolean isInternalPrivatePath(
            @Nullable String canonicalSrc,
            @Nullable String internalDataDir,
            @Nullable String packageName,
            @Nullable String externalFilesDir,
            @Nullable String externalCacheDir) {
        if (canonicalSrc == null || canonicalSrc.isEmpty()
                || internalDataDir == null || internalDataDir.isEmpty()) {
            return true;
        }
        if (canonicalSrc.equals(internalDataDir) || canonicalSrc.startsWith(internalDataDir + File.separator)) {
            return true;
        }
        if (externalFilesDir != null && !externalFilesDir.isEmpty()
                && (canonicalSrc.equals(externalFilesDir) || canonicalSrc.startsWith(externalFilesDir + File.separator))) {
            return true;
        }
        if (externalCacheDir != null && !externalCacheDir.isEmpty()
                && (canonicalSrc.equals(externalCacheDir) || canonicalSrc.startsWith(externalCacheDir + File.separator))) {
            return true;
        }
        if (canonicalSrc.equals("/proc") || canonicalSrc.startsWith("/proc/")) {
            return true;
        }
        if (packageName != null && !packageName.isEmpty()) {
            String dataDataPrefix = "/data/data/" + packageName;
            if (canonicalSrc.equals(dataDataPrefix) || canonicalSrc.startsWith(dataDataPrefix + File.separator)) {
                return true;
            }
            if (canonicalSrc.startsWith("/data/user/") || canonicalSrc.startsWith("/data/user_de/")) {
                String suffix = "/" + packageName;
                int idx = canonicalSrc.indexOf(suffix);
                if (idx > 0 && (idx + suffix.length() == canonicalSrc.length()
                        || canonicalSrc.charAt(idx + suffix.length()) == '/')) {
                    return true;
                }
            }
            String androidDataSegment = "/Android/data/" + packageName;
            int androidDataIdx = canonicalSrc.indexOf(androidDataSegment);
            if (androidDataIdx >= 0 && (androidDataIdx + androidDataSegment.length() == canonicalSrc.length()
                    || canonicalSrc.charAt(androidDataIdx + androidDataSegment.length()) == '/')) {
                return true;
            }
        }
        return false;
    }

    @SuppressLint("StaticFieldLeak")
    private class CopyFile extends AsyncTask<Void, Void, Boolean> {

        private static final String TAG = "SharingActvty/CopyFile";
        private Context context;
        private ArrayList<Uri> uris;
        private final File staging = new File(new File(getCacheDir(), "share_staging"), UUID.randomUUID().toString());
        private boolean duplicateName;

        CopyFile(Context context, Uri uri) {
            this.context = context;
            uris = new ArrayList<>();
            uris.add(uri);
        }

        CopyFile(Context context, ArrayList<Uri> uris) {
            this.context = context;
            this.uris = uris;
        }

        @Override
        protected Boolean doInBackground(Void... voids) {
            boolean success = true;
            if (!staging.mkdirs()) return false;
            for (Uri uri : uris) {
                String fileName;
                if (null == uri || !isAllowedShareScheme(uri.getScheme())) {
                    FLog.w(TAG, "Can't copy uri with disallowed scheme");
                    success = false;
                    continue;
                }

                if ("file".equalsIgnoreCase(uri.getScheme())) {
                    if (uri.getPath() == null || getApplicationInfo() == null || getApplicationInfo().dataDir == null) {
                        FLog.e(TAG, "Copy error: rejected file URI without valid path");
                        success = false;
                        continue;
                    }
                    try {
                        String rawPath = uri.getPath();
                        String canonicalSrc = new File(rawPath).getCanonicalPath();
                        String internalDataDir = new File(getApplicationInfo().dataDir).getCanonicalPath();
                        File extFiles = getExternalFilesDir(null);
                        File extCache = getExternalCacheDir();
                        String externalFilesDir = extFiles != null ? extFiles.getCanonicalPath() : null;
                        String externalCacheDir = extCache != null ? extCache.getCanonicalPath() : null;
                        if (isInternalPrivatePath(rawPath, internalDataDir, getPackageName(), externalFilesDir, externalCacheDir)
                                || isInternalPrivatePath(canonicalSrc, internalDataDir, getPackageName(), externalFilesDir, externalCacheDir)) {
                            FLog.e(TAG, "Copy error: rejected internal file URI");
                            success = false;
                            continue;
                        }
                    } catch (IOException e) {
                        FLog.e(TAG, "Copy error: failed to canonicalize file URI", e);
                        success = false;
                        continue;
                    }
                } else if ("content".equalsIgnoreCase(uri.getScheme())) {
                    if (!isTrustedExternalContentUri(uri)) {
                        FLog.e(TAG, "Copy error: rejected self-owned content URI");
                        success = false;
                        continue;
                    }
                }

                try {
                    fileName = resolveName(uri);
                } catch (SecurityException e) {
                    FLog.e(TAG, "Copy error: permission denied resolving name", e);
                    success = false;
                    continue;
                } catch (RuntimeException e) {
                    FLog.e(TAG, "Copy error: failed to resolve name", e);
                    success = false;
                    continue;
                }
                File outFile = new File(staging, fileName);
                try {
                    if (!outFile.getCanonicalPath().startsWith(staging.getCanonicalPath() + File.separator)) {
                        success = false;
                        continue;
                    }
                    if (!outFile.createNewFile()) {
                        duplicateName = true;
                        success = false;
                        break;
                    }
                } catch (IOException e) {
                    FLog.e(TAG, "Copy error: could not create staged file", e);
                    success = false;
                    continue;
                }
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile), 64 * 1024)) {
                    if (null == in) {
                        outFile.delete();
                        success = false;
                        continue;
                    }
                    uploadList.add(outFile.getAbsolutePath());
                    byte[] buf = new byte[64 * 1024];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                    }
                    out.flush();
                } catch (IOException | SecurityException e) {
                    FLog.e(TAG, "Copy error: ", e);
                    uploadList.remove(outFile.getAbsolutePath());
                    outFile.delete();
                    success = false;
                } catch (RuntimeException e) {
                    FLog.e(TAG, "Copy error: ", e);
                    uploadList.remove(outFile.getAbsolutePath());
                    outFile.delete();
                    success = false;
                }
            }
            if (!success) clearStaging();
            return success;
        }

        private void clearStaging() {
            File[] files = staging.listFiles();
            if (files != null) for (File file : files) file.delete();
            staging.delete();
            uploadList.clear();
        }

        @NonNull
        private String sanitizeFileName(@Nullable String rawName) {
            if (rawName == null) {
                return "unnamed";
            }
            String cleaned = rawName.replace('\\', '/');
            String baseName = new File(cleaned).getName().trim();
            if (baseName.isEmpty() || ".".equals(baseName) || "..".equals(baseName)) {
                return "unnamed";
            }
            return baseName;
        }

        @NonNull
        private String resolveName(@NonNull Uri uri) {
            String[] projection = {OpenableColumns.DISPLAY_NAME};
            try (Cursor cursor = getContentResolver().query(uri, projection, null, null, null)) {
                if (null != cursor && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if(index>=0) {
                        String name = cursor.getString(index);
                        if (null != name) {
                            return sanitizeFileName(name);
                        }
                    }
                }
            }
            List<String> segments = uri.getPathSegments();
            if (segments.size() >= 1) {
                return sanitizeFileName(segments.get(segments.size() - 1));
            }
            return "unnamed";
        }

        @Override
        protected void onPostExecute(Boolean success) {
            super.onPostExecute(success);
            if (isFinishing() || isDestroyed()) {
                clearStaging();
                isDataReady = true;
                return;
            }
            if (!success) {
                Toast.makeText(context, getString(duplicateName ? R.string.share_duplicate_file_name
                        : R.string.error_retrieving_files), Toast.LENGTH_LONG).show();
                finish();
            }
            isDataReady = true;
        }
    }
}

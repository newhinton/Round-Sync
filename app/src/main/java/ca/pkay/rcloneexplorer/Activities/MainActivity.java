package ca.pkay.rcloneexplorer.Activities;

import static ca.pkay.rcloneexplorer.util.ActivityHelper.tryStartActivityForResult;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.BadParcelableException;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.preference.PreferenceManager;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.navigation.NavigationView;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import ca.pkay.rcloneexplorer.AppShortcutsHelper;
import ca.pkay.rcloneexplorer.BuildConfig;
import ca.pkay.rcloneexplorer.Database.json.Importer;
import ca.pkay.rcloneexplorer.workmanager.SessionGuardianScheduler;
import ca.pkay.rcloneexplorer.workmanager.SyncManager;
import ca.pkay.rcloneexplorer.workmanager.SyncWorker;
import ca.pkay.rcloneexplorer.Database.json.SharedPreferencesBackup;
import ca.pkay.rcloneexplorer.Dialogs.Dialogs;
import ca.pkay.rcloneexplorer.Dialogs.InputDialog;
import ca.pkay.rcloneexplorer.Dialogs.LoadingDialog;
import ca.pkay.rcloneexplorer.Fragments.FileExplorerFragment;
import ca.pkay.rcloneexplorer.Fragments.PermissionFragment;
import ca.pkay.rcloneexplorer.Fragments.ProcessesFragment;
import ca.pkay.rcloneexplorer.Fragments.RemotesFragment;
import ca.pkay.rcloneexplorer.Fragments.TasksFragment;
import ca.pkay.rcloneexplorer.Fragments.TriggerFragment;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.RemoteConfig.InternxtReauth;
import ca.pkay.rcloneexplorer.RemoteConfig.RemoteConfigHelper;
import ca.pkay.rcloneexplorer.RuntimeConfiguration;
import ca.pkay.rcloneexplorer.Services.StreamingService;
import ca.pkay.rcloneexplorer.Services.TriggerService;
import ca.pkay.rcloneexplorer.util.ActivityHelper;
import ca.pkay.rcloneexplorer.util.FLog;
import ca.pkay.rcloneexplorer.util.PermissionManager;
import ca.pkay.rcloneexplorer.util.SharedPreferencesUtil;
import de.schuelken.cloudbridge.search.GlobalSearchFragment;
import de.schuelken.cloudbridge.updates.UpdateChecker;
import java9.util.stream.Stream;

public class MainActivity extends AppCompatActivity
        implements NavigationView.OnNavigationItemSelectedListener,
        RemotesFragment.OnRemoteClickListener,
        RemotesFragment.AddRemoteToNavDrawer,
        InputDialog.OnPositive {

    private static final String TAG = "MainActivity";
    public static final String MAIN_ACTIVITY_START_LOG = "MAIN_ACTIVITY_START_LOG";
    public static final String MAIN_ACTIVITY_START_IMPORT = "MAIN_ACTIVITY_START_IMPORT";
    public static final String MAIN_ACTIVITY_START_EXPORT = "MAIN_ACTIVITY_START_EXPORT";
    public static final String MAIN_ACTIVITY_START_REAUTH = "MAIN_ACTIVITY_START_REAUTH";
    public static final String EXTRA_INTERNAL_ACTION_TOKEN = "cb_internal_action_token";
    public static final String INTERNAL_ACTION_TOKEN = UUID.randomUUID().toString();
    public static final String EXTRA_TASK_SHORTCUT_TOKEN = "cb_task_shortcut_token";
    private static final String SHORTCUT_TOKEN_PREFS = "cb_shortcut_tokens";
    private static final String PREF_KEY_TASK_SHORTCUT_TOKEN = "cb_task_shortcut_token_v1";
    private static final int READ_REQUEST_CODE = 42; // code when opening rclone config file
    private static final int REQUEST_PERMISSION_CODE = 62; // code when requesting permissions
    private static final int REQUEST_PERMISSION_CODE_POST_NOTIFICATIONS = 63;
    private static final int SETTINGS_CODE = 71; // code when coming back from settings
    private static final int WRITE_REQUEST_CODE = 81; // code when exporting config
    private final String FILE_EXPLORER_FRAGMENT_TAG = "ca.pkay.rcexplorer.MAIN_ACTIVITY_FILE_EXPLORER_TAG";
    private NavigationView navigationView;
    private DrawerLayout drawer;
    private Rclone rclone;
    private Fragment fragment;
    private Context context;
    private HashMap<Integer, RemoteItem> drawerPinnedRemoteIds;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        ActivityHelper.applyTheme(this);
        super.onCreate(savedInstanceState);

        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        boolean allPermissionsGranted = (new PermissionManager(this)).hasAllRequiredPermissions();
        boolean completedIntroOnce = OnboardingActivity.Companion.completedIntro(this);
        if(!allPermissionsGranted || !completedIntroOnce) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }


        context = this;
        drawerPinnedRemoteIds = new HashMap<>();
        setContentView(R.layout.activity_main);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        ActionBar actionbar = getSupportActionBar();
        if (actionbar != null) {
            actionbar.setDisplayHomeAsUpEnabled(true);
            actionbar.setHomeAsUpIndicator(R.drawable.ic_menu);
            actionbar.setHomeActionContentDescription(R.string.open_navigation_drawer);
        }

        drawer = findViewById(R.id.drawer_layout);
        navigationView = findViewById(R.id.nav_view);
        navigationView.setNavigationItemSelectedListener(this);

        rclone = new Rclone(this);

        findViewById(R.id.locked_config_btn).setOnClickListener(v -> askForConfigPassword());

        Intent intent = getIntent();
        Bundle bundle = intent.getExtras();

        int lastVersionCode = sharedPreferences.getInt(getString(R.string.pref_key_version_code), -1);
        String lastVersionName = sharedPreferences.getString(getString(R.string.pref_key_version_name), "");
        int currentVersionCode = BuildConfig.VERSION_CODE / 10; // drop ABI flag digit
        String currentVersionName = BuildConfig.VERSION_NAME;
        boolean isVersionUpgrade = lastVersionCode < currentVersionCode || !lastVersionName.equals(currentVersionName);

        boolean configEncrypted = rclone.isConfigEncrypted();
        if (configEncrypted) {
            if (isVersionUpgrade) {
                SharedPreferences.Editor editor = sharedPreferences.edit();
                editor.putInt(getString(R.string.pref_key_version_code), currentVersionCode);
                editor.putString(getString(R.string.pref_key_version_name), currentVersionName);
                editor.apply();
            }
            askForConfigPassword();
        } else if (isVersionUpgrade) {
            if (lastVersionCode == 9) {
                AppShortcutsHelper.removeAllAppShortcuts(this);
                AppShortcutsHelper.populateAppShortcuts(this, rclone.getRemotes());
            }

            startRemotesFragment();

            SharedPreferences.Editor editor = sharedPreferences.edit();
            editor.putInt(getString(R.string.pref_key_version_code), currentVersionCode);
            editor.putString(getString(R.string.pref_key_version_name), currentVersionName);
            editor.apply();
        } else if (savedInstanceState != null) {
            if (!restoreVisibleDestination()) {
                startRemotesFragment();
            }
        } else {
            boolean hasShortcutRemote = false;
            String remoteName = null;
            if (bundle != null) {
                try {
                    if (bundle.containsKey(AppShortcutsHelper.APP_SHORTCUT_REMOTE_NAME)) {
                        hasShortcutRemote = true;
                        remoteName = bundle.getString(AppShortcutsHelper.APP_SHORTCUT_REMOTE_NAME);
                    }
                } catch (BadParcelableException e) {
                    FLog.w(TAG, "Invalid intent extras", e);
                } catch (RuntimeException e) {
                    FLog.w(TAG, "Error reading intent extras", e);
                }
            }
            if (hasShortcutRemote) {
                RemoteItem remoteItem = rclone.getRemoteItemFromName(remoteName);
                if (remoteItem != null) {
                    AppShortcutsHelper.reportAppShortcutUsage(this, remoteItem.getName());
                    startRemote(remoteItem, false);
                } else {
                    Toast.makeText(this, getString(R.string.remote_not_found), Toast.LENGTH_SHORT).show();
                    finish();
                }
            } else {
                startRemotesFragment();
            }
        }

        if (!configEncrypted) {
            if (savedInstanceState == null) {
                handleIntentAction(intent);
            }
            pinRemotesToDrawer();
            new TriggerService(context).queueTrigger();
        }
        updatePermissionFragmentVisibility();

        // Schedule Session Guardian Worker for proactive session health monitoring
        ca.pkay.rcloneexplorer.workmanager.SessionGuardianScheduler.schedule(this);

        (new UpdateChecker(this)).schedule();
    }

    /**
     * Dispatches intent actions handled outside the normal UI flow (log/import/
     * export views, and the Session Guardian "re-authenticate" deep link).
     * Called from both {@link #onCreate} and {@link #onNewIntent}: the activity
     * uses {@code launchMode="singleTop"}, so a notification tap while the app
     * is already foregrounded delivers to {@code onNewIntent}, not onCreate.
     */
    private void handleIntentAction(@Nullable Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        try {
            String action = intent.getAction();
            boolean hasInternalToken = INTERNAL_ACTION_TOKEN.equals(intent.getStringExtra(EXTRA_INTERNAL_ACTION_TOKEN));
            if (MAIN_ACTIVITY_START_LOG.equals(action) && hasInternalToken) {
                Intent logsIntent = new Intent(this, SettingsActivity.class);
                logsIntent.putExtra(SettingsActivity.EXTRA_OPEN_LOGS, true);
                startActivity(logsIntent);
            } else if (MAIN_ACTIVITY_START_IMPORT.equals(action) && hasInternalToken) {
                //todo: Migrate import and export out of the main activity
                startConfigImportFlow();
            } else if (MAIN_ACTIVITY_START_EXPORT.equals(action) && hasInternalToken) {
                //todo: Migrate import and export out of the main activity
                startConfigExportFlow();
            } else if (MAIN_ACTIVITY_START_REAUTH.equals(action) && hasInternalToken) {
                handleReauthIntent(intent);
            } else if (SyncWorker.TASK_SYNC_ACTION.equals(action)) {
                handleTaskShortcutIntent(intent);
            }
        } catch (BadParcelableException e) {
            FLog.w(TAG, "Invalid intent extras in handleIntentAction", e);
        } catch (RuntimeException e) {
            FLog.w(TAG, "Error handling intent action", e);
        }
    }

    @NonNull
    public static String getOrCreateTaskShortcutToken(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(SHORTCUT_TOKEN_PREFS, Context.MODE_PRIVATE);
        String token = prefs.getString(PREF_KEY_TASK_SHORTCUT_TOKEN, null);
        if (token == null || token.isEmpty()) {
            token = UUID.randomUUID().toString();
            prefs.edit().putString(PREF_KEY_TASK_SHORTCUT_TOKEN, token).apply();
        }
        return token;
    }

    private void handleTaskShortcutIntent(@NonNull Intent intent) {
        String providedToken = intent.getStringExtra(EXTRA_TASK_SHORTCUT_TOKEN);
        SharedPreferences prefs = getApplicationContext()
                .getSharedPreferences(SHORTCUT_TOKEN_PREFS, Context.MODE_PRIVATE);
        String expectedToken = prefs.getString(PREF_KEY_TASK_SHORTCUT_TOKEN, null);
        if (expectedToken == null || expectedToken.isEmpty() || !expectedToken.equals(providedToken)) {
            FLog.w(TAG, "Rejected unauthorized task shortcut intent");
            return;
        }
        if (intent.hasExtra(SyncWorker.EXTRA_TASK_ID)) {
            long taskId = intent.getLongExtra(SyncWorker.EXTRA_TASK_ID, -1L);
            if (taskId >= 0) {
                new SyncManager(getApplicationContext()).queue(taskId);
                Toast.makeText(this, getString(R.string.shortcut_start_service), Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, getString(R.string.shortcut_missing_id), Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, getString(R.string.shortcut_missing_id), Toast.LENGTH_SHORT).show();
        }
        setIntent(new Intent());
    }

    /**
     * Deep-link handler for the "Session expired" notification: opens the
     * remotes view and, if the named remote still exists and is an Internxt
     * remote, kicks off {@link InternxtReauth} directly so the user does not
     * have to find and long-press the remote themselves.
     */
    private void handleReauthIntent(@NonNull Intent intent) {
        String remoteName = intent.getStringExtra(AppShortcutsHelper.APP_SHORTCUT_REMOTE_NAME);
        if (remoteName == null) {
            startRemotesFragment();
            return;
        }
        startRemotesFragment();
        RemoteItem remoteItem = rclone.getRemoteItemFromName(remoteName);
        if (remoteItem == null) {
            Toast.makeText(this, getString(R.string.remote_not_found), Toast.LENGTH_SHORT).show();
            return;
        }
        if (remoteItem.isRemoteType(RemoteItem.INTERNXT)) {
            // Run on the UI thread: InternxtReauth is an AsyncTask whose dialogs
            // and ProgressDialog require an Activity context.
            new InternxtReauth(this, rclone, remoteItem.getName()).executeOnExecutor(AsyncTask.SERIAL_EXECUTOR);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!rclone.isConfigEncrypted()) {
            handleIntentAction(intent);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePermissionFragmentVisibility();
    }

    @Override
    protected void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        requestPermissions();
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(RuntimeConfiguration.attach(this, newBase));
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home && !(fragment instanceof FileExplorerFragment)) {
            drawer.openDrawer(GravityCompat.START);
            return true;
        } else {
            return super.onOptionsItemSelected(item);
        }
    }

    public void openNavigationDrawer() {
        drawer.openDrawer(GravityCompat.START);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        // result from file picker (for importing config file)
        if (requestCode == READ_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            Uri uri;
            if (data != null) {
                uri = data.getData();
                if (uri != null) {
                    new CopyConfigFile().execute(uri);
                }
            }
        } else if (requestCode == SETTINGS_CODE && resultCode == RESULT_OK) {
            boolean themeChanged = data != null && data.getBooleanExtra(SettingsActivity.THEME_CHANGED, false);
            if (themeChanged) {
                recreate();
            }
        } else if (requestCode == WRITE_REQUEST_CODE && resultCode == RESULT_OK) {
            Uri uri;
            if (data != null) {
                uri = data.getData();
                if (uri != null) {
                    final Uri exportUri = uri;
                    new Thread(() -> {
                        try {
                            rclone.exportConfigFile(exportUri);
                        } catch (IOException e) {
                            FLog.e(TAG, "Could not export config file to %s", e, exportUri);
                            runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    Toast.makeText(MainActivity.this, getString(R.string.error_exporting_config_file), Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    }, "ExportConfigFile").start();
                }
            }
        } else if (requestCode == FileExplorerFragment.STREAMING_INTENT_RESULT) {
            Intent serveIntent = new Intent(this, StreamingService.class);
            context.stopService(serveIntent);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        for (int i = 0; i < permissions.length; i++) {
            switch (permissions[i]) {
                case Manifest.permission.WRITE_EXTERNAL_STORAGE:
                    // add/remove path aliases, depending on availability
                    if (rclone == null || !rclone.isConfigEncrypted()) {
                        RefreshLocalAliases refresh = new RefreshLocalAliases();
                        if (refresh.isRequired()) {
                            refresh.execute();
                        }
                    }
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (!isChangingConfigurations()) {
            // Clean external cache and internal preview caches on exit
            final File[] cacheDirs = new File[]{
                    getExternalCacheDir(),
                    new File(getCacheDir(), "preview")
            };
            new Thread(() -> {
                for (File dir : cacheDirs) {
                    if (dir != null && dir.isDirectory()) {
                        String[] children = dir.list();
                        if (children != null) {
                            for (String aChildren : children) {
                                new File(dir, aChildren).delete();
                            }
                        }
                    }
                }
            }, "CacheCleanup").start();
        }
    }

    @Override
    public void onBackPressed() {
        DrawerLayout drawer = findViewById(R.id.drawer_layout);

        if (drawer.isDrawerOpen(GravityCompat.START)) {
            drawer.closeDrawer(GravityCompat.START);
            return;
        }

        if (fragment instanceof FileExplorerFragment) {
            if (((FileExplorerFragment) fragment).onBackButtonPressed()) {
                return;
            }
            if (getSupportFragmentManager().popBackStackImmediate()) {
                restoreVisibleDestination();
                return;
            }
            fragment = null;
        } else if (fragment instanceof TasksFragment || fragment instanceof TriggerFragment
                || fragment instanceof ProcessesFragment || fragment instanceof PermissionFragment) {
            startRemotesFragment();
            return;
        }

        super.onBackPressed();
    }

    private boolean restoreVisibleDestination() {
        fragment = getSupportFragmentManager().findFragmentById(R.id.flFragment);
        int destination;
        if (fragment instanceof TasksFragment) {
            destination = R.id.nav_tasks;
        } else if (fragment instanceof TriggerFragment) {
            destination = R.id.nav_trigger;
        } else if (fragment instanceof ProcessesFragment) {
            destination = R.id.nav_logs;
        } else if (fragment instanceof PermissionFragment) {
            destination = R.id.nav_permissions;
        } else if (fragment instanceof GlobalSearchFragment) {
            setTitle(R.string.global_search_title);
            navigationView.setCheckedItem(R.id.nav_remotes);
            return true;
        } else if (fragment instanceof RemotesFragment || fragment instanceof FileExplorerFragment) {
            destination = R.id.nav_remotes;
        } else {
            return false;
        }

        navigationView.setCheckedItem(destination);
        if (!(fragment instanceof FileExplorerFragment)) {
            setTitle(navigationView.getMenu().findItem(destination).getTitle());
        }
        return true;
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        drawer.closeDrawer(GravityCompat.START);

        if (id == R.id.drawer_pinned_header) {
            // Section label only; nothing to navigate to.
            return true;
        }
        if (id == R.id.nav_about) {
            startActivity(new Intent(this, AboutActivity.class));
            return true;
        }
        if (id == R.id.nav_settings) {
            tryStartActivityForResult(this, new Intent(this, SettingsActivity.class), SETTINGS_CODE);
            return true;
        }

        findViewById(R.id.searchButton).setVisibility(View.GONE);
        findViewById(R.id.search_bar).setVisibility(View.GONE);
        View filtersBar = findViewById(R.id.search_filters_bar);
        if (filtersBar != null) filtersBar.setVisibility(View.GONE);
        View statusBar = findViewById(R.id.search_status_bar);
        if (statusBar != null) statusBar.setVisibility(View.GONE);
        RemoteItem pinnedRemote = drawerPinnedRemoteIds.get(id);
        if (pinnedRemote != null) {
            startPinnedRemote(pinnedRemote);
            return true;
        }

        navigationView.setCheckedItem(id);
        SharedPreferencesUtil.Companion.setLastOpenFragment(this, id);
        startFragmentById(id);
        return true;
    }

    private void startFragmentById(int id){
        switch (id) {
            case R.id.nav_remotes:
                startRemotesFragment();
                break;
            case R.id.nav_tasks:
                startTasksFragment();
                break;
            case R.id.nav_trigger:
                startTriggerFragment();
                break;
            case R.id.nav_logs:
                startFragment(new ProcessesFragment());
                break;
            case R.id.nav_permissions:
                startPermissionFragment();
                break;
        }
    }

    private void startConfigExportFlow() {
        if (rclone.isConfigFileCreated()) {
            exportConfigFile();
        } else {
            Toast.makeText(this,  getString(R.string.no_config_found), Toast.LENGTH_SHORT).show();
        }
    }

    private void startConfigImportFlow() {
        Uri configUri;
        if (rclone.isConfigFileCreated()) {
            warnUserAboutOverwritingConfiguration();
        } else if(null != (configUri = rclone.searchExternalConfig())) {
            askUseExternalConfig(configUri);
        } else {
            importConfigFile();
        }
    }

    private void startTasksFragment(){
        startFragment(TasksFragment.newInstance());
    }

    private void startTriggerFragment() {
        startFragment(TriggerFragment.newInstance());
    }

    private void startPermissionFragment() {
        setTitle(R.string.permissionFragment);
        startFragment(PermissionFragment.Companion.newInstance());
    }

    private void startFragment(Fragment fragmentToStart) {
        fragment = fragmentToStart;
        FragmentManager fragmentManager = getSupportFragmentManager();

        for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
            fragmentManager.popBackStack();
        }

        if (!isFinishing()) {
            fragmentManager.beginTransaction().replace(R.id.flFragment, fragment).commitAllowingStateLoss();
        }
    }

    private void clearPinnedRemotes() {
        // Pinned entries live in a top-level menu group: NavigationView does not
        // render submenu children, so they must not be nested under the header item.
        Menu menu = navigationView.getMenu();
        menu.removeGroup(R.id.nav_pinned);
        drawerPinnedRemoteIds.clear();
        menu.findItem(R.id.drawer_pinned_header).setVisible(false);
    }

    private void pinRemotesToDrawer() {
        clearPinnedRemotes();
        Menu menu = navigationView.getMenu();
        List<RemoteItem> remoteItems = rclone.getRemotes();
        Collections.sort(remoteItems);
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        Set<String> renamedRemotes = sharedPreferences.getStringSet(getString(R.string.pref_key_renamed_remotes), new HashSet<>());
        for(RemoteItem item : remoteItems) {
            if(renamedRemotes.contains(item.getName())) {
                String displayName = sharedPreferences.getString(
                        getString(R.string.pref_key_renamed_remote_prefix, item.getName()), item.getName());
                item.setDisplayName(displayName);
            }
        }
        int pinnedId = 2;
        for (RemoteItem remoteItem : remoteItems) {
            if (remoteItem.isDrawerPinned()) {
                menu.add(R.id.nav_pinned, pinnedId, 1, remoteItem.getDisplayName())
                        .setIcon(remoteItem.getRemoteIcon());
                drawerPinnedRemoteIds.put(pinnedId, remoteItem);
                pinnedId++;
            }
        }
        MenuItem pinnedHeader = menu.findItem(R.id.drawer_pinned_header);
        boolean hasPinned = pinnedId > 2;
        pinnedHeader.setVisible(hasPinned);
        menu.setGroupVisible(R.id.nav_pinned, hasPinned);
    }

    public void startRemotesFragment() {
        setTitle(R.string.remotes);
        fragment = RemotesFragment.newInstance();
        FragmentManager fragmentManager = getSupportFragmentManager();

        for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
            fragmentManager.popBackStack();
        }

        if (!isFinishing()) {
            fragmentManager.beginTransaction().replace(R.id.flFragment, fragment).commitAllowingStateLoss();
        }
        navigationView.setCheckedItem(R.id.nav_remotes);
    }

    private void warnUserAboutOverwritingConfiguration() {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog);
        builder.setTitle(R.string.replace_config_file_question);
        builder.setMessage(R.string.config_file_lost_statement);
        builder.setPositiveButton(R.string.continue_statement, (dialogInterface, i) -> {
            dialogInterface.cancel();
            Uri configUri;
            if(null != (configUri = rclone.searchExternalConfig())){
                askUseExternalConfig(configUri);
            } else {
                importConfigFile();
            }
        });
        builder.setNegativeButton(R.string.cancel, (dialogInterface, i) -> dialogInterface.cancel());
        builder.show();
    }

    public void askUseExternalConfig(final Uri uri) {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog);
        builder.setTitle(R.string.config_use_external_question);
        builder.setMessage(context.getString(R.string.config_import_external_explain, uri.toString()));
        builder.setPositiveButton(R.string.continue_statement, (dialogInterface, i) -> {
            dialogInterface.cancel();
            new CopyConfigFile().execute(uri);
        });
        builder.setNegativeButton(R.string.cancel, (dialogInterface, i) -> {
            dialogInterface.cancel();
            importConfigFile();
        });
        builder.show();
    }

    private void askForConfigPassword() {
        findViewById(R.id.locked_config).setVisibility(View.VISIBLE);
        new InputDialog()
                .setTitle(R.string.config_password_protected)
                .setMessage(R.string.please_enter_password)
                .setNegativeButton(R.string.cancel)
                .setPositiveButton(R.string.okay_confirmation)
                .setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                .show(getSupportFragmentManager(), "input dialog");
    }

    /*
     * Input Dialog callback
     */
    @Override
    public void onPositive(String tag, String input) {
        new DecryptConfig().execute(input);
    }

    public void importConfigFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");

        tryStartActivityForResult(this, intent, READ_REQUEST_CODE);
    }

    public void exportConfigFile() {
        new MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                .setTitle("Unencrypted backup warning")
                .setMessage("The exported backup ZIP is unencrypted and contains your cloud credentials and authentication tokens in plaintext. Store it securely and delete it when no longer needed.")
                .setPositiveButton(R.string.continue_statement, (dialog, which) -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("text/*");
                    SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd_HHmmss");
                    String localTime = date.format(Calendar.getInstance().getTime());

                    intent.putExtra(Intent.EXTRA_TITLE, getString(R.string.app_name)+"-backup-"+localTime+".zip");
                    tryStartActivityForResult(this, intent, WRITE_REQUEST_CODE);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    public void requestPermissions() {
        if (rclone != null && rclone.isConfigEncrypted()) {
            return;
        }
        boolean refreshLocalAliases = PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(getString(R.string.pref_key_refresh_local_aliases), true);
        if (refreshLocalAliases) {
            FLog.d(TAG, "Reloading local path aliases");
            RefreshLocalAliases refresh = new RefreshLocalAliases();
            if (refresh.isRequired()) {
                refresh.execute();
            }
        }
    }

    private void updatePermissionFragmentVisibility() {
        Menu navMenu = navigationView.getMenu();
        if((new PermissionManager(this).hasAllPermissions())) {
            navMenu.findItem(R.id.nav_permissions).setVisible(false);
        } else {
            navMenu.findItem(R.id.nav_permissions).setVisible(true);
        }

    }

    @Override
    public void onRemoteClick(RemoteItem remote) {
        startRemote(remote, null, true);
    }

    public void openRemoteAtPath(RemoteItem remote, @Nullable String initialPath) {
        startRemote(remote, initialPath, true);
    }

    private void startRemote(RemoteItem remote, boolean addToBackStack) {
        startRemote(remote, null, addToBackStack);
    }

    private void startRemote(RemoteItem remote, @Nullable String initialPath, boolean addToBackStack) {
        fragment = FileExplorerFragment.newInstance(remote, initialPath);
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.replace(R.id.flFragment, fragment, FILE_EXPLORER_FRAGMENT_TAG);
        if (addToBackStack) {
            transaction.addToBackStack(null);
        }
        transaction.commit();

        AppShortcutsHelper.reportAppShortcutUsage(this, remote.getName());
        //navigationView.getMenu().getItem(0).setChecked(false);
    }

    private void startPinnedRemote(RemoteItem remoteItem) {
        if (fragment != null && fragment instanceof FileExplorerFragment) {
            FragmentManager fragmentManager = getSupportFragmentManager();

            // this is the case when remote gets started from a shortcut
            // therefore back should exit the app, and not go into remotes screen
            if (fragmentManager.getBackStackEntryCount() == 0) {
                startRemote(remoteItem, false);
            } else {
                for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
                    fragmentManager.popBackStack();
                }

                startRemote(remoteItem, true);
            }
        } else {
            startRemote(remoteItem, true);
        }

        DrawerLayout drawer = findViewById(R.id.drawer_layout);
        drawer.closeDrawer(GravityCompat.START);
    }

    @Override
    public void addRemoteToNavDrawer() {
        pinRemotesToDrawer();
    }

    @Override
    public void removeRemoteFromNavDrawer() {
        pinRemotesToDrawer();
    }

    @SuppressLint("StaticFieldLeak")
    private class CopyConfigFile extends AsyncTask<Uri, Void, Boolean> {

        private final int SUCCESS_IMPORT = 0;
        private final int FAILURE_UNSPECIFIED = 1;
        private final int FAILURE_RCLONE_CONF_NOT_VALID = 2;
        private final int FAILURE_ZIP_NO_JSON = 3;
        private final int FAILURE_ZIP_INVALID_JSON = 4;
        private final int FAILURE_ZIP_INVALID_CONF = 5;
        private final int FAILURE_ZIP_MISSING_CONF = 6;

        private int statusCode = FAILURE_UNSPECIFIED;
        private boolean preferencesRestoredFromZip = false;
        private LoadingDialog loadingDialog;


        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            findViewById(R.id.locked_config).setVisibility(View.GONE);
            loadingDialog = new LoadingDialog()
                    .setTitle(R.string.copying_rclone_config)
                    .setCanCancel(false);
            loadingDialog.show(getSupportFragmentManager(), "loading dialog");
        }

        //todo: Check shared preferences if they will be overridden by the onPostExecute

        @Override
        protected Boolean doInBackground(Uri... uris) {

            ContentResolver resolver = context.getContentResolver();
            String mime = resolver.getType(uris[0]);

            if("application/zip".equals(mime)) {
                final String databaseJson;
                final String preferencesJson;
                try {
                    databaseJson = rclone.readDatabaseJson(uris[0]);
                    preferencesJson = rclone.readSharedPrefs(uris[0]);
                    Importer.validateJson(databaseJson);
                    SharedPreferencesBackup.validateJson(preferencesJson);
                } catch (Exception e) {
                    statusCode = FAILURE_ZIP_INVALID_JSON;
                    return false;
                }
                File config = new File(context.getFilesDir(), "rclone.conf");
                File previousConfig = null;
                boolean hadConfig = config.exists();
                try {
                    if (hadConfig) {
                        previousConfig = File.createTempFile("rclone-restore-", ".conf", context.getFilesDir());
                        try (java.io.InputStream in = new java.io.FileInputStream(config);
                             java.io.OutputStream out = new java.io.FileOutputStream(previousConfig)) {
                            byte[] buffer = new byte[8192];
                            int count;
                            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                        }
                    }
                } catch (IOException e) {
                    if (previousConfig != null) previousConfig.delete();
                    statusCode = FAILURE_ZIP_MISSING_CONF;
                    return false;
                }
                try {
                    boolean validRclone = rclone.copyConfigFileFromZip(uris[0]);
                    if(!validRclone) {
                        if (previousConfig != null) previousConfig.delete();
                        statusCode = FAILURE_ZIP_INVALID_CONF;
                        return false;
                    }
                    statusCode = SUCCESS_IMPORT;
                } catch (Exception e) {
                    if (previousConfig != null) previousConfig.delete();
                    statusCode = FAILURE_ZIP_MISSING_CONF;
                    return false;
                }

                try {
                    Importer.importJson(databaseJson, context);
                    SharedPreferencesBackup.importJson(preferencesJson, context);
                    preferencesRestoredFromZip = true;
                } catch (Exception e) {
                    if (hadConfig) {
                        if (!previousConfig.renameTo(config)) {
                            android.util.Log.e("MainActivity", "Failed to restore rclone config after import failure");
                        }
                    } else if (!config.delete()) {
                        android.util.Log.e("MainActivity", "Failed to remove rclone config after import failure");
                    }
                    statusCode = FAILURE_ZIP_INVALID_JSON;
                    return false;
                }
                if (previousConfig != null) previousConfig.delete();
                return true;
            }

            try {
                boolean validRclone = rclone.copyConfigFile(uris[0]);
                if(validRclone) {
                    statusCode = SUCCESS_IMPORT;
                    return true;
                }
                statusCode = FAILURE_RCLONE_CONF_NOT_VALID;
                return false;
            } catch (IOException e) {
                statusCode = FAILURE_RCLONE_CONF_NOT_VALID;
                return false;
            }
        }

        @Override
        protected void onPostExecute(Boolean success) {
            super.onPostExecute(success);
            Dialogs.dismissSilently(loadingDialog);

            String errorMessage = getString(R.string.copying_rclone_config_fail);
            if (!success) {
                switch (statusCode) {
                    case FAILURE_RCLONE_CONF_NOT_VALID:
                    case FAILURE_ZIP_INVALID_CONF:
                        errorMessage = getString(R.string.import_configuration_fail_rclone);
                        break;
                    case FAILURE_ZIP_MISSING_CONF:
                        errorMessage = getString(R.string.import_configuration_fail_zip_conf_missing);
                        break;
                    case FAILURE_ZIP_NO_JSON:
                    case FAILURE_ZIP_INVALID_JSON:
                        errorMessage = getString(R.string.import_configuration_fail_zip_json_missing);
                        break;
                }
                Toast.makeText(context, errorMessage, Toast.LENGTH_LONG).show();
                return;
            }

            SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
            if (!preferencesRestoredFromZip) {
                SharedPreferences.Editor editor = sharedPreferences.edit();
                editor.remove(getString(R.string.shared_preferences_pinned_remotes));
                editor.remove(getString(R.string.shared_preferences_drawer_pinned_remotes));
                editor.remove(getString(R.string.shared_preferences_hidden_remotes));
                editor.remove(getString(R.string.pref_key_accessible_storage_locations));
                editor.apply();
            }

            if (rclone.isConfigEncrypted()) {
                clearPinnedRemotes();
                askForConfigPassword();
            } else {
                finishConfigImport();
            }
        }
    }

    // SAF setup and remote lookups both require an unlocked configuration.
    private void finishConfigImport() {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        if (preferences.getBoolean(getString(R.string.pref_key_enable_saf), false)) {
            RemoteConfigHelper.enableSaf(context);
        }
        AppShortcutsHelper.removeAllAppShortcuts(context);
        AppShortcutsHelper.populateAppShortcuts(context, rclone.getRemotes());
        pinRemotesToDrawer();
        startRemotesFragment();
    }

    private class RefreshLocalAliases extends AsyncTask<Void, Void, Boolean> {

        private String EMULATED = "5d44cd8d-397c-4107-b79b-17f2b6a071e8";

        private LoadingDialog loadingDialog;

        private boolean isPermissable(File file) {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                return Environment.isExternalStorageLegacy(file);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return Environment.isExternalStorageManager(file);
            } else {
                return true;
            }
        }

        protected boolean isRequired() {
            String[] externalVolumes = null;
            String persisted = PreferenceManager.getDefaultSharedPreferences(context)
                    .getString(getString(R.string.pref_key_accessible_storage_locations), null);
            if(null != persisted) {
                externalVolumes = persisted.split("\\|");
            }
            String[] current = Stream.of(context.getExternalFilesDirs(null))
                    .filter(f -> f != null)
                    .map(this::getRootOrSelf)
                    .filter(this::isPermissable)
                    .map(File::getAbsolutePath)
                    .toArray(String[]::new);

            if(Arrays.deepEquals(externalVolumes, current)) {
                FLog.d(TAG, "Storage volumes not changed, no refresh required");
                return false;
            } else {
                FLog.d(TAG, "Storage volumnes changed, refresh required");
                externalVolumes = current;
                persisted = TextUtils.join("|", current);
                PreferenceManager.getDefaultSharedPreferences(context).edit()
                        .putString(getString(R.string.pref_key_accessible_storage_locations), persisted).apply();
                return true;
            }
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            if(isFinishing() || isDestroyed() || getSupportFragmentManager().isStateSaved()
                    || (rclone != null && rclone.isConfigEncrypted())) {
                FLog.w(TAG, "Invalid state or encrypted config, stopping drive refresh");
                cancel(true);
                return;
            }
            View v = findViewById(R.id.locked_config);
            if (v != null) {
                v.setVisibility(View.GONE);
            }
            loadingDialog = new LoadingDialog()
                    .setTitle(R.string.refreshing_local_alias_remotes)
                    .setCanCancel(false);
            loadingDialog.show(getSupportFragmentManager(), "loading dialog");
        }

        @Override
        protected Boolean doInBackground(Void... aVoid) {
            if (isCancelled()) {
                return null;
            }
            SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
            Set<String> generated = new HashSet<>(pref.getStringSet(getString(R.string.pref_key_local_alias_remotes), new HashSet<>()));
            Set<String> renamed = new HashSet<>(pref.getStringSet(getString(R.string.pref_key_renamed_remotes), new HashSet<>()));
            SharedPreferences.Editor editor = pref.edit();
            for(String remote : generated) {
                rclone.deleteRemote(remote);
                renamed.remove(remote);
                editor.remove(getString(R.string.pref_key_renamed_remote_prefix, remote));
            }
            editor.putStringSet(getString(R.string.pref_key_renamed_remotes), renamed);
            editor.apply();
            File[] dirs = context.getExternalFilesDirs(null);
            for(File file : dirs) {
                // May be null if the path is currently not available
                if (null == file) {
                    continue;
                }
                if (file.getPath().contains(BuildConfig.APPLICATION_ID)) {
                    try {
                        File root = getVolumeRoot(file);
                        if (root.canRead()) {
                            addLocalRemote(root);
                        } else if (file.canRead()){
                            addLocalRemote(file);
                        }
                    } catch (NullPointerException | IOException e) {
                        // ignored, this is not a valid file
                        FLog.w(TAG, "doInBackground: could not read file", e);
                    }
                }
            }
            return null;
        }

        private File getRootOrSelf(File file) {
            File root = getVolumeRoot(file);
            if (root.canRead()) {
                return root;
            } else {
                return file;
            }
        }

        private File getVolumeRoot(File file) {
            String path = file.getAbsolutePath();
            int levelsUp = 0;
            int index = path.length();
            while(levelsUp++ <= 3) {
                index = path.lastIndexOf('/', index-1);
                if (index <= 0) {
                    return file;
                }
            }
            return new File(path.substring(0, index));
        }

        private void addLocalRemote(File root) throws IOException {
            SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
            String name = root.getCanonicalPath();
            String id = UUID.randomUUID().toString();
            try {
                if (Environment.isExternalStorageEmulated(root)) {
                    id = EMULATED;
                }
            } catch (IllegalArgumentException e) {
                FLog.e(TAG, "RefreshLocalAliases/addLocalRemote: %s is not a valid path", e, name);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                StorageManager storageManager = (StorageManager) getSystemService(Context.STORAGE_SERVICE);
                StorageVolume storageVolume = storageManager.getStorageVolume(root);
                if (null != storageVolume) {
                    name = storageVolume.getDescription(context);
                    if (null != storageVolume.getUuid()) {
                        id = storageVolume.getUuid();
                    }
                }
            }

            String path = root.getAbsolutePath();
            ArrayList<String> options = new ArrayList<>();
            options.add(id);
            options.add("alias");
            options.add("remote");
            options.add(path);
            FLog.d(TAG, "Adding local remote [%s] remote = %s", id, path);
            Process process = rclone.configCreate(options);
            if (null == process) {
                return;
            }
            try {
                process.waitFor();
                if (process.exitValue() != 0) {
                    FLog.w(TAG, "addLocalRemote: process error");
                    return;
                }
            } catch (InterruptedException e) {
                FLog.e(TAG, "addLocalRemote: process error", e);
                return;
            }
            Set<String> renamedRemotes = new HashSet<>(pref.getStringSet(getString(R.string.pref_key_renamed_remotes), new HashSet<>()));
            Set<String> pinnedRemotes = new HashSet<>(pref.getStringSet(getString(R.string.shared_preferences_drawer_pinned_remotes), new HashSet<>()));
            Set<String> generatedRemotes = new HashSet<>(pref.getStringSet(getString(R.string.pref_key_local_alias_remotes), new HashSet<>()));
            renamedRemotes.add(id);
            pinnedRemotes.add(id);
            generatedRemotes.add(id);
            pref.edit()
                    .putStringSet(getString(R.string.pref_key_renamed_remotes), renamedRemotes)
                    .putString(getString(R.string.pref_key_renamed_remote_prefix, id), name)
                    .putStringSet(getString(R.string.shared_preferences_drawer_pinned_remotes), pinnedRemotes)
                    .putStringSet(getString(R.string.pref_key_local_alias_remotes), generatedRemotes)
                    .apply();
        }

        @Override
        protected void onPostExecute(Boolean success) {
            super.onPostExecute(success);
            Dialogs.dismissSilently(loadingDialog);
            AppShortcutsHelper.removeAllAppShortcuts(context);
            AppShortcutsHelper.populateAppShortcuts(context, rclone.getRemotes());
            pinRemotesToDrawer();

            if (fragment instanceof RemotesFragment) {
                startRemotesFragment();
            }
        }
    }

    @SuppressLint("StaticFieldLeak")
    private class DecryptConfig extends AsyncTask<String, Void, Rclone.UnlockResult> {

        private LoadingDialog loadingDialog;

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            loadingDialog = new LoadingDialog()
                    .setTitle(R.string.working)
                    .setCanCancel(false);
            loadingDialog.show(getSupportFragmentManager(), "loading dialog");
        }

        @Override
        protected Rclone.UnlockResult doInBackground(String... strings) {
            return rclone.decryptConfig(strings[0]);
        }

        @Override
        protected void onPostExecute(Rclone.UnlockResult result) {
            super.onPostExecute(result);
            Dialogs.dismissSilently(loadingDialog);
            if (result == Rclone.UnlockResult.DECRYPT_FAILED) {
                Toast.makeText(context, getString(R.string.error_unlocking_config), Toast.LENGTH_LONG).show();
                askForConfigPassword();
            } else if (result != Rclone.UnlockResult.SUCCESS) {
                int message = result == Rclone.UnlockResult.INVALID_CONFIG
                        ? R.string.config_unlock_invalid : R.string.config_unlock_save_failed;
                new MaterialAlertDialogBuilder(context)
                        .setMessage(message)
                        .setPositiveButton(R.string.okay_confirmation, null)
                        .show();
            } else {
                new TriggerService(context).queueTrigger();
                findViewById(R.id.locked_config).setVisibility(View.GONE);
                finishConfigImport();
                requestPermissions();
            }
        }
    }
}

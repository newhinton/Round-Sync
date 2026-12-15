package ca.pkay.rcloneexplorer.Fragments;

import static ca.pkay.rcloneexplorer.util.ActivityHelper.tryStartActivity;
import static ca.pkay.rcloneexplorer.util.ActivityHelper.tryStartActivityForResult;
import static ca.pkay.rcloneexplorer.util.ActivityHelper.tryStartService;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.leinardi.android.speeddial.SpeedDialActionItem;
import com.leinardi.android.speeddial.SpeedDialOverlayLayout;
import com.leinardi.android.speeddial.SpeedDialView;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Stack;

import ca.pkay.rcloneexplorer.Activities.MainActivity;
import ca.pkay.rcloneexplorer.BuildConfig;
import ca.pkay.rcloneexplorer.Dialogs.Dialogs;
import ca.pkay.rcloneexplorer.Dialogs.FilePropertiesDialog;
import ca.pkay.rcloneexplorer.Dialogs.GoToDialog;
import ca.pkay.rcloneexplorer.Dialogs.InputDialog;
import ca.pkay.rcloneexplorer.Dialogs.LinkDialog;
import ca.pkay.rcloneexplorer.Dialogs.LoadingDialog;
import ca.pkay.rcloneexplorer.Dialogs.OpenAsDialog;
import ca.pkay.rcloneexplorer.Dialogs.ServeDialog;
import ca.pkay.rcloneexplorer.Dialogs.SortDialog;
import ca.pkay.rcloneexplorer.FileComparators;
import ca.pkay.rcloneexplorer.FilePicker;
import ca.pkay.rcloneexplorer.Items.DirectoryObject;
import ca.pkay.rcloneexplorer.Items.FileItem;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.Items.SyncDirectionObject;
import ca.pkay.rcloneexplorer.Items.Task;
import ca.pkay.rcloneexplorer.ProcessRegistry;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.RecyclerViewAdapters.FileExplorerRecyclerViewAdapter;
import ca.pkay.rcloneexplorer.Services.StreamingService;
import ca.pkay.rcloneexplorer.Services.ThumbnailsLoadingService;
import ca.pkay.rcloneexplorer.notifications.support.StatusObject;
import ca.pkay.rcloneexplorer.util.ActivityHelper;
import ca.pkay.rcloneexplorer.util.FLog;
import ca.pkay.rcloneexplorer.util.LargeParcel;
import ca.pkay.rcloneexplorer.workmanager.EphemeralTaskManager;
import ca.pkay.rcloneexplorer.workmanager.SyncManager;
import de.felixnuesse.ui.BreadcrumbView;
import de.schuelken.cloudbridge.cache.CacheManager;
import de.schuelken.cloudbridge.install.ApkInstallHelper;
import de.schuelken.cloudbridge.search.SearchEngine;
import de.schuelken.cloudbridge.search.SearchFilter;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java9.util.stream.Collectors;
import java9.util.stream.StreamSupport;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class FileExplorerFragment extends Fragment implements   FileExplorerRecyclerViewAdapter.OnClickListener,
                                                                SwipeRefreshLayout.OnRefreshListener,
                                                                BreadcrumbView.OnClickListener,
                                                                OpenAsDialog.OnClickListener,
                                                                InputDialog.OnPositive,
                                                                GoToDialog.Callbacks,
                                                                SortDialog.OnClickListener,
                                                                ServeDialog.Callback {

    public static final int STREAMING_INTENT_RESULT = 468;
    private static final String TAG = "FileExplorerFragment";
    private static final String ARG_REMOTE = "remote_param";
    private static final String ARG_INITIAL_PATH = "initial_path_param";
    private static final String OPEN_SMB_SHARE_DIALOG = "open SMB share";
    private static final String SHARED_PREFS_SORT_ORDER = "ca.pkay.rcexplorer.sort_order";
    private static final int FILE_PICKER_UPLOAD_RESULT = 186;
    private static final int FILE_PICKER_DOWNLOAD_RESULT = 204;
    private static final int FILE_PICKER_SYNC_RESULT = 45;
    private final String SAVED_PATH = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SAVED_PATH";
    private final String SAVED_CONTENT = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SAVED_CONTENT";
    private final String SAVED_SEARCH_MODE = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SEARCH_MODE";
    private final String SAVED_SEARCH_STRING = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SEARCH_STRING";
    private final String SAVED_SEARCH_SCOPE = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SEARCH_SCOPE";
    private final String SAVED_SEARCH_FILTER_TYPE = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SEARCH_FILTER_TYPE";
    private final String SAVED_SEARCH_FILTER_MIN_SIZE = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SEARCH_FILTER_MIN_SIZE";
    private final String SAVED_SEARCH_FILTER_MAX_AGE = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SEARCH_FILTER_MAX_AGE";
    private final String SAVED_RENAME_ITEM = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_RENAME_ITEM";
    private final String SAVED_SELECTED_ITEMS = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SELECTED_ITEMS";
    private final String SAVED_IS_IN_MOVE_MODE = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_IS_IN_MOVE_MODE";
    private final String SAVED_START_AT_BOOT = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_START_AT_BOOT";
    private final String SAVED_DOWNLOAD_LIST = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_DOWNLOAD_LIST";
    private final String SAVED_MOVE_START_PATH = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_MOVE_START_PATH";
    private final String SAVED_SYNC_DIRECTION = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SYNC_DIRECTION";
    private final String SAVED_SYNC_REMOTE_PATH = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SYNC_REMOTE_PATH";
    private final String SAVED_SYNC_TARGET_REMOTE = "ca.pkay.rcexplorer.FILE_EXPLORER_FRAG_SYNC_TARGET_REMOTE";
    private String originalToolbarTitle;
    private Stack<String> pathStack;
    private Map<String, Integer> directoryPosition;
    private DirectoryObject directoryObject;
    private List<FileItem> moveList;
    private String moveStartPath;
    private List<FileItem> downloadList;
    private FileItem renameItem;
    private BreadcrumbView breadcrumbView;
    private Rclone rclone;
    private RemoteItem remote;
    private String remoteName;
    private FileExplorerRecyclerViewAdapter recyclerViewAdapter;
    private LinearLayoutManager recyclerViewLinearLayoutManager;
    private SwipeRefreshLayout swipeRefreshLayout;
    private View searchBar;
    private View searchButton;
    private View searchClear;
    private AsyncTask fetchDirectoryTask;
    private boolean isRunning;
    private int sortOrder;
    private boolean isInMoveMode;
    private SpeedDialView fab;
    private MenuItem menuSelectAll;
    private MenuItem menuGoTo;
    private MenuItem menuLink;
    private MenuItem menuHttpServe;
    private MenuItem menuEmptyTrash;
    private Boolean isDarkTheme;
    private Boolean isSearchMode;
    private String searchString;
    private String syncRemotePath;
    private RemoteItem syncTargetRemote;
    private int syncDirection;
    private boolean is720dp;
    private boolean showThumbnails;
    private boolean isThumbnailsServiceRunning;
    private boolean startAtRoot;
    private boolean goToDefaultSet;
    private Context context;
    private String thumbnailServerAuth;
    private int thumbnailServerPort;
    private boolean wrapFilenames;
    private SharedPreferences sharedPreferences;
    private SharedPreferences.OnSharedPreferenceChangeListener prefChangeListener;
    private TextWatcher searchTextWatcher;
    private static final OkHttpClient STREAM_HTTP_CLIENT = new OkHttpClient.Builder().build();

    private enum SearchScope { FOLDER, RECURSIVE, INDEXED }
    private SearchScope searchScope = SearchScope.FOLDER;
    private SearchFilter currentSearchFilter = new SearchFilter(SearchFilter.TypeFilter.ALL, 0L, 0L);
    private View searchFiltersBar;
    private View searchStatusBar;
    private android.widget.TextView searchStatusText;
    private final Handler searchDebounceHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearchRunnable;
    private final ExecutorService searchExecutor = Executors.newSingleThreadExecutor();
    private final AtomicReference<Process> recursiveSearchProcess = new AtomicReference<>();
    private final java.util.concurrent.atomic.AtomicLong searchGeneration = new java.util.concurrent.atomic.AtomicLong(0L);
    private File pendingApkInstallFile;
    private String pendingApkRemoteLabel;
    private final ActivityResultLauncher<Intent> installPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (pendingApkInstallFile != null && context != null) {
                    File file = pendingApkInstallFile;
                    String label = pendingApkRemoteLabel;
                    pendingApkInstallFile = null;
                    pendingApkRemoteLabel = null;
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.getPackageManager().canRequestPackageInstalls()) {
                        ApkInstallHelper.confirmAndInstallApk(context, file, label);
                    }
                }
            });

    /**
     * Mandatory empty constructor for the fragment manager to instantiate the
     * fragment (e.g. upon screen orientation changes).
     */
    public FileExplorerFragment() {
    }

    @SuppressWarnings("unused")
    public static FileExplorerFragment newInstance(RemoteItem remoteItem) {
        return newInstance(remoteItem, null);
    }

    public static FileExplorerFragment newInstance(RemoteItem remoteItem, @Nullable String initialPath) {
        FileExplorerFragment fragment = new FileExplorerFragment();
        Bundle args = new Bundle();
        args.putParcelable(ARG_REMOTE, remoteItem);
        if (initialPath != null && !initialPath.isEmpty()) {
            args.putString(ARG_INITIAL_PATH, initialPath);
        }
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() == null) {
            return;
        }

        if (getContext() == null) {
            return;
        }
        setHasOptionsMenu(true);

        remote = getArguments().getParcelable(ARG_REMOTE);
        if (remote == null) {
            return;
        }
        remoteName = remote.getName();
        pathStack = new Stack<>();
        directoryPosition = new HashMap<>();
        directoryObject = new DirectoryObject();

        String path;
        if (savedInstanceState == null) {
            String initialPath = getArguments().getString(ARG_INITIAL_PATH);
            if (initialPath != null && !initialPath.equals("//" + remoteName)) {
                initialPath = initialPath.replaceAll("^/+|/+$", "");
            } else {
                initialPath = null;
            }
            if (initialPath != null && !initialPath.isEmpty()) {
                path = initialPath;
                directoryObject.setPath(path);
                buildStackFromPath(path);
            } else {
                path = "//" + remoteName;
                directoryObject.setPath(path);
            }
        } else {
            path = savedInstanceState.getString(SAVED_PATH);
            if (path == null) {
                return;
            }
            directoryObject.setPath(path);
            ArrayList<FileItem> savedContent = savedInstanceState.getParcelableArrayList(SAVED_CONTENT);
            if(null == savedContent){
                directoryObject.clear();
            } else {
                directoryObject.setContent(savedContent);
            }

            buildStackFromPath(path);
            renameItem = savedInstanceState.getParcelable(SAVED_RENAME_ITEM);
        }

        originalToolbarTitle = ((FragmentActivity) context).getTitle().toString();
        setTitle();

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        sortOrder = sharedPreferences.getInt(SHARED_PREFS_SORT_ORDER, SortDialog.ALPHA_ASCENDING);
        showThumbnails = sharedPreferences.getBoolean(getString(R.string.pref_key_show_thumbnails), false);
        isDarkTheme = ActivityHelper.isDarkTheme(this.getActivity());
        goToDefaultSet = sharedPreferences.getBoolean(getString(R.string.pref_key_go_to_default_set), false);
        String wrapFilenamesKey = getString(R.string.pref_key_wrap_filenames);
        prefChangeListener = (pref, key) -> {
            if (key.equals(wrapFilenamesKey) && recyclerViewAdapter != null) {
                recyclerViewAdapter.setWrapFileNames(pref.getBoolean(wrapFilenamesKey, true));
            }
        };
        sharedPreferences.registerOnSharedPreferenceChangeListener(prefChangeListener);
        wrapFilenames = sharedPreferences.getBoolean(getString(R.string.pref_key_wrap_filenames), true);

        if (goToDefaultSet) {
            startAtRoot = sharedPreferences.getBoolean(getString(R.string.pref_key_start_at_root), false);
        }

        rclone = new Rclone(getContext());

        isSearchMode = false;
        isInMoveMode = false;
        is720dp = getResources().getBoolean(R.bool.is720dp);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_file_explorer_list, container, false);
        if (savedInstanceState != null) {
            startAtRoot = savedInstanceState.getBoolean(SAVED_START_AT_BOOT);
        }

        swipeRefreshLayout = view.findViewById(R.id.file_explorer_srl);
        swipeRefreshLayout.setOnRefreshListener(this);

        Context context = view.getContext();

        RecyclerView recyclerView = view.findViewById(R.id.file_explorer_list);
        recyclerViewLinearLayoutManager = new LinearLayoutManager(context);
        recyclerView.setLayoutManager(recyclerViewLinearLayoutManager);
        View emptyFolderView = view.findViewById(R.id.empty_folder_view);
        View noSearchResultsView = view.findViewById(R.id.no_search_results_view);
        recyclerViewAdapter = new FileExplorerRecyclerViewAdapter(context, emptyFolderView, noSearchResultsView, this);
        recyclerViewAdapter.showThumbnails(showThumbnails);
        recyclerViewAdapter.setWrapFileNames(wrapFilenames);
        recyclerView.setAdapter(recyclerViewAdapter);

        if (remote.isRemoteType(RemoteItem.SFTP) && !goToDefaultSet & savedInstanceState == null) {
            showSFTPgoToDialog();
        } else {
            if (directoryObject.isDirectoryContentEmpty()) {
                fetchDirectoryTask = new FetchDirectoryContent().execute();
                swipeRefreshLayout.setRefreshing(true);
            } else {
                recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
            }
        }

        fab = view.findViewById(R.id.fab_fragment_file_explorer_list);
        fab.setOverlayLayout((SpeedDialOverlayLayout)view.findViewById(R.id.fab_overlay));
        fab.setOnActionSelectedListener(actionItem -> {
            switch (actionItem.getId()) {
                case R.id.fab_add_folder:
                    onCreateNewDirectory();
                    break;
                case R.id.fab_upload:
                    onUploadFiles();
                    break;
            }
            return false;
        });
        fab.addActionItem(new SpeedDialActionItem.Builder(R.id.fab_upload, R.drawable.ic_file_upload)
                .setFabImageTintColor(ResourcesCompat.getColor(getResources(), R.color.colorAccent, this.context.getTheme()))
                .setLabel(getString(R.string.fab_upload_files))
                .create());
        fab.addActionItem(new SpeedDialActionItem.Builder(R.id.fab_add_folder, R.drawable.ic_create_new_folder)
                .setFabImageTintColor(ResourcesCompat.getColor(getResources(), R.color.colorAccent, this.context.getTheme()))
                .setLabel(getString(R.string.fab_new_folder))
                .create());

        breadcrumbView = ((FragmentActivity) context).findViewById(R.id.breadcrumb_view);
        breadcrumbView.setOnClickListener(this);
        breadcrumbView.setVisibility(View.VISIBLE);
        breadcrumbView.clearCrumbs();
        breadcrumbView.addCrumb(remote.getDisplayName(), "//" + remoteName);
        if (!directoryObject.getCurrentPath().equals("//" + remoteName)) {
            breadcrumbView.buildBreadCrumbsFromPath(directoryObject.getCurrentPath());
        }

        searchBar = ((FragmentActivity) context).findViewById(R.id.search_bar);
        searchButton = ((FragmentActivity) context).findViewById(R.id.searchButton);
        searchButton.setOnClickListener(click -> searchClicked());
        searchButton.setVisibility(View.VISIBLE);

        searchClear = ((FragmentActivity) context).findViewById(R.id.search_clear);
        searchClear.setOnClickListener(v -> {
            EditText searchField = searchBar.findViewById(R.id.search_field);
            if (searchField.getText().toString().isEmpty()) {
                searchClicked();
            } else {
                searchDirContent("");
                searchField.setText("");
                InputMethodManager keyboard = (InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (keyboard != null && getActivity().getCurrentFocus() != null) {
                    keyboard.hideSoftInputFromWindow(getActivity().getCurrentFocus().getWindowToken(), InputMethodManager.HIDE_IMPLICIT_ONLY);
                }
            }
        });
        setupSearchFiltersUi();

        if (view.findViewById(R.id.background) != null) {
            view.findViewById(R.id.background).setOnClickListener(v -> onClickOutsideOfView());
        }

        setBottomBarClickListeners(view);

        if (savedInstanceState != null && savedInstanceState.getBoolean(SAVED_SEARCH_MODE, false)) {
            String savedScopeName = savedInstanceState.getString(SAVED_SEARCH_SCOPE);
            if (savedScopeName != null) {
                try {
                    searchScope = SearchScope.valueOf(savedScopeName);
                } catch (IllegalArgumentException ignored) {
                    searchScope = SearchScope.FOLDER;
                }
            }
            String savedTypeName = savedInstanceState.getString(SAVED_SEARCH_FILTER_TYPE);
            SearchFilter.TypeFilter savedType = SearchFilter.TypeFilter.ALL;
            if (savedTypeName != null) {
                try {
                    savedType = SearchFilter.TypeFilter.valueOf(savedTypeName);
                } catch (IllegalArgumentException ignored) {
                    savedType = SearchFilter.TypeFilter.ALL;
                }
            }
            long savedMinSize = savedInstanceState.getLong(SAVED_SEARCH_FILTER_MIN_SIZE, 0L);
            long savedMaxAge = savedInstanceState.getLong(SAVED_SEARCH_FILTER_MAX_AGE, 0L);
            currentSearchFilter = new SearchFilter(savedType, savedMinSize, savedMaxAge);
            searchString = savedInstanceState.getString(SAVED_SEARCH_STRING, "");
            searchClicked();
            FragmentActivity act = getActivity();
            if (act != null) {
                ChipGroup scopeGroup = act.findViewById(R.id.search_scope_group);
                if (scopeGroup != null) {
                    if (searchScope == SearchScope.RECURSIVE) {
                        scopeGroup.check(R.id.chip_scope_recursive);
                    } else if (searchScope == SearchScope.INDEXED) {
                        scopeGroup.check(R.id.chip_scope_indexed);
                    }
                }
                Chip typeChip = act.findViewById(R.id.chip_filter_type);
                if (typeChip != null) {
                    int[] typeLabels = {
                            R.string.search_filter_all, R.string.search_filter_images, R.string.search_filter_video,
                            R.string.search_filter_audio, R.string.search_filter_docs, R.string.search_filter_archives,
                            R.string.search_filter_apk, R.string.search_filter_folders
                    };
                    int typeOrd = currentSearchFilter.getType().ordinal();
                    if (typeOrd >= 0 && typeOrd < typeLabels.length) {
                        typeChip.setText(typeLabels[typeOrd]);
                    }
                    typeChip.setChecked(currentSearchFilter.getType() != SearchFilter.TypeFilter.ALL);
                }
                Chip sizeChip = act.findViewById(R.id.chip_filter_size);
                if (sizeChip != null) {
                    long minSize = currentSearchFilter.getMinSizeBytes();
                    if (minSize >= 100L * 1024L * 1024L) {
                        sizeChip.setText(R.string.search_filter_size_gt_100mb);
                    } else if (minSize >= 10L * 1024L * 1024L) {
                        sizeChip.setText(R.string.search_filter_size_gt_10mb);
                    } else if (minSize >= 1024L * 1024L) {
                        sizeChip.setText(R.string.search_filter_size_gt_1mb);
                    } else {
                        sizeChip.setText(R.string.search_filter_size_any);
                    }
                    sizeChip.setChecked(minSize > 0L);
                }
                Chip dateChip = act.findViewById(R.id.chip_filter_date);
                if (dateChip != null) {
                    long day = 24L * 60L * 60L * 1000L;
                    long maxAge = currentSearchFilter.getMaxAgeMs();
                    if (maxAge > 0L && maxAge <= 7L * day) {
                        dateChip.setText(R.string.search_filter_date_7d);
                    } else if (maxAge > 0L && maxAge <= 30L * day) {
                        dateChip.setText(R.string.search_filter_date_30d);
                    } else if (maxAge > 0L) {
                        dateChip.setText(R.string.search_filter_date_1y);
                    } else {
                        dateChip.setText(R.string.search_filter_date_any);
                    }
                    dateChip.setChecked(maxAge > 0L);
                }
            }
            if (searchBar != null) {
                EditText searchField = searchBar.findViewById(R.id.search_field);
                if (searchField != null && searchString != null) {
                    searchField.setText(searchString);
                    searchField.setSelection(searchString.length());
                }
            }
        }

        isRunning = true;
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        registerReceivers();

        if (showThumbnails) {
            initializeThumbnailParams();
            startThumbnailService();
        }

        if (directoryObject.isContentValid()) {
            return;
        }
        if (fetchDirectoryTask != null) {
            fetchDirectoryTask.cancel(true);
        }
        swipeRefreshLayout.setRefreshing(true);
        fetchDirectoryTask = new FetchDirectoryContent(true).execute();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(SAVED_PATH, directoryObject.getCurrentPath());
        ArrayList<FileItem> content = new ArrayList<>(directoryObject.getDirectoryContent());
        outState.putParcelableArrayList(SAVED_CONTENT, content);
        outState.putBoolean(SAVED_SEARCH_MODE, isSearchMode);
        outState.putParcelable(SAVED_RENAME_ITEM, renameItem);
        outState.putBoolean(SAVED_START_AT_BOOT, startAtRoot);
        outState.putInt(SAVED_SYNC_DIRECTION, syncDirection);
        if (isSearchMode) {
            outState.putString(SAVED_SEARCH_STRING, searchString);
            outState.putString(SAVED_SEARCH_SCOPE, searchScope.name());
            outState.putString(SAVED_SEARCH_FILTER_TYPE, currentSearchFilter.getType().name());
            outState.putLong(SAVED_SEARCH_FILTER_MIN_SIZE, currentSearchFilter.getMinSizeBytes());
            outState.putLong(SAVED_SEARCH_FILTER_MAX_AGE, currentSearchFilter.getMaxAgeMs());
        }
        if (recyclerViewAdapter.isInSelectMode()) {
            outState.putParcelableArrayList(SAVED_SELECTED_ITEMS, new ArrayList<>(recyclerViewAdapter.getSelectedItems()));
        }
        if (isInMoveMode) {
            outState.putBoolean(SAVED_IS_IN_MOVE_MODE, true);
            outState.putParcelableArrayList(SAVED_SELECTED_ITEMS, new ArrayList<>(moveList));
        }
        if (downloadList != null && !downloadList.isEmpty()) {
            outState.putParcelableArrayList(SAVED_DOWNLOAD_LIST, new ArrayList<>(downloadList));
        }
        if (moveStartPath != null) {
            outState.putString(SAVED_MOVE_START_PATH, moveStartPath);
        }
        if (syncRemotePath != null) {
            outState.putString(SAVED_SYNC_REMOTE_PATH, syncRemotePath);
        }
        if (syncTargetRemote != null) {
            outState.putParcelable(SAVED_SYNC_TARGET_REMOTE, syncTargetRemote);
        }
        if (LargeParcel.calculateBundleSize(outState) > 250 * 1024) {
            outState.remove(SAVED_CONTENT);
        }
    }



    @Override
    public void onViewStateRestored(@Nullable Bundle savedInstanceState) {
        super.onViewStateRestored(savedInstanceState);
        if (savedInstanceState == null) {
            return;
        }

        List<FileItem> selectedItems = savedInstanceState.getParcelableArrayList(SAVED_SELECTED_ITEMS);
        boolean moveMode = savedInstanceState.getBoolean(SAVED_IS_IN_MOVE_MODE, false);
        if (selectedItems != null && !selectedItems.isEmpty() && !moveMode) {
            recyclerViewAdapter.setSelectedItems(selectedItems);
            handleFilesSelected();
        }

        if (moveMode) {
            isInMoveMode = true;
            moveList = savedInstanceState.getParcelableArrayList(SAVED_SELECTED_ITEMS);
            recyclerViewAdapter.setMoveMode(true);
            ((FragmentActivity) context).setTitle(getString(R.string.select_destination));
            ((FragmentActivity) context).findViewById(R.id.move_bar).setVisibility(View.VISIBLE);
            fab.hide();
            fab.setVisibility(View.INVISIBLE);
            setFabBehaviour(false);
        }
        downloadList = savedInstanceState.getParcelableArrayList(SAVED_DOWNLOAD_LIST);
        moveStartPath = savedInstanceState.getString(SAVED_MOVE_START_PATH);
        syncDirection = savedInstanceState.getInt(SAVED_SYNC_DIRECTION, -1);
        syncRemotePath = savedInstanceState.getString(SAVED_SYNC_REMOTE_PATH);
        syncTargetRemote = savedInstanceState.getParcelable(SAVED_SYNC_TARGET_REMOTE);
    }

    private void setFabBehaviour(boolean enableSnackBarBehaviour) {
        CoordinatorLayout.LayoutParams params = (CoordinatorLayout.LayoutParams) fab.getLayoutParams();

        if (enableSnackBarBehaviour) {
            params.setBehavior(new SpeedDialView.ScrollingViewSnackbarBehavior());
            fab.requestLayout();
        } else {
            params.setBehavior(new SpeedDialView.NoBehavior());
            fab.requestLayout();
        }
    }

    private void setTitle() {
        String title;
        if (remote.isCrypt()) {
            title = "crypt" + " " + "(" + remote.getTypeReadable() + ")";
        } else {
            title = remote.getTypeReadable();
        }
        ((FragmentActivity) context).setTitle(title);
    }

    private void buildStackFromPath(String path) {
        String root = "//" + remoteName;
        if (root.equals(path)) {
            return;
        }
        pathStack.clear();
        String initialPath = requireArguments().getString(ARG_INITIAL_PATH);
        boolean openedAtSmbShare = remote.isDirectSmb() && initialPath != null
                && !initialPath.contains("/")
                && (path.equals(initialPath) || path.startsWith(initialPath + "/"));
        // The activity's fragment stack already holds the previous screen for a direct share entry.
        if (!openedAtSmbShare) {
            pathStack.push(root);
        }

        int index = 0;

        while ((index = path.indexOf("/", index)) > 0) {
            String p = path.substring(0, index);
            pathStack.push(p);
            index++;
        }
    }

    private void registerReceivers() {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(getString(R.string.background_service_broadcast));
        LocalBroadcastManager.getInstance(context).registerReceiver(backgroundTaskBroadcastReceiver, intentFilter);
    }

    private BroadcastReceiver backgroundTaskBroadcastReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String broadcastRemote = intent.getStringExtra(getString(R.string.background_service_broadcast_data_remote));
            String broadcastPath = intent.getStringExtra(getString(R.string.background_service_broadcast_data_path));
            String broadcastPath2 = intent.getStringExtra(getString(R.string.background_service_broadcast_data_path2));
            String path = directoryObject.getCurrentPath();
            if (!remoteName.equals(broadcastRemote)) {
                return;
            }

            if (path.equals(broadcastPath)) {
                if (fetchDirectoryTask != null) {
                    fetchDirectoryTask.cancel(true);
                }
                if (directoryObject.isPathInCache(broadcastPath)) {
                    directoryObject.removePathFromCache(broadcastPath);
                }
                fetchDirectoryTask = new FetchDirectoryContent(true).execute();
            } else if (directoryObject.isPathInCache(broadcastPath)) {
                directoryObject.removePathFromCache(broadcastPath);
            }

            if (broadcastPath2 == null) {
                return;
            }

            if (path.equals(broadcastPath2)) {
                if (fetchDirectoryTask != null) {
                    fetchDirectoryTask.cancel(true);
                }
                swipeRefreshLayout.setRefreshing(false);
                if (directoryObject.isPathInCache(broadcastPath2)) {
                    directoryObject.removePathFromCache(broadcastPath2);
                }
                fetchDirectoryTask = new FetchDirectoryContent(true).execute();
            } else if (directoryObject.isPathInCache(broadcastPath2)) {
                directoryObject.removePathFromCache(broadcastPath2);
            }
        }
    };

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_PICKER_UPLOAD_RESULT && resultCode == FragmentActivity.RESULT_OK) {
            @SuppressWarnings("unchecked")
            ArrayList<File> result = (ArrayList<File>) data.getSerializableExtra(FilePicker.FILE_PICKER_RESULT);
            EphemeralTaskManager.Companion.queueUploads(context, remote, result, directoryObject.getCurrentPath());
        } else if (requestCode == FILE_PICKER_DOWNLOAD_RESULT) {
            if (resultCode != FragmentActivity.RESULT_OK) {
                downloadList.clear();
                return;
            }
            String selectedPath = data.getStringExtra(FilePicker.FILE_PICKER_RESULT);
            recyclerViewAdapter.cancelSelection();

            for (Map.Entry<RemoteItem, List<FileItem>> entry : groupItemsByRemote(downloadList).entrySet()) {
                EphemeralTaskManager.Companion.queueDownloads(context, entry.getKey(), entry.getValue(), selectedPath);
            }
            downloadList.clear();
        } else if (requestCode == FILE_PICKER_SYNC_RESULT && resultCode == FragmentActivity.RESULT_OK) {
            String path = data.getStringExtra(FilePicker.FILE_PICKER_RESULT);
            RemoteItem targetRemote = syncTargetRemote != null ? syncTargetRemote : remote;
            syncTargetRemote = null;

            Task ephemeralTask = new Task(-1);
            ephemeralTask.setRemoteId(targetRemote.getName());
            ephemeralTask.setLocalPath(path);
            ephemeralTask.setDirection(syncDirection);
            ephemeralTask.setRemotePath(syncRemotePath);
            (new SyncManager(this.context)).queueEphemeral(ephemeralTask);

        } else if (requestCode == STREAMING_INTENT_RESULT) {
            Intent serveIntent = new Intent(getContext(), StreamingService.class);
            context.stopService(serveIntent);
        }
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        inflater.inflate(R.menu.file_explorer_folder_menu, menu);
        menuSelectAll = menu.findItem(R.id.action_select_all);
        menuGoTo = menu.findItem(R.id.action_go_to);
        menuLink = menu.findItem(R.id.action_link);
        menuHttpServe = menu.findItem(R.id.action_serve);
        menuEmptyTrash = menu.findItem(R.id.action_empty_trash);

        if (!remote.hasTrashCan()) {
            menu.findItem(R.id.action_empty_trash).setVisible(false);
        }
        Boolean cachedLinkSupport = CacheManager.getInstance(context).getPublicLinkSupport(remote.getName());
        if (!remote.hasLinkSupport() || Boolean.FALSE.equals(cachedLinkSupport)) {
            menu.findItem(R.id.action_link).setVisible(false);
        }
        menuGoTo.setVisible(remote.isRemoteType(RemoteItem.SFTP) || remote.isDirectSmb());
        if (remote.isDirectSmb()) {
            menuGoTo.setTitle(R.string.smb_open_share);
        }
        if (!remote.hasSyncSupport()) {
            menu.findItem(R.id.action_sync).setVisible(false);
        }

        if (isInMoveMode || recyclerViewAdapter.isInSelectMode()) {
            setOptionsMenuVisibility(false);
        }
    }

    private void setOptionsMenuVisibility(boolean setVisible) {
        if (menuSelectAll == null || menuGoTo == null || menuLink == null || menuHttpServe == null || menuEmptyTrash == null) {
            return;
        }

        menuHttpServe.setVisible(setVisible);
        if (!setVisible && isInMoveMode) {
            menuSelectAll.setVisible(false);
        } else {
            menuSelectAll.setVisible(true);
        }
        if (!remote.isCrypt()) {
            menuLink.setVisible(setVisible);
        }
        if (remote.hasTrashCan()) {
            menuEmptyTrash.setVisible(setVisible);
        }
        if (remote.isRemoteType(RemoteItem.SFTP) || remote.isDirectSmb()) {
            menuGoTo.setVisible(setVisible);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();

        switch (id) {
            case R.id.action_sort:
                showSortMenu();
                return true;
            case R.id.action_select_all:
                recyclerViewAdapter.toggleSelectAll();
                return true;
            case R.id.action_serve:
                serve();
                return true;
            case R.id.action_empty_trash:
                emptyTrash();
                return true;
            case R.id.action_link:
                new LinkTask().execute(directoryObject.getCurrentPath());
                return true;
            case R.id.action_sync:
                showSyncDialog(remote, directoryObject.getCurrentPath());
                return true;
            case R.id.action_go_to:
                if (remote.isDirectSmb()) {
                    showOpenSmbShareDialog();
                } else {
                    showSFTPgoToDialog();
                }
                return true;
            case android.R.id.home:
                if (isInMoveMode) {
                    cancelMoveClicked();
                } else if (recyclerViewAdapter.isInSelectMode()) {
                    recyclerViewAdapter.cancelSelection();
                } else {
                    ((MainActivity)context).openNavigationDrawer();
                }
                return true;
            default:
                    return super.onOptionsItemSelected(item);
        }
    }

    private void serve() {
        ServeDialog serveDialog = new ServeDialog();
        serveDialog.show(getChildFragmentManager(), "serve dialog");
    }

    // serve callback
    @Override
    public void onServeOptionsSelected(int protocol, boolean allowRemoteAccess, boolean allowWriteAccess, String user, String password) {
        // GH-87: Release old stream
        context.stopService(new Intent(context, StreamingService.class));

        Intent intent = new Intent(getContext(), StreamingService.class);
        intent.putExtra(StreamingService.SERVE_PATH_ARG, directoryObject.getCurrentPath());
        intent.putExtra(StreamingService.REMOTE_ARG, remote);
        intent.putExtra(StreamingService.SHOW_NOTIFICATION_TEXT, true);
        intent.putExtra(StreamingService.ALLOW_REMOTE_ACCESS, allowRemoteAccess);
        intent.putExtra(StreamingService.ALLOW_WRITE, allowWriteAccess);
        intent.putExtra(StreamingService.AUTHENTICATION_USERNAME, user);
        intent.putExtra(StreamingService.AUTHENTICATION_PASSWORD, password);

        switch (protocol) {
            case Rclone.SERVE_PROTOCOL_HTTP: // HTTP
                intent.putExtra(StreamingService.SERVE_PROTOCOL, StreamingService.SERVE_HTTP);
                break;
            case Rclone.SERVE_PROTOCOL_FTP: // FTP
                intent.putExtra(StreamingService.SERVE_PROTOCOL, StreamingService.SERVE_FTP);
                break;
            case Rclone.SERVE_PROTOCOL_DLNA: // DLNA
                intent.putExtra(StreamingService.SERVE_PROTOCOL, StreamingService.SERVE_DLNA);
                break;
            case Rclone.SERVE_PROTOCOL_WEBDAV: // Webdav
                intent.putExtra(StreamingService.SERVE_PROTOCOL, StreamingService.SERVE_WEBDAV);
                break;
            default:
                return;
        }
        tryStartService(context, intent);
    }

    private void emptyTrash() {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog);
        builder.setMessage(R.string.empty_trash_confirmation)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, (dialog, which) -> new EmptyTrashTask().execute())
                .show();
    }

    private void showOpenSmbShareDialog() {
        new InputDialog()
                .setTitle(R.string.smb_open_share)
                .setHint(R.string.smb_share_name)
                .setPositiveButton(R.string.okay_confirmation)
                .setNegativeButton(R.string.cancel)
                .setTag(OPEN_SMB_SHARE_DIALOG)
                .show(getChildFragmentManager(), OPEN_SMB_SHARE_DIALOG);
    }

    private void showSFTPgoToDialog() {
        GoToDialog goToDialog = new GoToDialog();
        goToDialog.show(getChildFragmentManager(), "go to dialog");
    }

    /*
     * Swipe to refresh
     */
    @Override
    public void onRefresh() {
        if (fetchDirectoryTask != null) {
            fetchDirectoryTask.cancel(true);
        }
        fetchDirectoryTask = new FetchDirectoryContent(true).execute();
    }

    private void startThumbnailService() {
        if(RemoteItem.SAFW == remote.getType()){
            // safdav also serves files for thumbnails
            return;
        }
        Intent serveIntent = new Intent(getContext(), ThumbnailsLoadingService.class);
        serveIntent.putExtra(ThumbnailsLoadingService.REMOTE_ARG, remote);
        serveIntent.putExtra(ThumbnailsLoadingService.HIDDEN_PATH, thumbnailServerAuth);
        serveIntent.putExtra(ThumbnailsLoadingService.SERVER_PORT, thumbnailServerPort);
        tryStartService(context, serveIntent);
        isThumbnailsServiceRunning = true;
    }

    private void initializeThumbnailParams() {
        SecureRandom random = new SecureRandom();
        byte[] values = new byte[16];
        random.nextBytes(values);
        thumbnailServerAuth = Base64.encodeToString(values, Base64.NO_PADDING | Base64.NO_WRAP | Base64.URL_SAFE);
        thumbnailServerPort = allocatePort(0, false);
    }

    private static int allocatePort(int port, boolean allocateFallback) {
        try (ServerSocket serverSocket = new ServerSocket(port, 1, java.net.InetAddress.getLoopbackAddress())) {
            serverSocket.setReuseAddress(true);
            return serverSocket.getLocalPort();
        } catch (IOException e) {
            if (allocateFallback && port != 0) {
                return allocatePort(0, false);
            }
        }
        throw new IllegalStateException("No port available");
    }

    private void setupSearchFiltersUi() {
        FragmentActivity activity = getActivity();
        if (activity == null) return;
        searchFiltersBar = activity.findViewById(R.id.search_filters_bar);
        searchStatusBar = activity.findViewById(R.id.search_status_bar);
        searchStatusText = activity.findViewById(R.id.search_status_text);
        View cancelBtn = activity.findViewById(R.id.search_cancel_btn);
        if (cancelBtn != null) {
            cancelBtn.setOnClickListener(v -> cancelActiveSearch());
        }
        ChipGroup scopeGroup = activity.findViewById(R.id.search_scope_group);
        if (scopeGroup != null) {
            scopeGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
                if (checkedIds.isEmpty()) return;
                int id = checkedIds.get(0);
                if (id == R.id.chip_scope_recursive) {
                    searchScope = SearchScope.RECURSIVE;
                } else if (id == R.id.chip_scope_indexed) {
                    searchScope = SearchScope.INDEXED;
                    if (CacheManager.getInstance(context).getTier3EnabledRemotes().isEmpty()) {
                        Toast.makeText(context, R.string.search_indexed_enable_hint, Toast.LENGTH_LONG).show();
                    }
                } else {
                    searchScope = SearchScope.FOLDER;
                }
                searchDirContent(searchString != null ? searchString : "");
            });
        }

        Chip typeChip = activity.findViewById(R.id.chip_filter_type);
        if (typeChip != null) {
            typeChip.setOnClickListener(v -> showTypeFilterMenu(typeChip));
        }
        Chip sizeChip = activity.findViewById(R.id.chip_filter_size);
        if (sizeChip != null) {
            sizeChip.setOnClickListener(v -> showSizeFilterMenu(sizeChip));
        }
        Chip dateChip = activity.findViewById(R.id.chip_filter_date);
        if (dateChip != null) {
            dateChip.setOnClickListener(v -> showDateFilterMenu(dateChip));
        }
    }

    private void showTypeFilterMenu(Chip anchor) {
        PopupMenu menu = new PopupMenu(context, anchor);
        SearchFilter.TypeFilter[] values = SearchFilter.TypeFilter.values();
        int[] labels = {
                R.string.search_filter_all, R.string.search_filter_images, R.string.search_filter_video,
                R.string.search_filter_audio, R.string.search_filter_docs, R.string.search_filter_archives,
                R.string.search_filter_apk, R.string.search_filter_folders
        };
        for (int i = 0; i < values.length; i++) {
            menu.getMenu().add(0, i, i, labels[i]);
        }
        menu.setOnMenuItemClickListener(item -> {
            SearchFilter.TypeFilter chosen = values[item.getItemId()];
            currentSearchFilter = new SearchFilter(chosen, currentSearchFilter.getMinSizeBytes(), currentSearchFilter.getMaxAgeMs());
            anchor.setText(labels[item.getItemId()]);
            anchor.setChecked(chosen != SearchFilter.TypeFilter.ALL);
            searchDirContent(searchString != null ? searchString : "");
            return true;
        });
        menu.show();
    }

    private void showSizeFilterMenu(Chip anchor) {
        PopupMenu menu = new PopupMenu(context, anchor);
        long[] sizes = {0L, 1024L * 1024L, 10L * 1024L * 1024L, 100L * 1024L * 1024L};
        int[] labels = {
                R.string.search_filter_size_any, R.string.search_filter_size_gt_1mb,
                R.string.search_filter_size_gt_10mb, R.string.search_filter_size_gt_100mb
        };
        for (int i = 0; i < sizes.length; i++) {
            menu.getMenu().add(0, i, i, labels[i]);
        }
        menu.setOnMenuItemClickListener(item -> {
            long minSize = sizes[item.getItemId()];
            currentSearchFilter = new SearchFilter(currentSearchFilter.getType(), minSize, currentSearchFilter.getMaxAgeMs());
            anchor.setText(labels[item.getItemId()]);
            anchor.setChecked(minSize > 0L);
            searchDirContent(searchString != null ? searchString : "");
            return true;
        });
        menu.show();
    }

    private void showDateFilterMenu(Chip anchor) {
        PopupMenu menu = new PopupMenu(context, anchor);
        long day = 24L * 60L * 60L * 1000L;
        long[] ages = {0L, 7L * day, 30L * day, 365L * day};
        int[] labels = {
                R.string.search_filter_date_any, R.string.search_filter_date_7d,
                R.string.search_filter_date_30d, R.string.search_filter_date_1y
        };
        for (int i = 0; i < ages.length; i++) {
            menu.getMenu().add(0, i, i, labels[i]);
        }
        menu.setOnMenuItemClickListener(item -> {
            long maxAge = ages[item.getItemId()];
            currentSearchFilter = new SearchFilter(currentSearchFilter.getType(), currentSearchFilter.getMinSizeBytes(), maxAge);
            anchor.setText(labels[item.getItemId()]);
            anchor.setChecked(maxAge > 0L);
            searchDirContent(searchString != null ? searchString : "");
            return true;
        });
        menu.show();
    }

    private void cancelActiveSearch() {
        searchGeneration.incrementAndGet();
        if (pendingSearchRunnable != null) {
            searchDebounceHandler.removeCallbacks(pendingSearchRunnable);
        }
        Process proc = recursiveSearchProcess.getAndSet(null);
        if (proc != null) {
            proc.destroy();
        }
        if (searchStatusBar != null) {
            searchStatusBar.setVisibility(View.GONE);
        }
    }

    private void searchClicked() {
        FragmentActivity activity = getActivity();
        if (activity == null || searchBar == null || searchButton == null) return;
        InputMethodManager keyboard = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);

        if (isSearchMode) {
            cancelActiveSearch();
            searchBar.setVisibility(View.GONE);
            if (searchFiltersBar != null) {
                searchFiltersBar.setVisibility(View.GONE);
            }
            searchButton.setVisibility(View.VISIBLE);
            searchScope = SearchScope.FOLDER;
            currentSearchFilter = new SearchFilter(SearchFilter.TypeFilter.ALL, 0L, 0L);
            recyclerViewAdapter.setSearchDisplay("", false);
            searchString = "";
            ((EditText) searchBar.findViewById(R.id.search_field)).setText("");
            recyclerViewAdapter.setSearchMode(false);
            isSearchMode = false;
            recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
        } else {
            searchBar.setVisibility(View.VISIBLE);
            if (searchFiltersBar != null) {
                searchFiltersBar.setVisibility(View.VISIBLE);
            }
            searchButton.setVisibility(View.GONE);
            recyclerViewAdapter.setSearchMode(true);
            isSearchMode = true;
            EditText search = searchBar.findViewById(R.id.search_field);
            search.requestFocus();
            if (keyboard != null) {
                keyboard.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
            }
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cancelActiveSearch();
        if (searchBar != null) {
            if (searchTextWatcher != null) {
                EditText searchField = searchBar.findViewById(R.id.search_field);
                if (searchField != null) {
                    searchField.removeTextChangedListener(searchTextWatcher);
                }
                searchTextWatcher = null;
            }
            searchBar.setVisibility(View.GONE);
        }
        if (searchFiltersBar != null) searchFiltersBar.setVisibility(View.GONE);
        if (searchStatusBar != null) searchStatusBar.setVisibility(View.GONE);
        if (searchButton != null) searchButton.setVisibility(View.GONE);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (sharedPreferences != null && prefChangeListener != null) {
            sharedPreferences.unregisterOnSharedPreferenceChangeListener(prefChangeListener);
            prefChangeListener = null;
        }
        cancelActiveSearch();
        searchExecutor.shutdownNow();
    }

    private void showOpenAsDialog(FileItem fileItem) {
        OpenAsDialog openAsDialog = new OpenAsDialog();
        openAsDialog
                .setFileItem(fileItem);
        if (getFragmentManager() != null) {
            openAsDialog.show(getChildFragmentManager(), "open as");
        }
    }

    /*
     * Open As dialog callbacks
     */
    @Override
    public void onClickText(FileItem fileItem) {
        new DownloadAndOpen(DownloadAndOpen.OPEN_AS_TEXT).executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR, fileItem);
    }

    @Override
    public void onClickAudio(FileItem fileItem) {
        new StreamTask(StreamTask.OPEN_AS_AUDIO).execute(fileItem);
    }

    @Override
    public void onClickVideo(FileItem fileItem) {
        new StreamTask(StreamTask.OPEN_AS_VIDEO).execute(fileItem);
    }

    @Override
    public void onClickImage(FileItem fileItem) {
        new DownloadAndOpen(DownloadAndOpen.OPEN_AS_IMAGE).executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR, fileItem);
    }

    private RemoteItem resolveItemRemote(@Nullable FileItem item) {
        return (item != null && item.getRemote() != null) ? item.getRemote() : remote;
    }

    private Map<RemoteItem, List<FileItem>> groupItemsByRemote(List<FileItem> items) {
        Map<String, RemoteItem> remoteByName = new java.util.LinkedHashMap<>();
        Map<String, List<FileItem>> itemsByName = new java.util.LinkedHashMap<>();
        for (FileItem item : items) {
            RemoteItem target = resolveItemRemote(item);
            if (target == null) {
                continue;
            }
            String name = target.getName();
            if (!remoteByName.containsKey(name)) {
                remoteByName.put(name, target);
                itemsByName.put(name, new ArrayList<>());
            }
            itemsByName.get(name).add(item);
        }
        Map<RemoteItem, List<FileItem>> grouped = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, RemoteItem> entry : remoteByName.entrySet()) {
            grouped.put(entry.getValue(), itemsByName.get(entry.getKey()));
        }
        return grouped;
    }

    private String parentPathForItem(FileItem item, RemoteItem targetRemote) {
        String itemPath = item != null ? item.getPath() : null;
        if (itemPath == null || itemPath.isEmpty()) {
            return "//" + targetRemote.getName();
        }
        int lastSlash = itemPath.lastIndexOf('/');
        if (lastSlash <= 0) {
            return "//" + targetRemote.getName();
        }
        return itemPath.substring(0, lastSlash);
    }

    private void showFileProperties(FileItem fileItem) {
        RemoteItem targetRemote = resolveItemRemote(fileItem);
        FilePropertiesDialog filePropertiesDialog = new FilePropertiesDialog()
                .setFile(fileItem)
                .setRemote(targetRemote);
        if (targetRemote.isCrypt()) {
            filePropertiesDialog.withHashCalculations(false);
        }
        if (getFragmentManager() != null) {
            filePropertiesDialog.show(getChildFragmentManager(), "file properties");
        }
    }

    private void setBottomBarClickListeners(final View view) {
        view.findViewById(R.id.file_download).setOnClickListener(v -> {
            downloadList = new ArrayList<>(recyclerViewAdapter.getSelectedItems());
            downloadFiles();
        });

        view.findViewById(R.id.file_move).setOnClickListener(v -> moveFiles(recyclerViewAdapter.getSelectedItems()));

        view.findViewById(R.id.file_rename).setOnClickListener(v -> {
            renameItem = recyclerViewAdapter.getSelectedItems().get(0);
            renameFiles();
        });

        view.findViewById(R.id.file_delete).setOnClickListener(v -> deleteFiles(recyclerViewAdapter.getSelectedItems()));
        view.findViewById(R.id.cancel_move).setOnClickListener(v -> cancelMoveClicked());
        view.findViewById(R.id.select_move).setOnClickListener(v -> moveLocationSelected());
        view.findViewById(R.id.new_folder).setOnClickListener(v -> onCreateNewDirectory());

        EditText searchField = searchBar.findViewById(R.id.search_field);
        if (searchTextWatcher != null) {
            searchField.removeTextChangedListener(searchTextWatcher);
        }
        searchTextWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchDirContent(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {

            }
        };
        searchField.addTextChangedListener(searchTextWatcher);
    }

    private void searchDirContent(String search) {
        searchString = search != null ? search : "";
        if (pendingSearchRunnable != null) {
            searchDebounceHandler.removeCallbacks(pendingSearchRunnable);
        }

        final String querySnapshot = searchString;
        final SearchScope scopeSnapshot = searchScope;
        final SearchFilter filterSnapshot = currentSearchFilter;

        if (scopeSnapshot == SearchScope.FOLDER && querySnapshot.isEmpty() && filterSnapshot.isDefault()) {
            cancelActiveSearch();
            recyclerViewAdapter.setSearchDisplay("", false);
            List<FileItem> content = directoryObject.getDirectoryContent();
            if (!recyclerViewAdapter.getCurrentContent().equals(content)) {
                recyclerViewAdapter.newData(content);
            }
            return;
        }

        final long generation = searchGeneration.incrementAndGet();
        pendingSearchRunnable = () -> executeSearch(querySnapshot, scopeSnapshot, filterSnapshot, generation);
        long delayMs = (scopeSnapshot == SearchScope.RECURSIVE) ? 400L : 180L;
        searchDebounceHandler.postDelayed(pendingSearchRunnable, delayMs);
    }

    private void executeSearch(String query, SearchScope scope, SearchFilter filter, long generation) {
        if (!isAdded() || context == null || searchGeneration.get() != generation) return;
        Process prev = recursiveSearchProcess.getAndSet(null);
        if (prev != null) {
            prev.destroy();
        }

        if (scope == SearchScope.RECURSIVE) {
            if (searchStatusBar != null && searchStatusText != null) {
                searchStatusBar.setVisibility(View.VISIBLE);
                searchStatusText.setText(getString(R.string.search_recursive_running, 0));
            }
        } else if (searchStatusBar != null) {
            searchStatusBar.setVisibility(View.GONE);
        }

        final Context appCtx = context.getApplicationContext();
        final List<FileItem> folderSnapshot = new ArrayList<>(directoryObject.getDirectoryContent());
        final String currentPath = directoryObject.getCurrentPath();
        final int activeSort = sortOrder;

        searchExecutor.execute(() -> {
            if (searchGeneration.get() != generation) return;
            List<FileItem> results;
            boolean showPath = scope != SearchScope.FOLDER;
            boolean truncated = false;

            if (scope == SearchScope.INDEXED) {
                List<RemoteItem> allRemotes = rclone.getRemotes();
                Map<String, RemoteItem> remoteMap = new HashMap<>();
                for (RemoteItem r : allRemotes) {
                    remoteMap.put(r.getName(), r);
                }
                results = CacheManager.getInstance(appCtx).searchIndexed(query, remoteMap, filter, 300);
                if (results.size() >= 300) truncated = true;
            } else if (scope == SearchScope.RECURSIVE) {
                if (query.trim().isEmpty() && filter.isDefault()) {
                    results = folderSnapshot;
                } else {
                    int maxItems = 500;
                    final long searchStartMs = System.currentTimeMillis();
                    final StatusObject statusHelper = new StatusObject(appCtx);
                    final String procTitle = appCtx.getString(R.string.search_recursive_process_title, remote.getDisplayName());
                    List<FileItem> allItems = rclone.getDirectoryContentRecursive(
                            remote,
                            currentPath,
                            startAtRoot,
                            8,
                            maxItems,
                            recursiveSearchProcess,
                            (itemsFound, bytesFound, entryPath) -> {
                                Process proc = recursiveSearchProcess.get();
                                if (proc != null) {
                                    int pct = itemsFound <= 0
                                            ? 0
                                            : Math.min(95, Math.max(1, (int) ((itemsFound * 95.0) / (itemsFound + 300.0))));
                                    long elapsedMs = Math.max(1000L, System.currentTimeMillis() - searchStartMs);
                                    int elapsedSec = (int) (elapsedMs / 1000L);
                                    int itemsPerSec = Math.max(1, (int) ((itemsFound * 1000L) / elapsedMs));
                                    int etaSec = itemsFound <= 0 ? 0 : Math.max(1, (int) ((elapsedMs * (100 - pct)) / Math.max(pct, 1) / 1000L));
                                    String etaFormatted = itemsFound <= 0 ? "" : statusHelper.prettyPrintDuration(etaSec);
                                    String elapsedFormatted = statusHelper.prettyPrintDuration(elapsedSec);
                                    String contentText = itemsFound <= 0
                                            ? appCtx.getString(R.string.search_recursive_running, 0)
                                            : appCtx.getString(R.string.search_recursive_progress_eta, itemsFound, etaFormatted);
                                    List<String> details = new ArrayList<>();
                                    details.add(appCtx.getString(R.string.search_index_items_mapped, itemsFound));
                                    if (itemsFound > 0) {
                                        details.add(appCtx.getString(R.string.search_index_speed, itemsPerSec));
                                        details.add(appCtx.getString(R.string.sync_notification_remaining, etaFormatted));
                                    }
                                    details.add(appCtx.getString(R.string.sync_notification_elapsed, elapsedFormatted));
                                    if (entryPath != null && !entryPath.isEmpty()) {
                                        details.add(appCtx.getString(R.string.search_index_current_path, entryPath));
                                    }
                                    ProcessRegistry.updateProgress(
                                            proc,
                                            procTitle,
                                            pct,
                                            itemsFound > 0,
                                            contentText,
                                            etaFormatted,
                                            itemsFound > 0 ? itemsPerSec + " items/s" : "",
                                            details
                                    );
                                }
                                searchDebounceHandler.post(() -> {
                                    if (searchGeneration.get() == generation && isAdded() && isSearchMode && searchStatusText != null) {
                                        searchStatusText.setText(getString(R.string.search_recursive_running, itemsFound));
                                    }
                                });
                            });
                    if (allItems == null) {
                        allItems = Collections.emptyList();
                    }
                    if (allItems.size() >= maxItems) truncated = true;
                    results = SearchEngine.filterItems(allItems, query, filter, true);
                }
            } else {
                results = SearchEngine.filterItems(folderSnapshot, query, filter, false);
            }

            if (searchGeneration.get() != generation) return;
            FileComparators.sortFileItems(results, activeSort);
            final List<FileItem> finalResults = results;
            final boolean wasTruncated = truncated;

            searchDebounceHandler.post(() -> {
                if (searchGeneration.get() != generation || !isAdded() || !isSearchMode || recyclerViewAdapter == null) return;
                if (searchStatusBar != null) {
                    if (wasTruncated && searchStatusText != null) {
                        searchStatusBar.setVisibility(View.VISIBLE);
                        searchStatusText.setText(getString(R.string.search_recursive_truncated, finalResults.size()));
                    } else {
                        searchStatusBar.setVisibility(View.GONE);
                    }
                }
                recyclerViewAdapter.setSearchDisplay(query, showPath);
                recyclerViewAdapter.newData(finalResults);
            });
        });
    }

    private void cancelMoveClicked() {
        setTitle();
        recyclerViewAdapter.setMoveMode(false);
        isInMoveMode = false;
        hideMoveBar();
        fab.show();
        fab.setVisibility(View.VISIBLE);
        setFabBehaviour(true);
        showNavDrawerButtonInToolbar();
        setOptionsMenuVisibility(true);
        recyclerViewAdapter.refreshData();

        if (moveStartPath != null && !moveStartPath.equals(directoryObject.getCurrentPath())) {
            if (fetchDirectoryTask != null) {
                fetchDirectoryTask.cancel(true);
            }
            if (directoryObject.isPathInCache(moveStartPath)) {
                directoryObject.restoreFromCache(moveStartPath);
                recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
            } else {
                directoryObject.setPath(moveStartPath);
                recyclerViewAdapter.clear();
                fetchDirectoryTask = new FetchDirectoryContent(true).execute();
            }
            buildStackFromPath(moveStartPath);
            breadcrumbView.clearCrumbs();
            breadcrumbView.addCrumb(remote.getDisplayName(), "//" + remoteName);
            if (!moveStartPath.equals("//" + remoteName)) {
                breadcrumbView.buildBreadCrumbsFromPath(directoryObject.getCurrentPath());
            }
            moveStartPath = null;
        }
    }

    private void moveLocationSelected() {
        setTitle();
        hideMoveBar();
        fab.show();
        fab.setVisibility(View.VISIBLE);
        setFabBehaviour(true);
        setOptionsMenuVisibility(true);
        recyclerViewAdapter.setMoveMode(false);
        recyclerViewAdapter.refreshData();
        isInMoveMode = false;
        showNavDrawerButtonInToolbar();
        if (moveList.size() < 1) {
            Toast.makeText(context, getString(R.string.error_moving_file), Toast.LENGTH_SHORT).show();
            moveList.clear();
            moveStartPath = null;
            return;
        }
        String oldPath = moveList.get(0).getPath();
        int index = oldPath.lastIndexOf(moveList.get(0).getName());
        String path2;
        if (index > 0) {
            path2 = moveList.get(0).getPath().substring(0, index - 1);
        } else {
            path2 = "//" + remoteName;
        }
        for (FileItem moveItem : moveList) {
            EphemeralTaskManager.Companion.queueMove(this.context, remote, directoryObject.getCurrentPath(), moveItem, path2);
        }
        Toast.makeText(context, getString(R.string.moving_info), Toast.LENGTH_SHORT).show();
        moveList.clear();
        moveStartPath = null;
    }

    private void showCancelButtonInToolbar() {
        ActionBar actionbar = ((AppCompatActivity) context).getSupportActionBar();
        if (actionbar != null) {
            actionbar.setDisplayHomeAsUpEnabled(true);
            actionbar.setHomeAsUpIndicator(R.drawable.ic_cancel_white);
        }
    }

    private void showNavDrawerButtonInToolbar() {
        ActionBar actionbar = ((AppCompatActivity)context).getSupportActionBar();
        if (actionbar != null) {
            actionbar.setDisplayHomeAsUpEnabled(true);
            actionbar.setHomeAsUpIndicator(R.drawable.ic_menu);
        }
    }

    private void showSortMenu() {
        SortDialog sortDialog = new SortDialog();
        sortDialog
                .setTitle(R.string.sort)
                .setNegativeButton(R.string.cancel)
                .setPositiveButton(R.string.ok)
                .setSortOrder(sortOrder);
        sortDialog.show(getChildFragmentManager(), "sort dialog");
    }

    /*
     * Sort Dialog callback
     */
    @Override
    public void onPositiveButtonClick(int sortById, int sortOrderId) {
        if (!directoryObject.isDirectoryContentEmpty()) {
            sortSelected(sortById, sortOrderId);
        }
    }

    private void sortSelected(int sortById, int sortOrderId) {
        List<FileItem> directoryContent = directoryObject.getDirectoryContent();
        sortOrder = FileComparators.resolveSortOrder(sortById, sortOrderId);
        FileComparators.sortFileItems(directoryContent, sortOrder);
        directoryObject.setContent(directoryContent);

        if (isSearchMode) {
            List<FileItem> sortedSearch = new ArrayList<>(recyclerViewAdapter.getCurrentContent());
            FileComparators.sortFileItems(sortedSearch, sortOrder);
            recyclerViewAdapter.updateSortedData(sortedSearch);
        } else {
            recyclerViewAdapter.updateSortedData(directoryContent);
        }
        if (sortOrder > 0) {
            SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
            sharedPreferences.edit().putInt(SHARED_PREFS_SORT_ORDER, sortOrder).apply();
        }
    }

    private void sortDirectory() {
        List<FileItem> directoryContent = directoryObject.getDirectoryContent();
        FileComparators.sortFileItems(directoryContent, sortOrder);
        directoryObject.setContent(directoryContent);
    }

    private void onClickOutsideOfView() {
        if (recyclerViewAdapter.isInSelectMode()) {
            recyclerViewAdapter.cancelSelection();
        } else if (recyclerViewAdapter.isInMoveMode()) {
            cancelMoveClicked();
        }
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        this.context = context;
        isRunning = true;
    }

    @Override
    public void onStop() {
        super.onStop();
        if (isThumbnailsServiceRunning) {
            Intent intent = new Intent(context, ThumbnailsLoadingService.class);
            context.stopService(intent);
            isThumbnailsServiceRunning = false;
        }

        LocalBroadcastManager.getInstance(context).unregisterReceiver(backgroundTaskBroadcastReceiver);
    }

    @Override
    public void onDetach() {
        super.onDetach();
        if (fetchDirectoryTask != null) {
            fetchDirectoryTask.cancel(true);
        }
        if (breadcrumbView != null) {
            breadcrumbView.hideFor(this);
        }
        if (searchBar != null) {
            searchBar.setVisibility(View.GONE);
        }
        ((FragmentActivity) context).setTitle(originalToolbarTitle);
        showNavDrawerButtonInToolbar();
        isRunning = false;
        context = null;
    }

    public boolean onBackButtonPressed() {
        if (recyclerViewAdapter.isInSelectMode()) {
            recyclerViewAdapter.cancelSelection();
            showNavDrawerButtonInToolbar();
            return true;
        } else if (isSearchMode) {
            searchClicked();
            return true;
        } else if (fab.isOpen()) {
            fab.close(true);
            return true;
        } else if (pathStack.isEmpty()) {
            return false;
        }
        if (!isInMoveMode && !recyclerViewAdapter.isInSelectMode()) {
            fab.show();
        }
        if (fetchDirectoryTask != null) {
            fetchDirectoryTask.cancel(true);
        }
        swipeRefreshLayout.setRefreshing(false);
        if (fetchDirectoryTask != null) {
            fetchDirectoryTask.cancel(true);
        }
        breadcrumbView.removeLastCrumb();
        String path = pathStack.pop();
        recyclerViewAdapter.clear();
        if (!directoryObject.isContentValid(path)) {
            swipeRefreshLayout.setRefreshing(true);
            directoryObject.restoreFromCache(path);
            sortDirectory();
            recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
            if (directoryPosition.containsKey(directoryObject.getCurrentPath())) {
                int position = directoryPosition.get(directoryObject.getCurrentPath());
                recyclerViewLinearLayoutManager.scrollToPositionWithOffset(position, 10);
            }
            fetchDirectoryTask = new FetchDirectoryContent(true).execute();
        } else if (directoryObject.isPathInCache(path)) {
            directoryObject.restoreFromCache(path);
            sortDirectory();
            recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
            if (directoryPosition.containsKey(directoryObject.getCurrentPath())) {
                int position = directoryPosition.get(directoryObject.getCurrentPath());
                recyclerViewLinearLayoutManager.scrollToPositionWithOffset(position, 10);
            }
        } else {
            directoryObject.setPath(path);
            fetchDirectoryTask = new FetchDirectoryContent().execute();
        }
        return true;
    }

    @Override
    public void onFileClicked(FileItem fileItem) {
        String type = fileItem.getMimeType();
        if (type.startsWith("video/") || type.startsWith("audio/")) {
            // stream video or audio
            new StreamTask().execute(fileItem);
        } else {
            // download and open
            new DownloadAndOpen().executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR, fileItem);
        }
    }

    @Override
    public void onDirectoryClicked(FileItem fileItem, int position) {
        if (isSearchMode && fileItem.getRemote() != null && !fileItem.getRemote().getName().equals(remoteName)) {
            RemoteItem targetRemote = fileItem.getRemote();
            String targetPath = fileItem.getPath();
            searchClicked();
            Activity host = getActivity();
            if (host instanceof MainActivity) {
                ((MainActivity) host).openRemoteAtPath(targetRemote, targetPath);
            }
            return;
        }

        boolean wasDeepSearch = isSearchMode && searchScope != SearchScope.FOLDER;
        directoryPosition.put(directoryObject.getCurrentPath(), position);
        if (wasDeepSearch) {
            buildStackFromPath(fileItem.getPath());
            breadcrumbView.clearCrumbs();
            breadcrumbView.addCrumb(remote.getDisplayName(), "//" + remoteName);
            breadcrumbView.buildBreadCrumbsFromPath(fileItem.getPath());
        } else {
            breadcrumbView.addCrumb(fileItem.getName(), fileItem.getPath());
            pathStack.push(directoryObject.getCurrentPath());
        }
        swipeRefreshLayout.setRefreshing(true);
        if (!isInMoveMode && !recyclerViewAdapter.isInSelectMode()) {
            fab.show();
        }

        if (isSearchMode) {
            searchClicked();
        }

        if (fetchDirectoryTask != null) {
            fetchDirectoryTask.cancel(true);
        }

        if (!directoryObject.isContentValid(fileItem.getPath())) {
            swipeRefreshLayout.setRefreshing(true);
            directoryObject.restoreFromCache(fileItem.getPath());
            sortDirectory();
            recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
            fetchDirectoryTask = new FetchDirectoryContent(true).execute();
        } else if (directoryObject.isPathInCache(fileItem.getPath())) {
            directoryObject.restoreFromCache(fileItem.getPath());
            sortDirectory();
            recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
            swipeRefreshLayout.setRefreshing(false);
        } else {
            directoryObject.setPath(fileItem.getPath());
            recyclerViewAdapter.clear();
            fetchDirectoryTask = new FetchDirectoryContent().execute();
        }
    }

    @Override
    public void onFilesSelected() {
        handleFilesSelected();
    }

    private void handleFilesSelected() {
        int numOfSelected = recyclerViewAdapter.getNumberOfSelectedItems();

        if (numOfSelected > 0) { // something is selected
            ((FragmentActivity) context).setTitle(numOfSelected + " " + getString(R.string.selected));
            showBottomBar();
            fab.hide();
            fab.setVisibility(View.INVISIBLE);
            setFabBehaviour(false);
            setOptionsMenuVisibility(false);
            showCancelButtonInToolbar();
            if (numOfSelected > 1) {
                ((FragmentActivity) context).findViewById(R.id.file_rename).setAlpha(.5f);
                ((FragmentActivity) context).findViewById(R.id.file_rename).setClickable(false);
            } else {
                ((FragmentActivity) context).findViewById(R.id.file_rename).setAlpha(1f);
                ((FragmentActivity) context).findViewById(R.id.file_rename).setClickable(true);
            }
        }
    }

    @Override
    public void onFileDeselected() {
        if (!isInMoveMode && !recyclerViewAdapter.isInSelectMode()) {
            setTitle();
            hideBottomBar();
            fab.show();
            fab.setVisibility(View.VISIBLE);
            setFabBehaviour(true);
            setOptionsMenuVisibility(true);
            showNavDrawerButtonInToolbar();
        } else {
            handleFilesSelected();
        }
    }

    @Override
    public void onFileOptionsClicked(View view, FileItem fileItem) {
        showFileMenu(view, fileItem);
    }

    @Override
    public String[] getThumbnailServerParams() {
        return new String[]{thumbnailServerAuth + '/' + remote.getName(), String.valueOf(thumbnailServerPort)};
    }

    private void showFileMenu(View view, final FileItem fileItem) {
        final RemoteItem targetRemote = resolveItemRemote(fileItem);
        final boolean isSameRemote = targetRemote.getName().equals(remoteName);
        PopupMenu popupMenu = new PopupMenu(context, view);
        popupMenu.getMenuInflater().inflate(R.menu.file_explorer_menu, popupMenu.getMenu());
        androidx.core.view.MenuCompat.setGroupDividerEnabled(popupMenu.getMenu(), true);
        popupMenu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case R.id.action_file_properties:
                    showFileProperties(fileItem);
                    break;
                case R.id.action_open_as:
                    showOpenAsDialog(fileItem);
                    break;
                case R.id.action_serve:
                    String[] serveOptions = getResources().getStringArray(R.array.serve_options);
                    MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog);
                    builder.setItems(serveOptions, (dialog, which) -> {
                        Intent intent = new Intent(getContext(), StreamingService.class);
                        intent.putExtra(StreamingService.ALLOW_REMOTE_ACCESS, false);
                        intent.putExtra(StreamingService.ALLOW_WRITE, false);
                        switch (which) {
                            case 0: // HTTP
                                intent.putExtra(StreamingService.SERVE_PATH_ARG, fileItem.getPath());
                                intent.putExtra(StreamingService.REMOTE_ARG, targetRemote);
                                intent.putExtra(StreamingService.SERVE_PROTOCOL, StreamingService.SERVE_HTTP);
                                intent.putExtra(StreamingService.SHOW_NOTIFICATION_TEXT, true);
                                break;
                            case 1: // Webdav
                                intent.putExtra(StreamingService.SERVE_PATH_ARG, fileItem.getPath());
                                intent.putExtra(StreamingService.REMOTE_ARG, targetRemote);
                                intent.putExtra(StreamingService.SERVE_PROTOCOL, StreamingService.SERVE_WEBDAV);
                                intent.putExtra(StreamingService.SHOW_NOTIFICATION_TEXT, true);
                                break;
                            default:
                                return;
                        }
                        // GH-87: Release old server
                        context.stopService(new Intent(context, StreamingService.class));
                        tryStartService(context, intent);
                    });
                    builder.setTitle(R.string.pick_a_protocol);
                    builder.show();
                    break;
                case R.id.action_download:
                    downloadList = new ArrayList<>();
                    downloadList.add(fileItem);
                    downloadFiles();
                    break;
                case R.id.action_move:
                    moveFiles(Collections.singletonList(fileItem));
                    break;
                case R.id.action_rename:
                    renameItem = fileItem;
                    renameFiles();
                    break;
                case R.id.action_delete:
                    deleteFiles(Collections.singletonList(fileItem));
                    break;
                case R.id.action_link:
                    new LinkTask(targetRemote).execute(fileItem.getPath());
                    break;
                case R.id.action_sync:
                    showSyncDialog(targetRemote, fileItem.getPath());
                    break;
                default:
                    return false;
            }
            return true;
        });
        popupMenu.show();
        if (fileItem.isDir()) {
            popupMenu.getMenu().findItem(R.id.action_open_as).setVisible(false);
        } else {
            popupMenu.getMenu().findItem(R.id.action_sync).setVisible(false);
        }
        if (!isSameRemote) {
            // Move destination picker only browses the currently open remote.
            popupMenu.getMenu().findItem(R.id.action_move).setVisible(false);
        }
        if (!targetRemote.hasSyncSupport()) {
            // TODO: remove once destination sync is added.
            popupMenu.getMenu().findItem(R.id.action_sync).setVisible(false);
        }
        Boolean cachedLinkSupport = CacheManager.getInstance(context).getPublicLinkSupport(targetRemote.getName());
        if (!targetRemote.hasLinkSupport() || Boolean.FALSE.equals(cachedLinkSupport)) {
            popupMenu.getMenu().findItem(R.id.action_link).setVisible(false);
        }
        if (targetRemote.isRemoteType(RemoteItem.LOCAL, RemoteItem.SAFW) || targetRemote.isPathAlias()) {
            // TODO: replace with .setTitle(copy) once destination copy is added
            popupMenu.getMenu().findItem(R.id.action_download).setVisible(false);
        }
    }

    @Override
    public void onBreadCrumbClicked(String path) {
        if (fab.isOpen()) {
            fab.close(true);
        }
        if (isSearchMode) {
            searchClicked();
        }
        if (!isInMoveMode && !recyclerViewAdapter.isInSelectMode()) {
            fab.show();
        }
        if (directoryObject.getCurrentPath().equals(path)) {
            return;
        }
        swipeRefreshLayout.setRefreshing(false);
        if (fetchDirectoryTask != null) {
            fetchDirectoryTask.cancel(true);
        }
        directoryObject.setPath(path);
        //noinspection StatementWithEmptyBody
        while (!pathStack.empty() && !pathStack.pop().equals(path)) {
            // pop stack until we find path
        }
        breadcrumbView.removeCrumbsUpTo(path);
        recyclerViewAdapter.clear();

        if (!directoryObject.isContentValid(path)) {
            swipeRefreshLayout.setRefreshing(true);
            directoryObject.restoreFromCache(path);
            sortDirectory();
            recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
            if (directoryPosition.containsKey(directoryObject.getCurrentPath())) {
                int position = directoryPosition.get(directoryObject.getCurrentPath());
                recyclerViewLinearLayoutManager.scrollToPositionWithOffset(position, 10);
            }
            fetchDirectoryTask = new FetchDirectoryContent(true).execute();
        } else if (directoryObject.isPathInCache(path)) {
            directoryObject.restoreFromCache(path);
            sortDirectory();
            recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
            if (directoryPosition.containsKey(directoryObject.getCurrentPath())) {
                int position = directoryPosition.get(directoryObject.getCurrentPath());
                recyclerViewLinearLayoutManager.scrollToPositionWithOffset(position, 10);
            }
        } else {
            fetchDirectoryTask = new FetchDirectoryContent().execute();
        }
    }

    private void showSyncDialog(RemoteItem targetRemote, String path) {
        syncTargetRemote = targetRemote != null ? targetRemote : remote;
        syncRemotePath = path;

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog);

        String[] options = getResources().getStringArray(R.array.sync_direction_options);
        builder.setTitle(R.string.select_sync_direction);
        builder.setItems(options, (dialog, which) -> {
            int value = which+1;
            switch (value){
                case SyncDirectionObject.SYNC_REMOTE_TO_LOCAL: syncDirection = SyncDirectionObject.SYNC_REMOTE_TO_LOCAL; break;
                case SyncDirectionObject.COPY_LOCAL_TO_REMOTE: syncDirection = SyncDirectionObject.COPY_LOCAL_TO_REMOTE; break;
                case SyncDirectionObject.COPY_REMOTE_TO_LOCAL: syncDirection = SyncDirectionObject.COPY_REMOTE_TO_LOCAL; break;
                default: syncDirection = SyncDirectionObject.SYNC_LOCAL_TO_REMOTE; break;
            }

            Intent intent = new Intent(context, FilePicker.class);
            intent.putExtra(FilePicker.FILE_PICKER_PICK_DESTINATION_TYPE, true);
            startActivityForResult(intent, FILE_PICKER_SYNC_RESULT);
        });
        builder.show();
    }

    private void showBottomBar() {
        View bottomBar = ((FragmentActivity) context).findViewById(R.id.bottom_bar);
        if (bottomBar.getVisibility() == View.VISIBLE) {
            return;
        }
        bottomBar.setVisibility(View.VISIBLE);
        Animation animation = AnimationUtils.loadAnimation(getContext(), R.anim.fade_in_animation);
        bottomBar.startAnimation(animation);
    }

    private void hideBottomBar() {
        View bottomBar = ((FragmentActivity) context).findViewById(R.id.bottom_bar);
        if (bottomBar.getVisibility() != View.VISIBLE) {
            return;
        }
        Animation animation = AnimationUtils.loadAnimation(getContext(), R.anim.fade_out_animation);
        bottomBar.setAnimation(animation);
        bottomBar.setVisibility(View.GONE);
    }

    private void hideMoveBar() {
        View moveBar = ((FragmentActivity) context).findViewById(R.id.move_bar);
        Animation animation = AnimationUtils.loadAnimation(getContext(), R.anim.fade_out_animation);
        moveBar.setAnimation(animation);
        moveBar.setVisibility(View.GONE);
    }

    private void deleteFiles(final List<FileItem> deleteList) {
        String title = getResources().getQuantityString(R.plurals.delete_x_items, deleteList.size(), deleteList.size());
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog);
        builder
                .setTitle(title)
                .setNegativeButton(getResources().getString(R.string.cancel), null)
                .setPositiveButton(getResources().getString(R.string.delete), (dialog, which) -> {
                    recyclerViewAdapter.cancelSelection();
                    View view = getView();
                    if (view == null) {
                        enqueueDeletes(deleteList);
                        return;
                    }
                    // RC-37: defer the destructive enqueue until the Snackbar undo window elapses.
                    // Once a delete worker has started it cannot be reliably cancelled, so we only
                    // enqueue when the user lets the Snackbar time out (no Undo tap).
                    final List<FileItem> pendingDeletes = new ArrayList<>(deleteList);
                    Snackbar snackbar = Snackbar.make(view, getString(R.string.deleting_info), Snackbar.LENGTH_LONG);
                    snackbar.setAction(R.string.undo, v -> {
                        pendingDeletes.clear();
                        Toast.makeText(context, getString(R.string.cancel), Toast.LENGTH_SHORT).show();
                    });
                    snackbar.addCallback(new Snackbar.Callback() {
                        @Override
                        public void onDismissed(Snackbar transientBottomBar, int event) {
                            super.onDismissed(transientBottomBar, event);
                            if (event != DISMISS_EVENT_ACTION && !pendingDeletes.isEmpty()) {
                                enqueueDeletes(pendingDeletes);
                            }
                        }
                    });
                    snackbar.show();
                });
        if(deleteList.size() == 1) {
            builder.setMessage(getString(R.string.name_will_be_deleted, deleteList.get(0).getName()));
        }
        builder.create().show();
    }

    private void enqueueDeletes(List<FileItem> deleteList) {
        if (context == null) {
            return;
        }
        for (Map.Entry<RemoteItem, List<FileItem>> entry : groupItemsByRemote(deleteList).entrySet()) {
            RemoteItem targetRemote = entry.getKey();
            List<FileItem> items = entry.getValue();
            String refreshPath = targetRemote.getName().equals(remoteName) && (!isSearchMode || searchScope == SearchScope.FOLDER)
                    ? directoryObject.getCurrentPath()
                    : parentPathForItem(items.get(0), targetRemote);
            EphemeralTaskManager.Companion.queueDelete(this.context, targetRemote, items, refreshPath);
        }
    }

    private void renameFiles() {
        if (getFragmentManager() != null) {
            new InputDialog()
                    .setTitle(R.string.rename_file)
                    .setMessage(R.string.type_new_file_name)
                    .setNegativeButton(R.string.cancel)
                    .setPositiveButton(R.string.okay_confirmation)
                    .setFilledText(renameItem.getName())
                    .setTag("rename file")
                    .show(getChildFragmentManager(), "input dialog");
        }
    }

    private void downloadFiles() {
        Intent intent = new Intent(context, FilePicker.class);
        intent.putExtra(FilePicker.FILE_PICKER_PICK_DESTINATION_TYPE, true);
        startActivityForResult(intent, FILE_PICKER_DOWNLOAD_RESULT);
    }

    private void moveFiles(List<FileItem> moveItems) {
        if (moveItems.size() < 1) {
            return;
        }
        for (FileItem item : moveItems) {
            if (!resolveItemRemote(item).getName().equals(remoteName)) {
                Toast.makeText(context, getString(R.string.error_moving_file), Toast.LENGTH_SHORT).show();
                return;
            }
        }
        moveStartPath = directoryObject.getCurrentPath();
        moveList = new ArrayList<>(moveItems);
        recyclerViewAdapter.cancelSelection();
        recyclerViewAdapter.setMoveMode(true);
        isInMoveMode = true;
        showCancelButtonInToolbar();
        ((FragmentActivity) context).setTitle(getString(R.string.select_destination));
        ((FragmentActivity) context).findViewById(R.id.move_bar).setVisibility(View.VISIBLE);
        setOptionsMenuVisibility(false);
        fab.hide();
        fab.setVisibility(View.INVISIBLE);
        setFabBehaviour(false);
    }

    private void onCreateNewDirectory() {
        if (getFragmentManager() != null) {
            new InputDialog()
                    .setTitle(R.string.create_new_folder)
                    .setMessage(R.string.type_new_folder_name)
                    .setNegativeButton(R.string.cancel)
                    .setPositiveButton(R.string.okay_confirmation)
                    .setTag("new dir")
                    .setHint(R.string.hint_new_folder)
                    .show(getChildFragmentManager(), "input dialog");
        }
    }

    /*
     * Input Dialog callback
     */
    @Override
    public void onPositive(String tag, String input) {
        switch (tag) {
            case OPEN_SMB_SHARE_DIALOG:
                String share = input.trim();
                if (share.isEmpty() || share.equals(".") || share.equals("..")
                        || share.contains("/") || share.contains("\\")) {
                    Toast.makeText(context, R.string.smb_invalid_share_name, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (getActivity() instanceof MainActivity) {
                    Fragment dialog = getChildFragmentManager().findFragmentByTag(OPEN_SMB_SHARE_DIALOG);
                    if (dialog instanceof InputDialog) {
                        // Remove the dialog before the parent explorer enters the back stack.
                        ((InputDialog) dialog).dismissNow();
                    }
                    ((MainActivity) getActivity()).openRemoteAtPath(remote, share);
                }
                break;
            case "new dir":
                if (input.trim().length() == 0) {
                    return;
                }
                String newDir;
                if (directoryObject.getCurrentPath().equals("//" + remoteName)) {
                    newDir = input;
                } else {
                    newDir = directoryObject.getCurrentPath() + "/" + input;
                }
                new MakeDirectoryTask().execute(newDir);
                break;
            case "rename file":
                if (renameItem.getName().equals(input)) {
                    return;
                }
                recyclerViewAdapter.cancelSelection();
                RemoteItem targetRemote = resolveItemRemote(renameItem);
                String parentPath = parentPathForItem(renameItem, targetRemote);
                String newFilePath;
                if (parentPath.equals("//" + targetRemote.getName())) {
                    newFilePath = input;
                } else {
                    newFilePath = parentPath + "/" + input;
                }
                new RenameFileTask(targetRemote, parentPath).execute(renameItem.getPath(), newFilePath);
                renameItem = null;
                break;
        }
    }

    private void onUploadFiles() {
        Intent intent = new Intent(context, FilePicker.class);
        startActivityForResult(intent, FILE_PICKER_UPLOAD_RESULT);
    }

    /*
     * Go To Dialog Callback
     */
    @Override
    public void onRootClicked(boolean isSetAsDefault) {
        startAtRoot = true;
        directoryObject.clear();
        String path = "//" + remoteName;
        directoryObject.setPath(path);
        swipeRefreshLayout.setRefreshing(true);
        fetchDirectoryTask = new FetchDirectoryContent().execute();

        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences.Editor editor = sharedPreferences.edit();
        if (isSetAsDefault) {
            editor.putBoolean(getString(R.string.pref_key_go_to_default_set), true);
            editor.putBoolean(getString(R.string.pref_key_start_at_root), true);
        } else {
            editor.putBoolean(getString(R.string.pref_key_go_to_default_set), false);
        }
        editor.apply();
    }

    /*
     * Go To Dialog Callback
     */
    @Override
    public void onHomeClicked(boolean isSetAsDefault) {
        startAtRoot = false;
        directoryObject.clear();
        String path = "//" + remoteName;
        directoryObject.setPath(path);
        swipeRefreshLayout.setRefreshing(true);
        fetchDirectoryTask = new FetchDirectoryContent().execute();

        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences.Editor editor = sharedPreferences.edit();
        if (isSetAsDefault) {
            editor.putBoolean(getString(R.string.pref_key_go_to_default_set), true);
            editor.putBoolean(getString(R.string.pref_key_start_at_root), false);
        } else {
            editor.putBoolean(getString(R.string.pref_key_go_to_default_set), false);
        }
        editor.apply();
    }

    /***********************************************************************************************
     * AsyncTask classes
     ***********************************************************************************************/
    @SuppressLint("StaticFieldLeak")
    private class FetchDirectoryContent extends AsyncTask<Void, Void, List<FileItem>> {

        private boolean silentFetch;

        FetchDirectoryContent() {
            this(false);
        }

        FetchDirectoryContent(boolean silentFetch) {
            this.silentFetch = silentFetch;
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();

            if (swipeRefreshLayout != null) {
                swipeRefreshLayout.setRefreshing(true);
            }
        }

        @Override
        protected List<FileItem> doInBackground(Void... voids) {
            String curPath = directoryObject.getCurrentPath();
            CacheManager cm = CacheManager.getInstance(context);
            if (!silentFetch) {
                CacheManager.CachedListing cached = cm.getDirectoryListing(remote, curPath, startAtRoot);
                if (cached != null && !cached.isStale()) {
                    return cached.getItems();
                }
            }
            List<FileItem> fileItemList = rclone.getDirectoryContent(remote, curPath, startAtRoot);
            if (fileItemList != null) {
                cm.saveDirectoryListing(remote.getName(), curPath, fileItemList, startAtRoot);
            } else if (!silentFetch) {
                CacheManager.CachedListing fallback = cm.getDirectoryListing(remote, curPath, startAtRoot);
                if (fallback != null) {
                    return fallback.getItems();
                }
            }
            return fileItemList;
        }

        @Override
        protected void onPostExecute(List<FileItem> fileItems) {
            super.onPostExecute(fileItems);
            if (swipeRefreshLayout != null) {
                swipeRefreshLayout.setRefreshing(false);
            }
            if (null == getContext()) {
                FLog.w(TAG, "FetchDirectoryContent/onPostExecute: discarding refresh");
                return;
            }
            if (fileItems == null) {
                if (silentFetch) {
                    return;
                }
                View view = getView();
                if (view != null && remote.isDirectSmb()
                        && directoryObject.getCurrentPath().equals("//" + remoteName)) {
                    Snackbar.make(view, R.string.smb_list_shares_failed, Snackbar.LENGTH_LONG)
                            .setAction(R.string.smb_open_share, v -> showOpenSmbShareDialog())
                            .show();
                    return;
                }
                // UI-021: keep the currently-displayed content rather than blanking the list on a
                // transient rclone error; the user can pull-to-refresh to retry.
                Toast.makeText(context, getString(R.string.error_getting_dir_content), Toast.LENGTH_SHORT).show();
                return;
            }

            directoryObject.setContent(fileItems);
            sortDirectory();

            if (isSearchMode && searchString != null) {
                searchDirContent(searchString);
            } else {
                if (recyclerViewAdapter != null) {
                    if (silentFetch) {
                        recyclerViewAdapter.updateData(directoryObject.getDirectoryContent());
                    } else {
                        recyclerViewAdapter.newData(directoryObject.getDirectoryContent());
                    }
                }
            }
        }

        @Override
        protected void onCancelled() {
            super.onCancelled();
            if (swipeRefreshLayout != null) {
                swipeRefreshLayout.setRefreshing(false);
            }
        }
    }

    @SuppressLint("StaticFieldLeak")
    private class RenameFileTask extends AsyncTask<String, Void, Boolean> {

        private final RemoteItem targetRemote;
        private final String targetParentPath;
        private String pathWhenTaskStarted;

        RenameFileTask(RemoteItem targetRemote, String targetParentPath) {
            this.targetRemote = targetRemote != null ? targetRemote : remote;
            this.targetParentPath = targetParentPath;
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            pathWhenTaskStarted = directoryObject.getCurrentPath();
            swipeRefreshLayout.setRefreshing(true);
        }

        @Override
        protected Boolean doInBackground(String... strings) {
            String oldFileName = strings[0];
            String newFileName = strings[1];

            return rclone.moveTo(targetRemote, oldFileName, newFileName);
        }

        @Override
        protected void onPostExecute(Boolean result) {
            super.onPostExecute(result);
            if (!isRunning) {
                return;
            }
            if (result) {
                CacheManager.getInstance(context).invalidateDirectory(targetRemote.getName(), targetParentPath);
                Toast.makeText(context, getString(R.string.file_renamed_success), Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context, getString(R.string.error_moving_file), Toast.LENGTH_SHORT).show();

            }
            if (targetRemote.getName().equals(remoteName)) {
                directoryObject.removePathFromCache(targetParentPath);
            }
            if (!targetRemote.getName().equals(remoteName) || !pathWhenTaskStarted.equals(directoryObject.getCurrentPath())) {
                swipeRefreshLayout.setRefreshing(false);
                return;
            }
            if (fetchDirectoryTask != null) {
                fetchDirectoryTask.cancel(true);
            }
            swipeRefreshLayout.setRefreshing(false);

            fetchDirectoryTask = new FetchDirectoryContent(true).execute();
        }
    }

    @SuppressLint("StaticFieldLeak")
    private class MakeDirectoryTask extends AsyncTask<String, Void, Boolean> {

        private String pathWhenTaskStarted;

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            pathWhenTaskStarted = directoryObject.getCurrentPath();
            swipeRefreshLayout.setRefreshing(true);
        }

        @Override
        protected Boolean doInBackground(String... strings) {
            String newDir = strings[0];
            return rclone.makeDirectory(remote, newDir);
        }

        @Override
        protected void onPostExecute(Boolean result) {
            super.onPostExecute(result);
            if (!isRunning) {
                return;
            }
            if (result) {
                CacheManager.getInstance(context).invalidateDirectory(remote.getName(), pathWhenTaskStarted);
                Toast.makeText(context, getString(R.string.make_directory_success), Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context, getString(R.string.error_mkdir), Toast.LENGTH_SHORT).show();
            }
            if (!pathWhenTaskStarted.equals(directoryObject.getCurrentPath())) {
                directoryObject.removePathFromCache(pathWhenTaskStarted);
                return;
            }
            swipeRefreshLayout.setRefreshing(false);
            if (fetchDirectoryTask != null) {
                fetchDirectoryTask.cancel(true);
            }
            fetchDirectoryTask = new FetchDirectoryContent(true).execute();
        }
    }

    @SuppressLint("StaticFieldLeak")
    private class DownloadAndOpen extends AsyncTask<FileItem, Void, Boolean> {

        public static final int OPEN_AS_TEXT = 1;
        public static final int OPEN_AS_IMAGE = 2;
        private int openAs;
        private LoadingDialog loadingDialog;
        private String fileLocation;
        private Process process;
        private volatile boolean isCancelled = false;
        private String mimeType;
        private String targetRemoteLabel;
        private String loadingFileLabel;

        DownloadAndOpen() {
            this(-1);
        }

        DownloadAndOpen(int openAs) {
            this.openAs = openAs;
        }

        private void cancelProcess() {
            isCancelled = true;
            if (null != process) {
                process.destroy();
            }
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            loadingFileLabel = getString(R.string.loading_file);

            loadingDialog = new LoadingDialog()
                    .setCanCancel(false)
                    .setTitle(loadingFileLabel)
                    .setNegativeButton(getResources().getString(R.string.cancel))
                    .setOnNegativeListener(() -> {
                        cancelProcess();
                        cancel(true);
                    });
            if (getFragmentManager() != null) {
                loadingDialog.show(getChildFragmentManager(), "loading dialog");
            }
        }

        @Override
        protected Boolean doInBackground(FileItem... fileItems) {
            FileItem fileItem = fileItems[0];
            RemoteItem targetRemote = fileItem.getRemote() != null ? fileItem.getRemote() : remote;
            targetRemoteLabel = targetRemote != null ? targetRemote.getDisplayName() : null;
            mimeType = fileItem.getMimeType();
            CacheManager cacheManager = CacheManager.getInstance(context);
            File cachedFile = cacheManager.getCachedFile(
                    targetRemote.getName(),
                    fileItem.getPath(),
                    fileItem.getSize(),
                    fileItem.getModTime(),
                    fileItem.getName()
            );
            if (cachedFile != null) {
                fileLocation = cachedFile.getAbsolutePath();
                return true;
            }

            File previewCacheDir = new File(context.getCacheDir(), "preview");
            if (!previewCacheDir.exists() && !previewCacheDir.mkdirs()) {
                return false;
            }
            String safeFileName = new File(fileItem.getName().replace('\\', '/')).getName().trim();
            if (safeFileName.isEmpty() || ".".equals(safeFileName) || "..".equals(safeFileName)) {
                return false;
            }
            String saveLocation = previewCacheDir.getAbsolutePath();
            File targetFile = new File(previewCacheDir, safeFileName);
            try {
                if (!targetFile.getCanonicalPath().startsWith(previewCacheDir.getCanonicalPath() + File.separator)) {
                    return false;
                }
            } catch (IOException e) {
                return false;
            }
            if (targetFile.exists()) {
                targetFile.setWritable(true);
                targetFile.delete();
            }
            fileLocation = targetFile.getAbsolutePath();

            process = rclone.downloadFile(targetRemote, fileItem, saveLocation);
            if (process != null) {
                rclone.collectDiagnostics(process);
                ProcessRegistry.updateProgress(
                        process,
                        fileItem.getName(),
                        0,
                        false,
                        loadingFileLabel != null ? loadingFileLabel : "",
                        "",
                        "",
                        Collections.emptyList()
                );
                try {
                    process.waitFor();
                } catch (InterruptedException e) {
                    if (isCancelled) {
                        rclone.discardDiagnostics(process);
                    } else {
                        FLog.e(TAG, "DownloadAndOpen/doInBackground: error waiting for process", e);
                    }
                    return false;
                }
            }

            if (process != null && process.exitValue() == 0) {
                rclone.logErrorOutput(process);
                File savedFile = new File(fileLocation);
                File stored = cacheManager.putCachedFile(
                        targetRemote.getName(),
                        fileItem.getPath(),
                        fileItem.getSize(),
                        fileItem.getModTime(),
                        fileItem.getName(),
                        savedFile
                );
                if (stored != null) {
                    savedFile.delete();
                    fileLocation = stored.getAbsolutePath();
                } else {
                    savedFile.setReadOnly();
                }
            }

            if (process != null && process.exitValue() != 0) {
                if (isCancelled) {
                    rclone.discardDiagnostics(process);
                } else {
                    rclone.logErrorOutput(process);
                }
            }

            return process != null && process.exitValue() == 0;
        }

        @Override
        protected void onPostExecute(Boolean status) {
            super.onPostExecute(status);
            Dialogs.dismissSilently(loadingDialog);
            if (!status) {
                if (context != null && !isCancelled) {
                    Toast.makeText(context, R.string.error_downloading_file, Toast.LENGTH_SHORT).show();
                }
                return;
            }
            if (null == context) {
                FLog.e(TAG, "Cannot provide file %s using dead context", fileLocation);
                return;
            }
            File file = new File(fileLocation);
            String remoteLabel = targetRemoteLabel != null ? targetRemoteLabel : (remote != null ? remote.getDisplayName() : null);
            ApkInstallHelper.openFile(context, file, mimeType, openAs, remoteLabel, (settingsIntent, apkFile) -> {
                pendingApkInstallFile = apkFile;
                pendingApkRemoteLabel = remoteLabel;
                installPermissionLauncher.launch(settingsIntent);
                return kotlin.Unit.INSTANCE;
            });
        }
    }

    @SuppressLint("StaticFieldLeak")
    private class StreamTask extends AsyncTask<FileItem, Void, Boolean> {

        private static final String TAG = "StreamTask";
        public static final int OPEN_AS_VIDEO = 0;
        public static final int OPEN_AS_AUDIO = 1;
        private int openAs;
        private LoadingDialog loadingDialog;
        private Context appContext;
        private Intent serveIntent;
        private FileItem fileItem;
        private Intent intent;

        StreamTask() {
            this(-1);
        }

        StreamTask(int openAs) {
            this.openAs = openAs;
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            if (context != null) {
                appContext = context.getApplicationContext();
            }
            loadingDialog = new LoadingDialog()
                    .setCanCancel(false)
                    .setTitle(R.string.loading);

            if (getFragmentManager() != null) {
                loadingDialog.show(getChildFragmentManager(), "loading dialog");
            }
        }

        @Override
        protected Boolean doInBackground(FileItem... fileItems) {
            Context ctx = appContext != null ? appContext : (context != null ? context.getApplicationContext() : null);
            if (ctx == null) {
                FLog.w(TAG, "doInBackground: could not start stream, context is invalid");
                return false;
            }
            appContext = ctx;
            fileItem = fileItems[0];
            RemoteItem targetRemote = fileItem.getRemote() != null ? fileItem.getRemote() : remote;
            int port = allocatePort(0, false);
            byte[] tokenBytes = new byte[16];
            new java.security.SecureRandom().nextBytes(tokenBytes);
            String streamToken = android.util.Base64.encodeToString(
                    tokenBytes, android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING | android.util.Base64.URL_SAFE);
            serveIntent = new Intent(appContext, StreamingService.class);
            serveIntent.putExtra(StreamingService.SERVE_PATH_ARG, fileItem.getPath());
            serveIntent.putExtra(StreamingService.REMOTE_ARG, targetRemote);
            serveIntent.putExtra(StreamingService.SHOW_NOTIFICATION_TEXT, false);
            serveIntent.putExtra(StreamingService.SERVE_PORT, port);
            serveIntent.putExtra(StreamingService.SERVE_BASE_URL, streamToken);
            // GH-87: Release old stream
            appContext.stopService(new Intent(appContext, StreamingService.class));
            tryStartService(appContext, serveIntent);

            Uri uri = Uri.parse("http://127.0.0.1:" + port)
                    .buildUpon()
                    .appendPath(streamToken)
                    .appendPath(fileItem.getName())
                    .build();

            intent = new Intent(Intent.ACTION_VIEW);

            // open as takes precedence
            if (openAs == OPEN_AS_VIDEO) {
                intent.setDataAndType(uri, "video/*");
            } else if (openAs == OPEN_AS_AUDIO) {
                intent.setDataAndType(uri, "audio/*");
            } else {
                String type = fileItem.getMimeType();
                if (type.startsWith("audio/")) {
                    intent.setDataAndType(uri, "audio/*");
                } else if (type.startsWith("video/")) {
                    intent.setDataAndType(uri, "video/*");
                } else {
                    intent.setData(uri);
                }
            }

            Request request = new Request.Builder().url(uri.toString()).head().build();
            int code = -1;

            long waitTime = 30 * 1000;
            boolean available = false;
            while (waitTime > 0) {
                long waitStart = System.nanoTime();
                FLog.v(TAG, "doInBackground: HEAD %s", uri.toString());
                try (Response response = STREAM_HTTP_CLIENT.newCall(request).execute()) {
                    code = response.code();

                    if(BuildConfig.DEBUG) {
                        Map<String, List<String>> headerFields =  response.headers().toMultimap();
                        String headers = StreamSupport.stream(headerFields.keySet())
                                .map(k -> k + '=' + headerFields.get(k))
                                .collect(Collectors.joining(",", "{", "}"));
                        FLog.v(TAG, "doInBackground: Response %s", headers);
                    }
                } catch (IOException e) {
                    FLog.v(TAG, "doInBackground: Server not (yet) online");
                }

                if (code == 200) {
                    available = true;
                    break;
                }
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    // ignored
                }
                long waitEnd = System.nanoTime();
                long actualWait = (waitEnd - waitStart) / 1000000;
                waitTime -= actualWait;
            }
            return available;
        }

        @Override
        protected void onPostExecute(Boolean success) {
            Dialogs.dismissSilently(loadingDialog);
            if (!isRunning) {
                FLog.w(TAG, "Streaming failed: user navigated away before stream could load");
                if (appContext != null && serveIntent != null) {
                    appContext.stopService(serveIntent);
                }
                return;
            }
            if (success) {
                Activity activity = getActivity();
                if (null == activity) {
                    if (appContext != null && serveIntent != null) {
                        appContext.stopService(serveIntent);
                    }
                    return;
                }
                tryStartActivityForResult(activity, intent, STREAMING_INTENT_RESULT);
            } else {
                if (context != null && isAdded()) {
                    Toast.makeText(context, getString(R.string.streaming_task_failed), Toast.LENGTH_LONG).show();
                }
                if (appContext != null && serveIntent != null) {
                    appContext.stopService(serveIntent);
                }
            }
        }
    }

    @SuppressLint("StaticFieldLeak")
    private class EmptyTrashTask extends AsyncTask<Void, Void, Boolean> {

        @Override
        protected Boolean doInBackground(Void... voids) {
            return rclone.emptyTrashCan(remoteName);
        }

        @Override
        protected void onPostExecute(Boolean result) {
            super.onPostExecute(result);
            if (isRunning) {
                if (result) {
                    Toast.makeText(context, getString(R.string.trash_emptied), Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(context, getString(R.string.error_emptying_trash), Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    @SuppressLint("StaticFieldLeak")
    private class LinkTask extends AsyncTask<String, Void, Rclone.LinkResult> {

        private final RemoteItem targetRemote;
        private LoadingDialog loadingDialog;
        private String linkPath;

        LinkTask() {
            this(remote);
        }

        LinkTask(RemoteItem targetRemote) {
            this.targetRemote = targetRemote != null ? targetRemote : remote;
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            loadingDialog = new LoadingDialog()
                    .setTitle(R.string.generating_public_link);
            if (getFragmentManager() != null) {
                loadingDialog.show(getChildFragmentManager(), "loading dialog");
            }
        }

        @Override
        protected Rclone.LinkResult doInBackground(String... strings) {
            linkPath = strings[0];
            return rclone.linkWithOptions(targetRemote, linkPath, null, false);
        }

        @Override
        protected void onPostExecute(Rclone.LinkResult result) {
            Dialogs.dismissSilently(loadingDialog);
            if (null == getContext()) {
                return;
            }

            if (result == null || !result.isSuccess() || result.url == null) {
                String msg = (result != null && result.errorMessage != null)
                        ? result.errorMessage
                        : getString(R.string.error_generating_link);
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show();
                return;
            }

            LinkDialog linkDialog = new LinkDialog()
                    .setLinkUrl(result.url)
                    .setTarget(targetRemote, linkPath);
            if (getFragmentManager() != null && !getChildFragmentManager().isStateSaved()) {
                linkDialog.show(getChildFragmentManager(), "link dialog");
            }
        }

        @Override
        protected void onCancelled() {
            super.onCancelled();
            Dialogs.dismissSilently(loadingDialog);
        }
    }
}

package ca.pkay.rcloneexplorer.RemoteConfig;

import android.content.Context;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.browser.customtabs.CustomTabsIntent;
import ca.pkay.rcloneexplorer.InteractiveRunner;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.util.FLog;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/**
 * Provides utility methods for authorization of OAuth remotes
 */
public class OauthHelper {

    private static final String TAG = "OAuthHelper";
    private static final String regex = "go to the following link: ([^\\s]+)";
    private static final OauthProcessToken oauthProcessToken = new OauthProcessToken();

    // Since OAuth always blocks port 53682, only a single authentication
    // attempt is allowed at a time.
    static class OauthProcessToken {

        private volatile WeakReference<UrlAuthThread> threadAuthThread;
        private volatile WeakReference<InteractiveRunner> runner;

        public synchronized boolean acquire(UrlAuthThread controlThread) {
            boolean oldAttemptStopped = forceRelease();
            this.threadAuthThread = new WeakReference<>(controlThread);
            return oldAttemptStopped;
        }

        public synchronized boolean acquire(InteractiveRunner runner) {
            boolean oldAttemptStopped = forceRelease();
            this.runner = new WeakReference<>(runner);
            return oldAttemptStopped;
        }

        public synchronized boolean forceRelease() {
            UrlAuthThread oldThread = threadAuthThread != null ? threadAuthThread.get() : null;
            InteractiveRunner oldRunner = runner != null ? runner.get() : null;
            boolean killed = false;

            if (oldThread != null) {
                if (!oldThread.isStopped()) {
                    FLog.d(TAG, "Removing old auth attempt");
                    oldThread.forceStop();
                    killed = true;
                }
            }

            if (oldRunner != null) {
                FLog.d(TAG, "Removing old re-auth attempt");
                oldRunner.forceStop();
                killed = true;
            }

            return killed;
        }
    }

    /**
     * Ensure that an OAuth attempt can be made.
     */
    public static void registerRunner(InteractiveRunner runner) {
        oauthProcessToken.forceRelease();
        oauthProcessToken.acquire(runner);
    }

    /**
     * Cancel any active OAuth attempt and release port 53682.
     */
    public static void cancelCurrentAuth() {
        oauthProcessToken.forceRelease();
    }

    /**
     * Save the options in the rclone config file and start the OAuth authentication process
     * @param options a list of rclone options, starting with remote name and type
     * @param rclone the rclone to use
     * @param context a context to start
     * @return true if successful
     **/
    public static boolean createOptionsWithOauth(ArrayList<String> options, Rclone rclone, Context context) {
        // Since authorization uses a fixed port, shut down previous attempt.
        oauthProcessToken.forceRelease();

        if (shouldResolveOneDrivePrimaryDrive(options)) {
            return createOneDriveWithOauth(options, rclone, context);
        }

        Process process = rclone.configCreate(options);
        if (null == process) {
            return false;
        }
        UrlAuthThread currentAuth = new OauthHelper.UrlAuthThread(process, context);
        oauthProcessToken.acquire(currentAuth);
        currentAuth.start();
        drainStreamAsync(process.getInputStream());
        try {
            process.waitFor();
        } catch (InterruptedException e) {
            FLog.d(TAG, "Auth stopped by process interrupt");
            currentAuth.forceStop();
            return false;
        }
        return 0 == process.exitValue();
    }

    private static boolean shouldResolveOneDrivePrimaryDrive(List<String> options) {
        if (options == null || options.size() < 2 || !"onedrive".equals(options.get(1))) {
            return false;
        }
        String region = getOptionValue(options, "region");
        if (region != null && !region.isEmpty() && !"global".equals(region)) {
            return false;
        }
        return getOptionValue(options, "drive_id") == null
                && getOptionValue(options, "config_driveid") == null
                && getOptionValue(options, "token") == null;
    }

    private static String getOptionValue(List<String> options, String key) {
        for (int i = 2; i + 1 < options.size(); i += 2) {
            if (key.equals(options.get(i))) {
                return options.get(i + 1);
            }
        }
        return null;
    }

    /**
     * OneDrive accounts often return multiple entries from /me/drives (including internal
     * metadata/bundle drives), which causes non-interactive `rclone config create` to block
     * waiting for interactive drive selection (#386). Authorize first via `rclone authorize`,
     * resolve the user's primary drive via `/v1.0/me/drive`, and pass `drive_id` and `drive_type`
     * explicitly to `rclone config create --non-interactive`.
     */
    private static boolean createOneDriveWithOauth(ArrayList<String> options, Rclone rclone, Context context) {
        ArrayList<String> authArgs = new ArrayList<>();
        authArgs.add("onedrive");
        String clientId = getOptionValue(options, "client_id");
        String clientSecret = getOptionValue(options, "client_secret");
        if (clientId != null && !clientId.isEmpty() && clientSecret != null && !clientSecret.isEmpty()) {
            authArgs.add(clientId);
            authArgs.add(clientSecret);
        }
        authArgs.add("--auth-no-open-browser");

        Process authProcess = rclone.authorize(authArgs);
        if (authProcess == null) {
            return false;
        }

        UrlAuthThread currentAuth = new OauthHelper.UrlAuthThread(authProcess, context);
        oauthProcessToken.acquire(currentAuth);
        currentAuth.start();

        StringBuilder stdoutBuilder = new StringBuilder();
        Thread stdoutReader = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(authProcess.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    stdoutBuilder.append(line).append('\n');
                }
            } catch (IOException ignored) {
            }
        });
        stdoutReader.start();

        try {
            int authExit = authProcess.waitFor();
            stdoutReader.join(2000);
            if (authExit != 0) {
                return false;
            }
        } catch (InterruptedException e) {
            FLog.d(TAG, "OneDrive auth stopped by process interrupt");
            currentAuth.forceStop();
            return false;
        }

        Matcher tokenMatcher = Pattern.compile("--->\\s*(\\{.*?\\})\\s*<---", Pattern.DOTALL)
                .matcher(stdoutBuilder.toString());
        if (!tokenMatcher.find()) {
            FLog.e(TAG, "createOneDriveWithOauth: could not parse token from rclone authorize output");
            return false;
        }
        String tokenJson = tokenMatcher.group(1);
        if (tokenJson == null || tokenJson.isEmpty()) {
            return false;
        }

        String driveId = null;
        String driveType = null;
        try {
            JSONObject tokenObj = new JSONObject(tokenJson);
            String accessToken = tokenObj.optString("access_token", "");
            if (!accessToken.isEmpty()) {
                JSONObject driveInfo = fetchPrimaryOneDrive(accessToken);
                if (driveInfo != null) {
                    driveId = driveInfo.optString("id", null);
                    driveType = driveInfo.optString("driveType", null);
                }
            }
        } catch (JSONException e) {
            FLog.e(TAG, "createOneDriveWithOauth: invalid token JSON", e);
            return false;
        }

        if (driveId == null || driveId.isEmpty() || driveType == null || driveType.isEmpty()) {
            FLog.e(TAG, "createOneDriveWithOauth: failed to resolve primary drive_id/drive_type");
            return false;
        }

        ArrayList<String> createOptions = new ArrayList<>(options);
        createOptions.add("token");
        createOptions.add(tokenJson);
        createOptions.add("drive_id");
        createOptions.add(driveId);
        createOptions.add("drive_type");
        createOptions.add(driveType);
        createOptions.add("config_refresh_token");
        createOptions.add("false");
        createOptions.add("--non-interactive");

        Process createProcess = rclone.configCreate(createOptions);
        if (createProcess == null) {
            return false;
        }
        drainStreamAsync(createProcess.getInputStream());
        drainStreamAsync(createProcess.getErrorStream());
        try {
            return createProcess.waitFor() == 0;
        } catch (InterruptedException e) {
            createProcess.destroy();
            return false;
        }
    }

    private static JSONObject fetchPrimaryOneDrive(String accessToken) {
        HttpsURLConnection conn = null;
        try {
            URL url = new URL("https://graph.microsoft.com/v1.0/me/drive");
            conn = (HttpsURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("Authorization", "Bearer " + accessToken);
            conn.setRequestProperty("Accept", "application/json");

            if (conn.getResponseCode() != HttpsURLConnection.HTTP_OK) {
                FLog.w(TAG, "fetchPrimaryOneDrive: HTTP %d", conn.getResponseCode());
                return null;
            }

            StringBuilder response = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                }
            }
            return new JSONObject(response.toString());
        } catch (IOException | JSONException e) {
            FLog.e(TAG, "fetchPrimaryOneDrive: error querying /me/drive", e);
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static void drainStreamAsync(InputStream stream) {
        Thread drainer = new Thread(() -> {
            byte[] buffer = new byte[1024];
            try (InputStream in = stream) {
                while (in.read(buffer) != -1) {
                    // discard output to prevent pipe buffer deadlock
                }
            } catch (IOException ignored) {
            }
        });
        drainer.setDaemon(true);
        drainer.start();
    }

    /**
     * Monitor a rclone process for an authentication url and launch a browser
     * tab for the user. Note: this consumes the processes InputStream (stdout).
     */
    public static class UrlAuthThread extends Thread {
        private static final Pattern pattern = Pattern.compile(regex, 0);

        private static final String TAG = "UrlAuthThread";
        private final Process process;
        private final Context context;
        private volatile boolean stopped = false;

        public UrlAuthThread(Process process, Context context) {
            this.process = process;
            this.context = context;
        }

        public void run() {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                String line;
                while (null != (line = br.readLine())) {
                    Matcher matcher = pattern.matcher(line);
                    if (matcher.find()) {
                        String url = matcher.group(1);
                        if (url != null) {
                            launchBrowser(context, url);
                        }

                        // Do NOT break here, or the stream will be closed.
                        // When rclone then tries to write to the stream, it will receive SIGPIPE
                        // and rclone will exit confused why it can't just output its log messages.
                        // Instead, wait for rclone to close the stream.
                    }
                }
            } catch (IOException e) {
                if (stopped) {
                    FLog.v(TAG, "Authentication attempt stopped");
                    return;
                }
                stopped = true;
                FLog.e(TAG, "doInBackground: could not read auth url", e);
                process.destroy();
            }
        }

        public void forceStop() {
            stopped = true;
            process.destroy();
        }

        public boolean isStopped() {
            return stopped;
        }
    }

    static void launchBrowser(@NonNull Context context, @NonNull String url) {
        CustomTabsIntent.Builder builder = new CustomTabsIntent.Builder();
        CustomTabsIntent customTabsIntent = builder.build();
        try {
            customTabsIntent.launchUrl(context, Uri.parse(url));
        } catch (SecurityException e) {
            // This happens if a buggy third party component is registered for
            // browser intents with a non-exported activity.
            // TODO: Fix this for Android TV
            FLog.e(TAG, "Could not launch browser", e);
        }
    }

    private static class OauthAction implements InteractiveRunner.Action {

        private static final Pattern pattern = Pattern.compile(regex, 0);
        private Context context;

        public OauthAction(Context context) {
            this.context = context;
        }

        @Override
        public void onTrigger(String cliBuffer) {
            Matcher matcher = pattern.matcher(cliBuffer);
            if (matcher.find()) {
                String url = matcher.group(1);
                if (url != null) {
                    launchBrowser(context, url);
                }
            } else {
                FLog.w(TAG, "onTrigger: could not extract auth URL from buffer: %s", cliBuffer);
            }
        }

        @Override
        public String getInput() {
            return "";
        }
    }

    public static class InitOauthStep extends InteractiveRunner.Step {
        private static final String TRIGGER = "Log in and authorize rclone for access";

        /**
         * An OAuth step that launches a browser. ATTENTION: must be registered
         * with {@link OauthHelper} to allow removal in case the port is needed.
         * @param context
         */
        public InitOauthStep(Context context) {
            super(TRIGGER,  new OauthHelper.OauthAction(context));
        }
    }

    public static class OauthFinishStep extends InteractiveRunner.Step {

        private static final String TRIGGER = "Got code\n";

        public OauthFinishStep() {
            super(TRIGGER, InteractiveRunner.Step.ENDS_WITH, InteractiveRunner.Step.STDOUT,
                    new InteractiveRunner.StringAction(""));
        }

        @Override
        public long getTimeout() {
            return 5 * 60 * 1000L;
        }
    }
}

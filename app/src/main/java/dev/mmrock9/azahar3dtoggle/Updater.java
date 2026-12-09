package dev.mmrock9.azahar3dtoggle;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLDecoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

/**
 * Checks the GitHub repo's latest release and installs it through Android's PackageInstaller.
 * Android always shows its own "Update this app?" confirmation; nothing installs silently.
 */
final class Updater {

    static final String OWNER = "KisharkGIT";
    static final String REPO = "Azahar3DToggle";
    static final String LATEST_URL =
            "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";
    /** Redirects to /releases/tag/<tag>; not subject to the API's 60-requests-an-hour limit. */
    static final String LATEST_PAGE =
            "https://github.com/" + OWNER + "/" + REPO + "/releases/latest";
    static final String ACTION_INSTALL_STATUS = "dev.mmrock9.azahar3dtoggle.INSTALL_STATUS";

    private Updater() {}

    static final class Release {
        String version;
        String apkUrl;
        long size;
    }

    interface Progress {
        void onProgress(int percent);
    }

    /**
     * Blocking network call. Returns null when the repo has no published release.
     *
     * Asks github.com's "latest release" page first and reads where it redirects, because the
     * GitHub API allows only 60 unauthenticated requests an hour per network address, which a
     * busy shared network (a dorm, say) uses up. The API is the fallback.
     */
    static Release fetchLatest() throws Exception {
        try {
            return fetchViaRedirect();
        } catch (Exception first) {
            try {
                return fetchViaApi();
            } catch (Exception second) {
                throw new IOException(describe(first) + "; " + describe(second));
            }
        }
    }

    private static Release fetchViaRedirect() throws IOException {
        HttpURLConnection c = open(LATEST_PAGE);
        c.setInstanceFollowRedirects(false);
        c.setRequestMethod("HEAD");
        int code = c.getResponseCode();
        if (code < 300 || code >= 400) throw new IOException("github.com answered " + code);
        String location = c.getHeaderField("Location");
        c.disconnect();
        int at = location == null ? -1 : location.lastIndexOf("/releases/tag/");
        if (at < 0) return null; // no releases yet: GitHub sends you to the releases list
        String tag = URLDecoder.decode(location.substring(at + "/releases/tag/".length()), "UTF-8");
        Release r = new Release();
        r.version = stripV(tag);
        // The release workflow always names the asset Azahar3DToggle-<versionName>.apk
        r.apkUrl = "https://github.com/" + OWNER + "/" + REPO + "/releases/download/"
                + tag + "/Azahar3DToggle-" + r.version + ".apk";
        r.size = -1;
        return r.version.isEmpty() ? null : r;
    }

    private static String describe(Exception e) {
        if (e instanceof UnknownHostException) return "no internet connection";
        if (e instanceof SocketTimeoutException) return "timed out";
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }

    private static Release fetchViaApi() throws Exception {
        HttpURLConnection c = open(LATEST_URL);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        int code = c.getResponseCode();
        if (code == 404) return null;
        if (code == 403 || code == 429) throw new IOException("GitHub's update limit for this network was reached");
        if (code != 200) throw new IOException("GitHub API answered " + code);
        JSONObject o;
        try (InputStream in = c.getInputStream()) {
            o = new JSONObject(readAll(in));
        }
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null;
        Release r = new Release();
        r.version = stripV(o.optString("tag_name", ""));
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.optString("name").toLowerCase().endsWith(".apk")) {
                    r.apkUrl = a.optString("browser_download_url", null);
                    r.size = a.optLong("size", -1);
                    break;
                }
            }
        }
        return (r.apkUrl == null || r.version.isEmpty()) ? null : r;
    }

    /** Streams the APK into an install session and commits it. Blocking; run off the main thread. */
    static void downloadAndInstall(Context ctx, Release r, Progress progress) throws Exception {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        if (r.size > 0) params.setSize(r.size);
        int sessionId = pi.createSession(params);
        PackageInstaller.Session session = pi.openSession(sessionId);
        boolean committed = false;
        try {
            HttpURLConnection c = open(r.apkUrl);
            if (c.getResponseCode() != 200) throw new IOException("Download failed (" + c.getResponseCode() + ")");
            long total = c.getContentLengthLong();
            if (total <= 0) total = r.size;
            try (InputStream in = c.getInputStream();
                 OutputStream out = session.openWrite("base.apk", 0, total > 0 ? total : -1)) {
                byte[] buf = new byte[16384];
                long done = 0;
                int lastPct = -1;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    if (total > 0 && progress != null) {
                        int pct = (int) (done * 100 / total);
                        if (pct != lastPct) {
                            lastPct = pct;
                            progress.onProgress(pct);
                        }
                    }
                }
                session.fsync(out);
            }
            Intent status = new Intent(ctx, MainActivity.class)
                    .setAction(ACTION_INSTALL_STATUS)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE; // system adds the result
            PendingIntent pending = PendingIntent.getActivity(ctx, sessionId, status, flags);
            session.commit(pending.getIntentSender());
            committed = true;
        } finally {
            session.close();
            if (!committed) {
                try {
                    pi.abandonSession(sessionId);
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** Numeric, dot-separated comparison: "1.10" > "1.9". */
    static int compareVersions(String a, String b) {
        String[] x = a.split("[^0-9]+");
        String[] y = b.split("[^0-9]+");
        int len = Math.max(x.length, y.length);
        for (int i = 0; i < len; i++) {
            int xi = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int yi = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (xi != yi) return xi < yi ? -1 : 1;
        }
        return 0;
    }

    static String stripV(String tag) {
        return (tag.startsWith("v") || tag.startsWith("V")) ? tag.substring(1) : tag;
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", "Azahar3DToggle");
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        return c;
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }
}

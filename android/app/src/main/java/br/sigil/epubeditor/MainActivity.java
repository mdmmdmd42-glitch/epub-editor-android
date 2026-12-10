package br.sigil.epubeditor;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.util.Log;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import androidx.webkit.WebViewAssetLoader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String TAG = "EpubStudio";
    private static final int REQ_EPUB = 11;     // native picker (window.Android.openEpub)
    private static final int REQ_CHOOSER = 12;  // <input type=file> fallback
    private static final long MAX_B64_CHARS = 160L * 1024 * 1024;

    private WebView wv;
    private ValueCallback<Uri[]> chooserCb;
    private volatile Uri pickedUri;

    // ---------- helpers ----------
    private void toast(final String m) {
        Log.i(TAG, "toast: " + m);
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try { Toast.makeText(getApplicationContext(), m, Toast.LENGTH_LONG).show(); } catch (Throwable ignore) { }
            }
        });
    }

    private void js(final String code) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try { if (wv != null) wv.evaluateJavascript(code, null); } catch (Throwable e) { Log.e(TAG, "js", e); }
            }
        });
    }

    private String displayName(Uri u) {
        Cursor c = null;
        try {
            c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) return n;
            }
        } catch (Throwable e) {
            Log.w(TAG, "displayName", e);
        } finally {
            if (c != null) c.close();
        }
        String s = u.getLastPathSegment();
        return s != null ? s : "book.epub";
    }

    private long displaySize(Uri u) {
        Cursor c = null;
        try {
            c = getContentResolver().query(u, new String[]{OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (Throwable e) {
            Log.w(TAG, "displaySize", e);
        } finally {
            if (c != null) c.close();
        }
        return -1;
    }

    // ---------- crash recorder: the next launch tells you what killed the app ----------
    private void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringWriter sw = new StringWriter();
                    e.printStackTrace(new PrintWriter(sw));
                    FileOutputStream f = openFileOutput("last_crash.txt", MODE_PRIVATE);
                    f.write(sw.toString().getBytes(StandardCharsets.UTF_8));
                    f.close();
                } catch (Throwable ignore) { }
                if (old != null) old.uncaughtException(t, e);
            }
        });
    }

    private void showPreviousCrash() {
        try {
            File f = new File(getFilesDir(), "last_crash.txt");
            if (!f.exists()) return;
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            f.delete();
            String first = s.split("\n")[0];
            Log.e(TAG, "previous crash:\n" + s);
            toast("The app closed last time: " + first);
        } catch (Throwable ignore) { }
    }

    // ---------- lifecycle ----------
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        installCrashRecorder();
        try {
            wv = new WebView(this);
            setContentView(wv);
            WebSettings s = wv.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setAllowFileAccess(false);
            if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                WebView.setWebContentsDebuggingEnabled(true);
            }
            final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .addPathHandler("/picked/", new PickedHandler())
                .build();
            wv.setWebViewClient(new WebViewClient() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest r) {
                    return loader.shouldInterceptRequest(r.getUrl());
                }
                @Override
                public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail d) {
                    Log.e(TAG, "render process gone, crashed=" + d.didCrash());
                    toast("The page process stopped (" + (d.didCrash() ? "crashed" : "killed by Android") + "). Reloading.");
                    try { view.destroy(); } catch (Throwable ignore) { }
                    recreate();
                    return true;
                }
            });
            wv.setWebChromeClient(new WebChromeClient() {
                @Override
                public boolean onConsoleMessage(ConsoleMessage m) {
                    Log.i(TAG, "console: " + m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                    return false;
                }
                @Override
                public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                    try {
                        if (chooserCb != null) { chooserCb.onReceiveValue(null); chooserCb = null; }
                        chooserCb = cb;
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("*/*");
                        startActivityForResult(Intent.createChooser(i, "Abrir EPUB"), REQ_CHOOSER);
                        return true;
                    } catch (Throwable e) {
                        Log.e(TAG, "onShowFileChooser", e);
                        toast("File chooser failed: " + e);
                        ValueCallback<Uri[]> c = chooserCb != null ? chooserCb : cb;
                        chooserCb = null;
                        try { c.onReceiveValue(null); } catch (Throwable ignore) { }
                        return true;
                    }
                }
            });
            wv.addJavascriptInterface(new Bridge(), "Android");
            wv.loadUrl("https://appassets.androidplatform.net/assets/index.html");
        } catch (Throwable e) {
            Log.e(TAG, "startup", e);
            toast("Startup error: " + e);
        }
        showPreviousCrash();
    }

    // ---------- serves the picked file to the page at /picked/book.epub ----------
    private class PickedHandler implements WebViewAssetLoader.PathHandler {
        @Override
        public WebResourceResponse handle(String path) {
            try {
                Uri u = pickedUri;
                if (u == null) return fail(404, "No file has been picked");
                InputStream in = getContentResolver().openInputStream(u);
                if (in == null) return fail(500, "Android could not open the picked file");
                Map<String, String> h = new HashMap<String, String>();
                h.put("Cache-Control", "no-store");
                return new WebResourceResponse("application/epub+zip", null, 200, "OK", h, in);
            } catch (Throwable e) {
                Log.e(TAG, "picked handler", e);
                return fail(500, String.valueOf(e));
            }
        }
    }

    private WebResourceResponse fail(int code, String msg) {
        return new WebResourceResponse("text/plain", "utf-8", code, code == 404 ? "Not Found" : "Error",
            new HashMap<String, String>(), new ByteArrayInputStream(msg.getBytes(StandardCharsets.UTF_8)));
    }

    // ---------- native file picker ----------
    private void launchPicker() {
        try {
            if (wv == null) { toast("The editor page is not ready yet"); return; }
            if (isFinishing()) return;
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/epub+zip");
            if (i.resolveActivity(getPackageManager()) == null) {
                Log.w(TAG, "resolveActivity returned null; trying anyway");
            }
            Intent c = Intent.createChooser(i, "Abrir EPUB");
            if (c == null) { toast("Could not build the file picker"); return; }
            try {
                startActivityForResult(c, REQ_EPUB);
            } catch (ActivityNotFoundException | SecurityException e1) {
                Log.w(TAG, "GET_CONTENT failed, trying OPEN_DOCUMENT", e1);
                Intent d = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                d.addCategory(Intent.CATEGORY_OPENABLE);
                d.setType("*/*");
                d.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/epub+zip", "application/octet-stream"});
                startActivityForResult(d, REQ_EPUB);
            }
            toast("Picker opened");
        } catch (ActivityNotFoundException e) {
            Log.e(TAG, "no picker", e);
            toast("No app on this phone can pick files: " + e.getMessage());
        } catch (Throwable e) {
            Log.e(TAG, "launchPicker", e);
            toast("Could not open the file picker: " + e);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_CHOOSER) {
            ValueCallback<Uri[]> cb = chooserCb;
            chooserCb = null;
            if (cb == null) return;
            Uri[] r = null;
            try {
                if (res == RESULT_OK && data != null) r = WebChromeClient.FileChooserParams.parseResult(res, data);
            } catch (Throwable e) {
                Log.e(TAG, "parseResult", e);
                toast("File chooser result failed: " + e.getMessage());
            }
            try { cb.onReceiveValue(r); } catch (Throwable e) { Log.e(TAG, "onReceiveValue", e); }
            return;
        }
        if (req != REQ_EPUB) return;
        try {
            Uri u = (res == RESULT_OK && data != null) ? data.getData() : null;
            if (u == null) {
                Log.i(TAG, "picker closed without a file");
                js("window.nativeEpubCancel&&window.nativeEpubCancel()");
                return;
            }
            pickedUri = u;
            String name = displayName(u);
            long size = displaySize(u);
            Log.i(TAG, "picked " + name + " " + size + " " + u);
            js("window.nativeEpub&&window.nativeEpub(" + JSONObject.quote(name) + "," + size + ")");
        } catch (Throwable e) {
            Log.e(TAG, "onActivityResult", e);
            toast("Could not read the picked file: " + e);
        }
    }

    // ---------- bridge for the page ----------
    public class Bridge {
        @JavascriptInterface
        public void openEpub() {
            runOnUiThread(new Runnable() {
                @Override public void run() { launchPicker(); }
            });
        }

        @JavascriptInterface
        public void log(String m) {
            Log.i(TAG, "JS: " + m);
        }

        @JavascriptInterface
        public void open(final String u) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        if (u == null || u.isEmpty()) { toast("No link to open"); return; }
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable e) {
                        toast("Cannot open link: " + e.getMessage());
                    }
                }
            });
        }

        @JavascriptInterface
        public String save(String name, String b64) {
            try {
                if (name == null || name.trim().isEmpty()) return "ERR:missing file name";
                if (b64 == null) return "ERR:no data to save";
                if (b64.length() > MAX_B64_CHARS) return "ERR:file is too large to save (" + (b64.length() / 1048576) + " MB)";
                byte[] data = Base64.decode(b64, Base64.DEFAULT);
                if (data.length == 0) return "ERR:nothing to save: the data is empty or not valid base64";
                String lo = name.toLowerCase(Locale.ROOT);
                String mime = lo.endsWith(".docx") ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    : lo.endsWith(".html") ? "text/html"
                    : lo.endsWith(".md") ? "text/markdown"
                    : lo.endsWith(".txt") ? "text/plain"
                    : "application/epub+zip";
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, mime);
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) return "ERR:Android refused to create the file in Downloads";
                OutputStream o = getContentResolver().openOutputStream(u);
                if (o == null) return "ERR:could not open the output file";
                try { o.write(data); } finally { o.close(); }
                return "OK:" + displayName(u);
            } catch (OutOfMemoryError e) {
                return "ERR:out of memory while saving (the file is too large)";
            } catch (Throwable e) {
                Log.e(TAG, "save", e);
                return "ERR:" + e;
            }
        }
    }
}

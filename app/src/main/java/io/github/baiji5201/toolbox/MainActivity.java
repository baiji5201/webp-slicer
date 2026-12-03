package io.github.baiji5201.toolbox;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;

import java.io.OutputStream;

public class MainActivity extends Activity {

    private static final int REQ_FILE = 1001;

    private WebView wv;
    private ValueCallback<Uri[]> filePathCallback;

    private static final String PREF = "cfg";
    private static final String KS = "AndroidKeyStore";
    private static final String KA = "tbx_k";

    private javax.crypto.SecretKey kKey() {
        try {
            java.security.KeyStore ks = java.security.KeyStore.getInstance(KS);
            ks.load(null);
            if (!ks.containsAlias(KA)) {
                javax.crypto.KeyGenerator kg = javax.crypto.KeyGenerator.getInstance("AES", KS);
                android.security.keystore.KeyGenParameterSpec spec =
                        new android.security.keystore.KeyGenParameterSpec.Builder(KA,
                                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT |
                                android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                                .setKeySize(256)
                                .build();
                kg.init(spec);
                return kg.generateKey();
            }
            return (javax.crypto.SecretKey) ks.getKey(KA, null);
        } catch (Exception e) {
            return null;
        }
    }

    private String tkPut(String t) {
        try {
            javax.crypto.SecretKey k = kKey();
            if (k == null) return null;
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, k);
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(t.getBytes("UTF-8"));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            String v = "v1:" + Base64.encodeToString(all, Base64.NO_WRAP);
            getSharedPreferences(PREF, 0).edit().putString("tk_e", v).remove("tk").apply();
            return v;
        } catch (Exception e) {
            return null;
        }
    }

    private String tkGet() {
        android.content.SharedPreferences sp = getSharedPreferences(PREF, 0);
        String v = sp.getString("tk_e", "");
        if (v != null && v.startsWith("v1:")) {
            try {
                byte[] all = Base64.decode(v.substring(3), Base64.DEFAULT);
                javax.crypto.SecretKey k = kKey();
                if (k != null) {
                    javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
                    c.init(javax.crypto.Cipher.DECRYPT_MODE, k,
                            new javax.crypto.spec.GCMParameterSpec(128, all, 0, 12));
                    String t = new String(c.doFinal(all, 12, all.length - 12), "UTF-8");
                    if (t.length() > 20) return t;
                }
            } catch (Exception e) {
            }
        }
        String old = sp.getString("tk", "");
        if (old != null && old.length() > 20) {
            tkPut(old);
            return old;
        }
        return "";
    }


    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        WebView.setWebContentsDebuggingEnabled(false);
        wv = new WebView(this);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);

        wv.setBackgroundColor(0xFF120E14);
        wv.addJavascriptInterface(new Bridge(), "BW");

        wv.setDownloadListener(new android.webkit.DownloadListener() {
            @Override
            public void onDownloadStart(String url, String ua, String cd,
                                        String mime, long len) {
                try {
                    android.app.DownloadManager dm = (android.app.DownloadManager)
                            getSystemService(DOWNLOAD_SERVICE);
                    android.app.DownloadManager.Request r =
                            new android.app.DownloadManager.Request(Uri.parse(url));
                    r.setTitle("ToolBox update");
                    r.setMimeType("application/vnd.android.package-archive");
                    r.setNotificationVisibility(
                            android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                            "ToolBox/toolbox_update.apk");
                    dm.enqueue(r);
                    toast("Download started - tap the notification to install");
                } catch (Exception e) {
                    toast("Download failed: " + e.getMessage());
                }
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view,
                                             ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;

                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                try {
                    startActivityForResult(Intent.createChooser(intent, "Pick file"), REQ_FILE);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
            }
        });

        setContentView(wv, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        wv.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            if (filePathCallback == null) {
                return;
            }
            Uri[] result = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) {
                        result[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            filePathCallback.onReceiveValue(result);
            filePathCallback = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    public class Bridge {

        @JavascriptInterface
        public void saveFile(String name, String b64) {
            try {
                byte[] data = Base64.decode(b64, Base64.DEFAULT);
                if (data == null || data.length == 0) {
                    toast("空文件");
                    return;
                }
                if (name == null || name.length() == 0) {
                    name = "toolbox_out.bin";
                }
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, guessMime(name));
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/ToolBox");
                Uri uri = getContentResolver()
                        .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) {
                    toast("Insert to Downloads failed");
                    return;
                }
                OutputStream os = getContentResolver().openOutputStream(uri);
                os.write(data);
                os.flush();
                os.close();
                toast("Saved: Download/ToolBox/" + name);
            } catch (Exception e) {
                toast("Save failed: " + e.getMessage());
            }
        }

        @JavascriptInterface
        public String version() {
            try {
                android.content.pm.PackageInfo pi =
                        getPackageManager().getPackageInfo(getPackageName(), 0);
                String vn = pi.versionName == null ? "?" : pi.versionName;
                int vc = android.os.Build.VERSION.SDK_INT >= 28
                        ? (int) pi.getLongVersionCode() : pi.versionCode;
                return vn + "|" + vc;
            } catch (Exception e) {
                return "?|0";
            }
        }

        @JavascriptInterface
        public String httpGet(String url) {
            java.net.HttpURLConnection c = null;
            try {
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(12000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "ToolBox");
                c.setInstanceFollowRedirects(true);
                int code = c.getResponseCode();
                if (code != 200) return "!ERR " + code;
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                return bo.toString("UTF-8");
            } catch (Exception e) {
                return "!ERR " + e.getMessage();
            } finally {
                if (c != null) c.disconnect();
            }
        }

        @JavascriptInterface
        public boolean hasToken() {
            return tkGet().length() > 20;
        }

        @JavascriptInterface
        public boolean saveToken(String t) {
            if (t == null) return false;
            t = t.trim();
            if (t.length() < 20) return false;
            return tkPut(t) != null;
        }

        @JavascriptInterface
        public String uploadShare(String name, String b64) {
            try {
                String tk = tkGet();
                if (tk.length() < 20) return "ERR no-token";
                byte[] data = Base64.decode(b64, Base64.DEFAULT);
                String safe = (name == null || name.length() == 0) ? "file.bin"
                        : name.replaceAll("[^A-Za-z0-9._-]", "_");
                String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",
                        java.util.Locale.US).format(new java.util.Date());
                String path = "s/" + stamp + "-" + safe;
                org.json.JSONObject jo = new org.json.JSONObject();
                jo.put("message", "share " + safe);
                jo.put("content", Base64.encodeToString(data, Base64.NO_WRAP));
                String body = jo.toString();
                java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                        new java.net.URL("https://api.github.com/repos/baiji5201/webp-slicer/contents/"
                                + path).openConnection();
                c.setRequestMethod("PUT");
                c.setDoOutput(true);
                c.setConnectTimeout(15000);
                c.setReadTimeout(90000);
                c.setRequestProperty("Authorization", "token " + tk);
                c.setRequestProperty("User-Agent", "ToolBox");
                c.setRequestProperty("Content-Type", "application/json");
                java.io.OutputStream os = c.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.flush();
                os.close();
                int code = c.getResponseCode();
                c.disconnect();
                if (code != 200 && code != 201) return "ERR HTTP " + code;
                return "OK https://baiji5201.github.io/webp-slicer/" + path;
            } catch (Exception e) {
                return "ERR " + e.getMessage();
            }
        }

        @JavascriptInterface
        public void openDownloads() {
            try {
                java.io.File box = new java.io.File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "ToolBox");
                String docId = "primary:Download/ToolBox";
                if (!box.exists()) {
                    try {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, "readme.txt");
                        cv.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                        cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                                Environment.DIRECTORY_DOWNLOADS + "/ToolBox");
                        Uri u = getContentResolver()
                                .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                        OutputStream os = getContentResolver().openOutputStream(u);
                        os.write("Files made by ToolBox go here.".getBytes("UTF-8"));
                        os.flush();
                        os.close();
                    } catch (Exception ignored) {
                        docId = "primary:Download";
                    }
                }
                Uri uri = android.provider.DocumentsContract.buildDocumentUri(
                        "com.android.externalstorage.documents", docId);
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(uri,
                        android.provider.DocumentsContract.Document.MIME_TYPE_DIR);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                i.setComponent(new android.content.ComponentName(
                        "com.google.android.documentsui",
                        "com.android.documentsui.files.FilesActivity"));
                try {
                    startActivity(i);
                } catch (Exception e) {
                    i.setComponent(null);
                    startActivity(Intent.createChooser(i, "Open folder"));
                }
            } catch (Exception e) {
                toast("No file manager: " + e.getMessage());
            }
        }

        private String guessMime(String n) {
            String l = n.toLowerCase();
            if (l.endsWith(".png")) return "image/png";
            if (l.endsWith(".webp")) return "image/webp";
            if (l.endsWith(".gif")) return "image/gif";
            if (l.endsWith(".jpg") || l.endsWith(".jpeg")) return "image/jpeg";
            if (l.endsWith(".zip")) return "application/zip";
            return "application/octet-stream";
        }
    }

    private void toast(final String m) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(MainActivity.this, m, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (wv != null && wv.canGoBack()) {
            wv.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (wv != null) {
            wv.destroy();
            wv = null;
        }
        super.onDestroy();
    }
}

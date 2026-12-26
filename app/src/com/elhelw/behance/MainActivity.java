package com.elhelw.behance;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

public class MainActivity extends Activity {

    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    private static final int STORAGE_PERMISSION = 7;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private EditText urlField;
    private Button goButton;
    private Button pasteButton;
    private Button openButton;
    private TextView statusView;
    private ProgressBar progress;
    private WebView web;

    private String projectUrl;
    private String folder = "project";
    private String pendingUrl;
    private int rounds;
    private boolean busy;
    private boolean downloading;
    private Uri lastSaved;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_main);

        urlField = (EditText) findViewById(R.id.url);
        goButton = (Button) findViewById(R.id.go);
        pasteButton = (Button) findViewById(R.id.paste);
        openButton = (Button) findViewById(R.id.open);
        statusView = (TextView) findViewById(R.id.status);
        progress = (ProgressBar) findViewById(R.id.progress);
        web = (WebView) findViewById(R.id.web);

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString(UA);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                // A fresh page (including Behance's own check page clearing itself) gets a fresh window.
                rounds = 0;
                ui.postDelayed(collect, 2000);
            }
        });

        pasteButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                CharSequence clip = clipboard();
                if (clip != null && clip.length() > 0) {
                    urlField.setText(clip);
                } else {
                    say("الحافظة فاضية.");
                }
            }
        });

        goButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                start();
            }
        });

        openButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openLast();
            }
        });

        Intent intent = getIntent();
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction())) {
            String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (shared != null && shared.trim().length() > 0) {
                urlField.setText(shared.trim());
                start();
            }
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }

    private CharSequence clipboard() {
        ClipboardManager manager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager == null) {
            return null;
        }
        ClipData clip = manager.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            return null;
        }
        return clip.getItemAt(0).coerceToText(this);
    }

    private void start() {
        if (busy) {
            say("استنى التحميل اللي شغال يخلص الأول.");
            return;
        }
        String url = cleanUrl(urlField.getText().toString().trim());
        if (url == null) {
            say("الرابط لازم يكون مشروع من بيهانس فيه /gallery/.");
            return;
        }
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingUrl = url;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    STORAGE_PERMISSION);
            return;
        }
        begin(url);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code == STORAGE_PERMISSION && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED && pendingUrl != null) {
            begin(pendingUrl);
        } else if (code == STORAGE_PERMISSION) {
            say("محتاج إذن التخزين عشان أحفظ الصور على الجهاز.");
        }
    }

    private void begin(String url) {
        busy = true;
        downloading = false;
        rounds = 0;
        lastSaved = null;
        projectUrl = url;
        folder = BehanceParser.folderName(url);
        openButton.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        say("بيفتح المشروع…");
        web.loadUrl(url);
        ui.postDelayed(watchdog, 25000);
    }

    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            if (busy && !downloading) {
                say("الصفحة بتتأخر… بجرب أقرأ المشروع مباشرة.");
                directFetch();
            }
        }
    };

    private final Runnable collect = new Runnable() {
        @Override
        public void run() {
            if (!busy || downloading) {
                return;
            }
            web.evaluateJavascript(readScript(), new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String value) {
                    if (!busy || downloading) {
                        return;
                    }
                    List<String> ids = BehanceParser.imageIds(unquote(value));
                    if (!ids.isEmpty()) {
                        download(ids);
                        return;
                    }
                    rounds++;
                    if (rounds < 5) {
                        ui.postDelayed(collect, 2500);
                    } else {
                        directFetch();
                    }
                }
            });
        }
    };

    private String readScript() {
        try {
            InputStream stream = getResources().openRawResource(R.raw.collect);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            stream.close();
            return new String(out.toByteArray(), "UTF-8");
        } catch (Exception error) {
            return "";
        }
    }

    private static String unquote(String value) {
        if (value == null || "null".equals(value)) {
            return "";
        }
        try {
            return new org.json.JSONArray("[" + value + "]").getString(0);
        } catch (Exception error) {
            return value;
        }
    }

    private void directFetch() {
        if (downloading) {
            return;
        }
        downloading = true;
        say("بجيب صفحة المشروع…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String page = get(projectUrl);
                List<String> ids = BehanceParser.imageIds(page);
                if (ids.isEmpty()) {
                    downloading = false;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            say("مقدرتش ألاقي صور في المشروع ده. اتأكد إن المشروع عام وفيه صور، وإن الرابط صح.");
                        }
                    });
                    return;
                }
                downloading = false;
                download(ids);
            }
        }).start();
    }

    private void download(final List<String> ids) {
        if (downloading) {
            return;
        }
        downloading = true;
        ui.removeCallbacks(watchdog);
        final int total = ids.size();
        say("لقيت " + total + " صورة. ببدأ التحميل…");
        progress.setVisibility(View.VISIBLE);
        progress.setMax(total);
        progress.setProgress(0);

        new Thread(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                int failed = 0;
                for (int i = 0; i < ids.size(); i++) {
                    final int number = i + 1;
                    final String id = ids.get(i);
                    byte[] data = null;
                    List<String> candidates = BehanceParser.candidates(id);
                    for (int c = 0; c < candidates.size() && data == null; c++) {
                        data = bytes(candidates.get(c));
                    }
                    if (data == null) {
                        failed++;
                    } else {
                        String name = String.format("%02d_", number) + id;
                        Uri saved = Store.save(MainActivity.this, data, name, mimeOf(id), folder);
                        if (saved == null) {
                            failed++;
                        } else {
                            ok++;
                            lastSaved = saved;
                        }
                    }
                    final int done = number;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            progress.setProgress(done);
                            say("اتحمّل " + done + " من " + total + "…");
                        }
                    });
                }
                final int doneOk = ok;
                final int doneFailed = failed;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        finishRun(doneOk, doneFailed);
                    }
                });
            }
        }).start();
    }

    private void finishRun(int ok, int failed) {
        busy = false;
        downloading = false;
        progress.setVisibility(View.GONE);
        if (ok > 0) {
            say("خلصت: " + ok + " صورة" + (failed > 0 ? " و" + failed + " فشلت" : "")
                    + ".\nاتحفظوا في Pictures/Behance/" + folder);
            openButton.setVisibility(View.VISIBLE);
        } else {
            say("مقدرتش أنزّل الصور. جرب تاني، ولو المشروع خاص مش هيشتغل.");
        }
    }

    private void openLast() {
        if (lastSaved == null) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(lastSaved, mimeOf(lastSaved.toString()));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception error) {
            Toast.makeText(this, "مفيش تطبيق يفتح الصورة.", Toast.LENGTH_SHORT).show();
        }
    }

    private String get(String address) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(25000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", UA);
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            return new String(readAll(connection), "UTF-8");
        } catch (Exception error) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private byte[] bytes(String address) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", UA);
            connection.setRequestProperty("Referer", "https://www.behance.net/");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            byte[] data = readAll(connection);
            if (data.length < 1000) {
                return null;
            }
            return data;
        } catch (Exception error) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static byte[] readAll(HttpURLConnection connection) throws Exception {
        InputStream stream = connection.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int read;
        while ((read = stream.read(buffer)) > 0) {
            out.write(buffer, 0, read);
            if (out.size() > 48 * 1024 * 1024) {
                break;
            }
        }
        stream.close();
        return out.toByteArray();
    }

    private static String mimeOf(String name) {
        String lower = name.toLowerCase();
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        return "image/jpeg";
    }

    private static String cleanUrl(String raw) {
        if (raw == null || raw.length() == 0) {
            return null;
        }
        String url = raw;
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        if (!BehanceParser.isProjectUrl(url)) {
            return null;
        }
        return url;
    }

    private void say(String text) {
        statusView.setText(text);
    }
}

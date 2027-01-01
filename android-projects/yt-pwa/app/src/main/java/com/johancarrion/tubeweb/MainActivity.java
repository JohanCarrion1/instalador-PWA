package com.johancarrion.tubeweb;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.webkit.UserAgentMetadata;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** YouTube web a pantalla completa, con bloqueo de anuncios. */
public final class MainActivity extends Activity {
    private static final String HOME = BuildConfig.HOME;
    private static final int REQ_FILE = 1;
    private WebView web;
    private Dialog popupDialog;
    private WebView popup;
    private ValueCallback<Uri[]> fileCallback;
    private View fullScreen;
    private WebChromeClient.CustomViewCallback fullScreenCallback;
    private String adblock;
    private Rules rules;
    private boolean documentStart;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        rules = new Rules(this);
        adblock = rules.script();
        rules.updateInBackground();
        web = createWebView();
        setContentView(web);
        if ("music".equals(BuildConfig.FLAVOR)) {
            android.content.IntentFilter events = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
            events.addAction(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(audioEvents, events, RECEIVER_NOT_EXPORTED);
            else registerReceiver(audioEvents, events);
        }
        Playback.owner = new java.lang.ref.WeakReference<>(this);
        if (BuildConfig.DEBUG && getIntent().getBooleanExtra("testAudio", false)) {
            web.postDelayed(new Runnable() {
                @Override public void run() {
                    if (isDestroyed()) return;
                    if ("music".equals(BuildConfig.FLAVOR)) {
                        web.evaluateJavascript("if(window.runQueueProbe && document.querySelector('audio').currentTime > 16) window.runQueueProbe();", null);
                        web.evaluateJavascript("document.title === 'QUEUE_OK'", ok -> {
                            if ("true".equals(ok)) android.util.Log.i("AudioProbe", "QUEUE_OK");
                        });
                    }
                    web.evaluateJavascript("document.querySelector('audio').currentTime", time -> {
                        if (playing && Playback.active != null)
                            android.util.Log.i("AudioProbe", "time=" + time);
                    });
                    web.postDelayed(this, 1000);
                }
            }, 1000);
            web.loadDataWithBaseURL(HOME, rules.asset("probe.html"), "text/html", "utf-8", null);
            return;
        }
        if (state == null || web.restoreState(state) == null) web.loadUrl(HOME);
    }

    private boolean playing;
    private String lastTitle = "";

    private void playback(String data) {
        if (data == null || data.length() > 300) return;
        boolean running = data.startsWith("1:");
        if (!running && !data.startsWith("0:")) return;
        String title = data.substring(2);
        if (running == playing && title.equals(lastTitle)) return;
        lastTitle = title;
        playing = running;
        if (Playback.active != null) Playback.active.update(running, title);
        else if (running) {
            try {
                startForegroundService(new Intent(this, Playback.class).putExtra("title", title));
            } catch (IllegalStateException unavailable) {
                playing = false;
            }
        }
    }

    void control(String command) {
        web.evaluateJavascript("window.__tubeControl && window.__tubeControl(" +
                org.json.JSONObject.quote(command) + ")", null);
    }

    private WebView createWebView() {
        WebView view = new WebView(this) {
            @Override protected void onWindowVisibilityChanged(int visibility) {
                super.onWindowVisibilityChanged(this == web && playing ? VISIBLE : visibility);
            }
        };
        if (web == null && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(view, "TubePlayback",
                new java.util.HashSet<>(Arrays.asList("https://m.youtube.com", "https://music.youtube.com",
                        "https://www.youtube.com", "https://youtube.com")),
                (source, message, origin, main, reply) -> {
                    if (main && source == web && !isDestroyed() &&
                            message.getType() == androidx.webkit.WebMessageCompat.TYPE_STRING)
                        playback(message.getData());
                });
        }
        view.setBackgroundColor(getColor(R.color.bg));
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setUseWideViewPort(true);
        s.setSupportMultipleWindows(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        browserIdentity(s);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true);
        view.setWebViewClient(new Client());
        view.setWebChromeClient(new Chrome());
        documentStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        if (documentStart) {
            WebViewCompat.addDocumentStartJavaScript(view, adblock, Collections.singleton("https://*.youtube.com"));
        }
        return view;
    }

    /** Se presenta como Chrome móvil para que los proveedores de inicio de sesión no rechacen la app. */
    private void browserIdentity(WebSettings s) {
        String ua = s.getUserAgentString().replace("; wv", "").replace(" Version/4.0", "");
        s.setUserAgentString(ua);
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            Matcher m = Pattern.compile("Chrome/(\\d+)").matcher(ua);
            String major = m.find() ? m.group(1) : "126";
            WebSettingsCompat.setUserAgentMetadata(s, new UserAgentMetadata.Builder()
                    .setBrandVersionList(Arrays.asList(brand("Chromium", major),
                            brand("Google Chrome", major), brand("Not.A/Brand", "24")))
                    .setMobile(true)
                    .setPlatform("Android")
                    .build());
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, Collections.<String>emptySet());
        }
    }

    private static UserAgentMetadata.BrandVersion brand(String name, String version) {
        return new UserAgentMetadata.BrandVersion.Builder()
                .setBrand(name).setMajorVersion(version).setFullVersion(version + ".0.0.0").build();
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            String scheme = url.getScheme();
            if ("https".equals(scheme)) return false; // todo (incluido el login) se queda en la app
            if ("mailto".equals(scheme) || "tel".equals(scheme)) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, url));
                } catch (ActivityNotFoundException ignored) {
                }
            }
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
            if (view == web && playing) playback("0:");
            if (!documentStart) view.evaluateJavascript(adblock, null);
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            String host = uri.getHost(), path = uri.getPath();
            boolean adPath = host != null && (host.equals("youtube.com") || host.endsWith(".youtube.com"))
                    && path != null && (path.startsWith("/pagead/") || path.startsWith("/api/stats/ads")
                    || path.startsWith("/ptracking/ads/") || path.startsWith("/get_midroll_info"));
            if (request.isForMainFrame() || (!adPath && !rules.blocks(host))) return null;
            return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (!documentStart) view.evaluateJavascript(adblock, null);
            CookieManager.getInstance().flush();
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (view != web || !request.isForMainFrame()) return;
            view.loadDataWithBaseURL(HOME, "<meta name=viewport content='width=device-width'>"
                    + "<body style='font-family:sans-serif;text-align:center;padding:64px 24px;background:#212121;color:#eee'>"
                    + "<h2>Sin conexión</h2><a href='" + HOME + "'>Reintentar</a><style>a{color:#8ab4f8}</style></body>",
                    "text/html", "utf-8", null);
        }
    }

    private final class Chrome extends WebChromeClient {
        @Override
        public boolean onCreateWindow(WebView opener, boolean isDialog, boolean gesture, Message result) {
            if (!gesture) return false;
            closePopup();
            popup = createWebView();
            popupDialog = new Dialog(MainActivity.this, android.R.style.Theme_Material_NoActionBar);
            popupDialog.setContentView(popup, new ViewGroup.LayoutParams(-1, -1));
            popupDialog.setOnCancelListener(d -> closePopup());
            popupDialog.show();
            ((WebView.WebViewTransport) result.obj).setWebView(popup);
            result.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView window) {
            if (window == popup) closePopup();
        }

        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = callback;
            Intent pick = params.createIntent();
            pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
            try {
                startActivityForResult(pick, REQ_FILE);
                return true;
            } catch (ActivityNotFoundException e) {
                fileCallback = null;
                return false;
            }
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            if (fullScreen != null) { callback.onCustomViewHidden(); return; }
            fullScreen = view;
            fullScreenCallback = callback;
            view.setBackgroundColor(0xFF000000);
            ((ViewGroup) getWindow().getDecorView()).addView(view, new ViewGroup.LayoutParams(-1, -1));
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }

        @Override
        public void onHideCustomView() {
            leaveFullScreen();
        }
    }

    private void leaveFullScreen() {
        if (fullScreen == null) return;
        ((ViewGroup) getWindow().getDecorView()).removeView(fullScreen);
        fullScreen = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(0);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        fullScreenCallback.onCustomViewHidden();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (code != REQ_FILE || fileCallback == null) return;
        Uri[] uris = WebChromeClient.FileChooserParams.parseResult(result, data);
        if (result == RESULT_OK && data != null && data.getClipData() != null) {
            uris = new Uri[data.getClipData().getItemCount()];
            for (int i = 0; i < uris.length; i++) uris[i] = data.getClipData().getItemAt(i).getUri();
        }
        fileCallback.onReceiveValue(uris);
        fileCallback = null;
    }

    private void closePopup() {
        if (popup == null) return;
        WebView closing = popup;
        Dialog dialog = popupDialog;
        popup = null;
        popupDialog = null;
        dialog.dismiss();
        ((ViewGroup) closing.getParent()).removeView(closing);
        closing.destroy();
    }

    @Deprecated
    @Override
    public void onBackPressed() {
        if (fullScreen != null) leaveFullScreen();
        else if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        web.saveState(state);
    }

    private final android.content.BroadcastReceiver audioEvents = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            if (!playing) return;
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) background(true);
            else if (android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction()))
                control("pause");
        }
    };

    private void background(boolean hidden) {
        if (!"music".equals(BuildConfig.FLAVOR) || web == null) return;
        if (hidden && getSystemService(android.media.AudioManager.class).getMode()
                != android.media.AudioManager.MODE_NORMAL) return;
        web.evaluateJavascript("window.__tubeBackground && window.__tubeBackground(" + hidden + ")", null);
    }

    @Override protected void onResume() {
        super.onResume();
        background(false);
    }

    @Override protected void onStop() {
        if (playing) background(true);
        super.onStop();
    }

    @Override
    protected void onPause() {
        if (playing) background(true);
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if ("music".equals(BuildConfig.FLAVOR)) unregisterReceiver(audioEvents);
        closePopup();
        if (Playback.owner.get() == this) {
            Playback.owner.clear();
            stopService(new Intent(this, Playback.class));
        }
        web.destroy();
        super.onDestroy();
    }
}

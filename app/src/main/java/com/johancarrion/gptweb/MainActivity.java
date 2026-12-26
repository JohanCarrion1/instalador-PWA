package com.johancarrion.gptweb;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Message;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.webkit.UserAgentMetadata;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import java.util.Arrays;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** ChatGPT a pantalla completa, sin barra de direcciones. El inicio de sesión ocurre dentro de la app. */
public final class MainActivity extends Activity {
    private static final String HOME = "https://chatgpt.com/";
    private static final int REQ_FILE = 1;
    private static final int REQ_MIC = 2;

    /** Zoom 80 %: la página se dibuja 1,25 veces más ancha que la pantalla. Solo en chatgpt.com. */
    private static final String ZOOM_80 =
            "(function(){if(location.hostname!=='chatgpt.com'||window.__z80)return;window.__z80=1;"
          + "function z(){var h=document.head;if(!h)return;var m=h.querySelector('meta[name=viewport]');"
          + "if(!m){m=document.createElement('meta');m.name='viewport';h.appendChild(m);}"
          + "var c='width='+Math.round(screen.width/0.8)+', initial-scale=0.8, viewport-fit=cover';"
          + "if(m.content!==c)m.content=c;}"
          + "z();new MutationObserver(z).observe(document.documentElement,{childList:true,subtree:true,"
          + "attributes:true,attributeFilter:['content']});window.addEventListener('resize',z);})();";

    private WebView web;
    private Dialog popupDialog;
    private WebView popup;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest micRequest;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = createWebView();
        setContentView(web);
        if (state == null || web.restoreState(state) == null) web.loadUrl(HOME);
    }

    private WebView createWebView() {
        WebView view = new WebView(this);
        view.setBackgroundColor(getColor(R.color.bg));
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true);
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
        view.setDownloadListener((url, agent, disposition, mime, length) -> download(url, agent, disposition, mime));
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
            view.evaluateJavascript(ZOOM_80, null);
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            view.evaluateJavascript(ZOOM_80, null);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            view.evaluateJavascript(ZOOM_80, null);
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
        public void onPermissionRequest(PermissionRequest request) {
            boolean mic = Arrays.asList(request.getResources()).contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
            if (!mic || !"chatgpt.com".equals(request.getOrigin().getHost())) {
                request.deny();
                return;
            }
            if (micRequest != null) micRequest.deny();
            micRequest = request;
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                answerMic(true);
            } else {
                requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            }
        }
    }

    private void answerMic(boolean granted) {
        if (micRequest == null) return;
        if (granted) micRequest.grant(new String[] {PermissionRequest.RESOURCE_AUDIO_CAPTURE});
        else micRequest.deny();
        micRequest = null;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code == REQ_MIC) answerMic(results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED);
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

    private void download(String url, String agent, String disposition, String mime) {
        if (!url.startsWith("https://") || android.os.Build.VERSION.SDK_INT < 29) {
            Toast.makeText(this, "Esta descarga no es compatible todavía", Toast.LENGTH_SHORT).show();
            return;
        }
        String name = URLUtil.guessFileName(url, disposition, mime);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url))
                .setMimeType(mime)
                .addRequestHeader("User-Agent", agent)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
        String cookies = CookieManager.getInstance().getCookie(url);
        if (cookies != null) r.addRequestHeader("Cookie", cookies);
        getSystemService(DownloadManager.class).enqueue(r);
        Toast.makeText(this, "Descargando " + name, Toast.LENGTH_SHORT).show();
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
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        web.saveState(state);
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        closePopup();
        web.destroy();
        super.onDestroy();
    }
}

package com.johancarrion.chatgptweb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;

import com.johancarrion.core.PageZoom;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ChatGptActivity extends Activity {
    private static final Uri CHAT_GPT = Uri.parse("https://chatgpt.com/");
    private static final String LOGIN = "https://chatgpt.com/auth/login";
    private static final int ZOOM_PERCENT = 80;
    private WebView web;
    private PageZoom pageZoom;
    private FrameLayout content;
    private WebView signInWindow;
    private LinearLayout signInPanel;
    private TextView signInOrigin;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = createWebView();
        pageZoom = new PageZoom(web);
        CookieManager.getInstance().setAcceptCookie(true);

        content = new FrameLayout(this);
        content.addView(web, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout actions = new LinearLayout(this);
        actions.addView(button(R.string.sign_in, () -> web.loadUrl(LOGIN)),
                new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(button(R.string.open_in_browser, () -> openBrowserOrExplain(CHAT_GPT)),
                new LinearLayout.LayoutParams(0, -2, 1));
        layout.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        setContentView(layout);

        if (state == null || web.restoreState(state) == null) web.loadUrl(CHAT_GPT.toString());
    }

    private Button button(int label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private WebView createWebView() {
        WebView view = new WebView(this);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setDomStorageEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.getSettings().setUseWideViewPort(true);
        view.getSettings().setSupportMultipleWindows(true);
        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView active, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri url = request.getUrl();
                if (!"https".equalsIgnoreCase(url.getScheme()) || url.getUserInfo() != null) return true;
                if (isOfficialPage(url)) return false;
                boolean externalSignIn = isExternalSignIn(url.getHost());
                openBrowserOrExplain(externalSignIn ? CHAT_GPT : url);
                if (active == signInWindow) closeSignInWindow();
                return true;
            }

            @Override
            public void onPageStarted(WebView active, String url, android.graphics.Bitmap icon) {
                if (active == signInWindow && url != null) {
                    signInOrigin.setText(Uri.parse(url).getHost());
                }
            }

            @Override
            public void onPageCommitVisible(WebView active, String url) {
                if (active == web) applyZoom(url);
            }

            @Override
            public void onPageFinished(WebView active, String url) {
                if (active == web) applyZoom(url);
                CookieManager.getInstance().flush();
            }
        });
        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView opener, boolean dialog, boolean userGesture, Message result) {
                if (!userGesture || opener != web || opener.getUrl() == null
                        || !isOfficialPage(Uri.parse(opener.getUrl()))
                        || !(result.obj instanceof WebView.WebViewTransport)) return false;
                showSignInWindow((WebView.WebViewTransport) result.obj);
                result.sendToTarget();
                return true;
            }

            @Override
            public void onCloseWindow(WebView closed) {
                if (closed == signInWindow) closeSignInWindow();
            }
        });
        return view;
    }

    private void showSignInWindow(WebView.WebViewTransport transport) {
        closeSignInWindow();
        signInWindow = createWebView();

        LinearLayout header = new LinearLayout(this);
        signInOrigin = new TextView(this);
        signInOrigin.setGravity(android.view.Gravity.CENTER);
        header.addView(signInOrigin, new LinearLayout.LayoutParams(0, -1, 1));
        header.addView(button(android.R.string.cancel, this::closeSignInWindow));

        signInPanel = new LinearLayout(this);
        signInPanel.setOrientation(LinearLayout.VERTICAL);
        signInPanel.setBackgroundColor(android.graphics.Color.rgb(23, 23, 23));
        signInPanel.addView(header, new LinearLayout.LayoutParams(-1, -2));
        signInPanel.addView(signInWindow, new LinearLayout.LayoutParams(-1, 0, 1));
        web.setVisibility(android.view.View.INVISIBLE);
        content.addView(signInPanel, new FrameLayout.LayoutParams(-1, -1));
        transport.setWebView(signInWindow);
    }

    private void closeSignInWindow() {
        if (signInWindow == null) return;
        WebView closed = signInWindow;
        signInWindow = null;
        signInPanel.removeView(closed);
        content.removeView(signInPanel);
        signInPanel = null;
        signInOrigin = null;
        closed.destroy();
        web.setVisibility(android.view.View.VISIBLE);
    }

    private boolean isOfficialPage(Uri url) {
        if (!"https".equalsIgnoreCase(url.getScheme()) || url.getUserInfo() != null) return false;
        if (url.getPort() != -1 && url.getPort() != 443) return false;
        String host = url.getHost();
        return isChatGpt(url) || "auth.openai.com".equalsIgnoreCase(host)
                || "auth0.openai.com".equalsIgnoreCase(host);
    }

    private void applyZoom(String url) {
        if (url != null && isChatGpt(Uri.parse(url))) pageZoom.apply(url, ZOOM_PERCENT);
    }

    private boolean isChatGpt(Uri url) {
        return "https".equalsIgnoreCase(url.getScheme())
                && "chatgpt.com".equalsIgnoreCase(url.getHost());
    }

    private boolean isExternalSignIn(String host) {
        return "accounts.google.com".equalsIgnoreCase(host)
                || "appleid.apple.com".equalsIgnoreCase(host)
                || "login.microsoftonline.com".equalsIgnoreCase(host);
    }

    private void openBrowserOrExplain(Uri url) {
        if (openInBrowser(url)) {
            if (CHAT_GPT.equals(url)) {
                Toast.makeText(this, R.string.browser_session, Toast.LENGTH_LONG).show();
            }
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.app_name)
                .setMessage(R.string.browser_missing)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    @Override
    public void onSaveInstanceState(Bundle state) {
        web.saveState(state);
        super.onSaveInstanceState(state);
    }

    @Deprecated
    @Override
    public void onBackPressed() {
        if (signInWindow != null) closeSignInWindow();
        else if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onPause() {
        web.onPause();
        if (signInWindow != null) signInWindow.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        if (signInWindow != null) signInWindow.onResume();
    }

    @Override
    protected void onDestroy() {
        closeSignInWindow();
        content.removeView(web);
        web.destroy();
        super.onDestroy();
    }

    private boolean openInBrowser(Uri url) {
        Set<String> browsers = browsers();
        String customTabsPackage = CustomTabsClient.getPackageName(
                this, new ArrayList<>(browsers), true);
        if (customTabsPackage != null) {
            CustomTabsIntent tab = new CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .build();
            tab.intent.setPackage(customTabsPackage);
            try {
                tab.launchUrl(this, url);
                return true;
            } catch (ActivityNotFoundException ignored) {
                // The browser may have been disabled after discovery.
            }
        }

        for (String browser : browsers) {
            Intent open = new Intent(Intent.ACTION_VIEW, url)
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .setPackage(browser);
            try {
                startActivity(open);
                return true;
            } catch (ActivityNotFoundException ignored) {
                // Try the next browser that handles general web links.
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private Set<String> browsers() {
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        PackageManager manager = getPackageManager();
        int flags = PackageManager.MATCH_DEFAULT_ONLY | PackageManager.GET_RESOLVED_FILTER;
        Set<String> handlers = new LinkedHashSet<>();
        for (ResolveInfo candidate : manager.queryIntentActivities(web, flags)) {
            if (candidate.filter != null && candidate.filter.countDataAuthorities() == 0) {
                handlers.add(candidate.activityInfo.packageName);
            }
        }

        ResolveInfo preferred = manager.resolveActivity(web, PackageManager.MATCH_DEFAULT_ONLY);
        if (preferred == null || !handlers.remove(preferred.activityInfo.packageName)) return handlers;
        Set<String> ordered = new LinkedHashSet<>();
        ordered.add(preferred.activityInfo.packageName);
        ordered.addAll(handlers);
        return ordered;
    }
}

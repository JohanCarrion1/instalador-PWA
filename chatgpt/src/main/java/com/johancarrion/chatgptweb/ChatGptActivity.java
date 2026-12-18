package com.johancarrion.chatgptweb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;

import com.johancarrion.core.PageZoom;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ChatGptActivity extends Activity {
    private static final Uri CHAT_GPT = Uri.parse("https://chatgpt.com/");
    private static final int ZOOM_PERCENT = 80;
    private WebView web;
    private PageZoom pageZoom;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        pageZoom = new PageZoom(web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setUseWideViewPort(true);
        CookieManager.getInstance().setAcceptCookie(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri url = request.getUrl();
                if (!"https".equalsIgnoreCase(url.getScheme()) || url.getUserInfo() != null) return true;
                String host = url.getHost();
                if (isChatGpt(url) || "auth.openai.com".equalsIgnoreCase(host)
                        || "auth0.openai.com".equalsIgnoreCase(host)) return false;
                if (isExternalSignIn(host)) {
                    openBrowserOrExplain(CHAT_GPT);
                    return true;
                }
                openBrowserOrExplain(url);
                return true;
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                applyZoom(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                applyZoom(url);
                CookieManager.getInstance().flush();
            }
        });

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(web, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        Button browser = new Button(this);
        browser.setText(R.string.open_in_browser);
        browser.setAllCaps(false);
        browser.setOnClickListener(view -> openBrowserOrExplain(CHAT_GPT));
        layout.addView(browser, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(layout);
        if (state == null || web.restoreState(state) == null) web.loadUrl(CHAT_GPT.toString());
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
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onPause() {
        web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        ((LinearLayout) web.getParent()).removeView(web);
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

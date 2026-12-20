package com.johancarrion.chatgptweb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.view.Menu;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.webkit.UserAgentMetadata;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import com.johancarrion.core.DesktopViewport;
import com.johancarrion.core.PageZoom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ChatGptActivity extends Activity {
    private static final Uri CHAT_GPT = Uri.parse("https://chatgpt.com/");
    private static final String LOGIN = "https://chatgpt.com/auth/login";
    private static final int DEFAULT_ZOOM = 85;
    private static final int[] ZOOM_LEVELS = {50, 60, 70, 75, 80, 85, 90, 95, 100, 110, 125, 150, 175, 200};
    private static final String PREF_ZOOM = "zoom";
    private static final String PREF_DESKTOP = "desktop";
    private static final int ACTION_ZOOM = 1;
    private static final int ACTION_DESKTOP = 2;
    private static final int ACTION_BROWSER = 3;

    private WebView web;
    private PageZoom pageZoom;
    private DesktopViewport desktopViewport;
    private SharedPreferences preferences;
    private String mobileUserAgent;
    private FrameLayout content;
    private WebView signInWindow;
    private LinearLayout signInPanel;
    private TextView signInOrigin;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("display", MODE_PRIVATE);
        CookieManager.getInstance().setAcceptCookie(true);
        web = createWebView();
        pageZoom = new PageZoom(web);
        desktopViewport = new DesktopViewport(web, CHAT_GPT.toString());
        mobileUserAgent = web.getSettings().getUserAgentString();
        applyDisplayMode();

        content = new FrameLayout(this);
        content.addView(web, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout actions = new LinearLayout(this);
        actions.addView(button(R.string.home, view -> {
            closeSignInWindow();
            web.loadUrl(CHAT_GPT.toString());
        }), new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(button(R.string.sign_in, view -> {
            closeSignInWindow();
            web.loadUrl(LOGIN);
        }),
                new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(button(R.string.options, this::showOptions),
                new LinearLayout.LayoutParams(0, -2, 1));
        layout.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        setContentView(layout);

        if (state == null || web.restoreState(state) == null) web.loadUrl(CHAT_GPT.toString());
    }

    private Button button(int label, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(action);
        return button;
    }

    private void showOptions(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        int zoom = preferences.getInt(PREF_ZOOM, DEFAULT_ZOOM);
        menu.getMenu().add(Menu.NONE, ACTION_ZOOM, Menu.NONE, getString(R.string.zoom_menu, zoom));
        menu.getMenu().add(Menu.NONE, ACTION_DESKTOP, Menu.NONE, R.string.desktop_mode)
                .setCheckable(true)
                .setChecked(preferences.getBoolean(PREF_DESKTOP, false));
        menu.getMenu().add(Menu.NONE, ACTION_BROWSER, Menu.NONE, R.string.open_in_browser);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case ACTION_ZOOM -> showZoomOptions();
                case ACTION_DESKTOP -> {
                    preferences.edit().putBoolean(PREF_DESKTOP, !item.isChecked()).apply();
                    applyDisplayMode();
                    if (web.getUrl() != null && isChatGpt(Uri.parse(web.getUrl()))) web.reload();
                }
                case ACTION_BROWSER -> openBrowserOrExplain(CHAT_GPT);
                default -> { return false; }
            }
            return true;
        });
        menu.show();
    }

    private void showZoomOptions() {
        CharSequence[] labels = new CharSequence[ZOOM_LEVELS.length];
        for (int index = 0; index < labels.length; index++) {
            labels[index] = getString(R.string.zoom_value, ZOOM_LEVELS[index]);
        }
        int current = Arrays.binarySearch(ZOOM_LEVELS, preferences.getInt(PREF_ZOOM, DEFAULT_ZOOM));
        new AlertDialog.Builder(this)
                .setTitle(R.string.zoom)
                .setSingleChoiceItems(labels, current, (dialog, index) -> {
                    preferences.edit().putInt(PREF_ZOOM, ZOOM_LEVELS[index]).apply();
                    applyZoom(web.getUrl());
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void applyDisplayMode() {
        boolean desktop = preferences.getBoolean(PREF_DESKTOP, false);
        desktopViewport.setEnabled(desktop);
        String userAgent = desktop
                ? mobileUserAgent.replaceFirst("\\(Linux; Android [^)]*\\)", "(X11; Linux x86_64)")
                    .replace(" Mobile Safari/", " Safari/")
                : mobileUserAgent;
        if (!userAgent.equals(web.getSettings().getUserAgentString())) {
            web.getSettings().setUserAgentString(userAgent);
        }
        web.getSettings().setLoadWithOverviewMode(desktop);
    }

    private WebView createWebView() {
        WebView view = new WebView(this);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setDomStorageEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.getSettings().setUseWideViewPort(true);
        view.getSettings().setSupportMultipleWindows(true);
        view.getSettings().setSupportZoom(true);
        view.getSettings().setBuiltInZoomControls(true);
        view.getSettings().setDisplayZoomControls(false);
        applyBrowserIdentity(view);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true);
        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView active, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri url = request.getUrl();
                if (!"https".equalsIgnoreCase(url.getScheme()) || url.getUserInfo() != null) return true;
                // Como en el inicio de sesión de Xiaomi: todo https (Google, Apple, Microsoft,
                // auth.openai.com...) se queda dentro de la app, con la misma sesión y cookies.
                return false;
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
                if (active == web && url != null) {
                    desktopViewport.onPageFinished(url);
                    applyZoom(url);
                }
                CookieManager.getInstance().flush();
            }
        });
        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView opener, boolean dialog, boolean userGesture, Message result) {
                if (!userGesture || (opener != web && opener != signInWindow)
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

    private void applyBrowserIdentity(WebView view) {
        String ua = view.getSettings().getUserAgentString()
                .replace("; wv", "").replace(" Version/4.0", "");
        view.getSettings().setUserAgentString(ua);
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chrome/(\\d+)").matcher(ua);
            String major = m.find() ? m.group(1) : "126";
            UserAgentMetadata hints = new UserAgentMetadata.Builder()
                    .setBrandVersionList(Arrays.asList(
                            brand("Chromium", major),
                            brand("Google Chrome", major),
                            brand("Not.A/Brand", "24")))
                    .setMobile(true)
                    .setPlatform("Android")
                    .build();
            WebSettingsCompat.setUserAgentMetadata(view.getSettings(), hints);
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(
                    view.getSettings(), Collections.<String>emptySet());
        }
    }

    private UserAgentMetadata.BrandVersion brand(String name, String version) {
        return new UserAgentMetadata.BrandVersion.Builder()
                .setBrand(name).setMajorVersion(version).setFullVersion(version + ".0.0.0").build();
    }

    private void showSignInWindow(WebView.WebViewTransport transport) {
        closeSignInWindow();
        signInWindow = createWebView();

        LinearLayout header = new LinearLayout(this);
        signInOrigin = new TextView(this);
        signInOrigin.setGravity(android.view.Gravity.CENTER);
        header.addView(signInOrigin, new LinearLayout.LayoutParams(0, -1, 1));
        header.addView(button(android.R.string.cancel, view -> closeSignInWindow()));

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

    private void applyZoom(String url) {
        if (url != null && isChatGpt(Uri.parse(url))) {
            pageZoom.apply(url, preferences.getInt(PREF_ZOOM, DEFAULT_ZOOM));
        }
    }

    private boolean isChatGpt(Uri url) {
        return "https".equalsIgnoreCase(url.getScheme())
                && "chatgpt.com".equalsIgnoreCase(url.getHost());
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
        desktopViewport.setEnabled(false);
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

package com.johancarrion.chatgptweb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;

import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ChatGptActivity extends Activity {
    private static final Uri CHAT_GPT = Uri.parse("https://chatgpt.com/");

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (openChatGpt()) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.app_name)
                .setMessage(R.string.browser_missing)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private boolean openChatGpt() {
        Set<String> browsers = browsers();
        String customTabsPackage = CustomTabsClient.getPackageName(
                this, new ArrayList<>(browsers), true);
        if (customTabsPackage != null) {
            CustomTabsIntent tab = new CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .build();
            tab.intent.setPackage(customTabsPackage);
            try {
                tab.launchUrl(this, CHAT_GPT);
                return true;
            } catch (ActivityNotFoundException ignored) {
                // The browser may have been disabled after discovery.
            }
        }

        for (String browser : browsers) {
            Intent open = new Intent(Intent.ACTION_VIEW, CHAT_GPT)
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

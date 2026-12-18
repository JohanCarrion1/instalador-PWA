/* Copyright (c) 2026 The Brave Authors. All rights reserved.
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this file,
 * You can obtain one at https://mozilla.org/MPL/2.0/. */

package org.chromium.chrome.browser.webapps;

import android.app.Activity;
import android.content.Intent;

import org.chromium.base.BraveFeatureList;
import org.chromium.build.annotations.NullMarked;
import org.chromium.chrome.browser.flags.ChromeFeatureList;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.url.GURL;

@NullMarked
public class BraveAppInstallMenuHandlerUtils {
    /** Whether to skip the Install/Create shortcut bottom sheet. */
    public static boolean shouldAddToHomescreenOnly() {
        return ChromeFeatureList.isEnabled(
                BraveFeatureList.BRAVE_ANDROID_MERGE_INSTALL_PWA_AND_CREATE_SHORTCUT);
    }

    public static boolean canInstallWithArion(Tab tab) {
        GURL url = tab.getUrl();
        return !tab.isIncognito()
                && url != null
                && url.isValid()
                && ("https".equals(url.getScheme()) || "http".equals(url.getScheme()));
    }

    public static void openArionInstaller(Activity activity, String url) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        Intent installer = new Intent(Intent.ACTION_SEND);
        installer.setClassName(
                activity.getPackageName(), "com.johancarrion.instaladorpwa.MainActivity");
        installer.putExtra(Intent.EXTRA_TEXT, url);
        activity.startActivity(installer);
    }
}

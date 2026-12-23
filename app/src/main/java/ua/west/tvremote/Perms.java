package ua.west.tvremote;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;

final class Perms {
    /** Android 17 gates local network access behind a runtime permission. */
    private static final String LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK";

    private Perms() { }

    static void requestLocalNetwork(Activity a) {
        if (Build.VERSION.SDK_INT >= 37
                && a.checkSelfPermission(LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{LOCAL_NETWORK}, 1);
        }
    }
}

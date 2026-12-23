package ua.west.tvremote;

import android.content.Context;
import android.content.SharedPreferences;

/** The paired TV: its mDNS name (stable) and last known address (may change with DHCP). */
final class TvStore {

    private final SharedPreferences prefs;

    TvStore(Context context) {
        prefs = context.getSharedPreferences("tv", Context.MODE_PRIVATE);
    }

    String host() { return prefs.getString("host", null); }

    String name() { return prefs.getString("name", null); }

    String pin() { return prefs.getString("pin", null); }

    /** A new pairing forgets the old certificate; the first remote connection records the new one. */
    void save(String name, String host) {
        prefs.edit().putString("name", name).putString("host", host).remove("pin").apply();
    }

    void savePin(String pin) {
        prefs.edit().putString("pin", pin).apply();
    }

    void updateHost(String host) {
        prefs.edit().putString("host", host).apply();
    }
}

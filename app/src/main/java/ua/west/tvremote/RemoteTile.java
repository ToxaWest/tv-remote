package ua.west.tvremote;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Lit (active) while the TV is reachable and on — checked each time Quick Settings opens. */
public final class RemoteTile extends TileService {

    private static final long PROBE_TIMEOUT_MS = 4000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> finishProbe(false);
    private RemoteSession probe;

    @Override
    public void onStartListening() {
        TvStore store = new TvStore(this);
        String name = store.name();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setSubtitle(name != null ? name : getString(R.string.tile_subtitle));
            tile.updateTile();
        }
        if (store.host() == null || probe != null) return;

        probe = new RemoteSession(store.host(), store.pin(), new RemoteSession.Listener() {
            @Override
            public void onState(RemoteSession.State state) {
                if (state == RemoteSession.State.UNREACHABLE || state == RemoteSession.State.NOT_PAIRED) {
                    finishProbe(false);
                }
            }

            @Override public void onPower(boolean on) { finishProbe(on); }
            @Override public void onVolume(int level, int max, boolean muted) { }
            @Override public void onKeyboardRequested(String current) { }
            @Override public void onTrusted(String fingerprint) { store.savePin(fingerprint); }
        });
        handler.postDelayed(timeout, PROBE_TIMEOUT_MS);
    }

    @Override
    public void onStopListening() {
        stopProbe();
    }

    private void finishProbe(boolean connectedAndOn) {
        stopProbe();
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setState(connectedAndOn ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    private void stopProbe() {
        handler.removeCallbacks(timeout);
        if (probe != null) {
            probe.close();
            probe = null;
        }
    }

    @Override
    public void onClick() {
        Intent intent = new Intent(this, RemoteActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        unlockAndRun(() -> startActivityAndCollapse(pi));
    }
}

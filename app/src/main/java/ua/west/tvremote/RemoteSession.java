package ua.west.tvremote;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocket;

/** Remote control channel (port 6466). Reconnects while open; all callbacks arrive on the main thread. */
final class RemoteSession {

    static final int PORT = 6466;
    private static final String TAG = "TvRemote";

    // Feature bits: PING | KEY | IME | POWER | VOLUME | APP_LINK
    private static final int FEATURES = 1 | 2 | 4 | 32 | 64 | 512;

    static final int SHORT = 3, START_LONG = 1, END_LONG = 2;

    enum State { CONNECTING, CONNECTED, UNREACHABLE, NOT_PAIRED }

    interface Listener {
        void onState(State state);
        void onPower(boolean on);
        void onVolume(int level, int max, boolean muted);
        /** A text field got focus on the TV; {@code current} is what it already contains. */
        void onKeyboardRequested(String current);
        /** First connection after pairing: remember this TV's certificate. */
        void onTrusted(String fingerprint);
    }

    private final String host, pin;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService writer = Executors.newSingleThreadExecutor();

    private volatile boolean open = true;
    private volatile SSLSocket socket;
    private volatile int features = FEATURES;
    private volatile int imeCounter, fieldCounter;
    private Thread reader;
    private int tlsFailures;

    RemoteSession(String host, String pin, Listener listener) {
        this.host = host;
        this.pin = pin;
        this.listener = listener;
        reader = new Thread(this::run, "tv-remote");
        reader.start();
    }

    void close() {
        open = false;
        reader.interrupt();
        SSLSocket s = socket;
        socket = null;
        // Closing TLS writes data: never on the main thread.
        writer.execute(() -> {
            if (s != null) try { s.close(); } catch (IOException ignored) { }
        });
        writer.shutdown();
    }

    void key(int keyCode, int direction) {
        send(new Pb.W().msg(10, new Pb.W().num(1, keyCode).num(2, direction)));
    }

    void key(int keyCode) {
        key(keyCode, SHORT);
    }

    /** Inserts {@code text} at the TV's cursor; {@code cursorAfter} is the cursor position once inserted. */
    void insert(String text, int cursorAfter) {
        Pb.W obj = new Pb.W().num(1, cursorAfter).num(2, cursorAfter).str(3, text);
        Pb.W edit = new Pb.W().num(1, 1).msg(2, obj);
        send(new Pb.W().msg(21, new Pb.W().num(1, imeCounter).num(2, fieldCounter).msg(3, edit)));
    }

    void launch(String appLink) {
        send(new Pb.W().msg(90, new Pb.W().str(1, appLink)));
    }

    private void send(Pb.W msg) {
        byte[] bytes = msg.toBytes();
        if (writer.isShutdown()) return;
        try {
            writer.execute(() -> {
            SSLSocket s = socket;
            if (s == null) return;
            try {
                Pb.writeFrame(s.getOutputStream(), bytes);
            } catch (IOException e) {
                Log.d(TAG, "write failed", e);
                try { s.close(); } catch (IOException ignored) { }
            }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // closed
        }
    }

    private void run() {
        int attempt = 0;
        while (open) {
            post(() -> listener.onState(State.CONNECTING));
            boolean everStarted = false;
            try {
                SSLSocket s = Tls.connect(host, PORT, 16_000, pin);
                if (!open) { s.close(); return; }
                socket = s;
                while (open) {
                    Pb.M m = Pb.M.parse(Pb.readFrame(s.getInputStream()));
                    if (handle(m)) {
                        if (!everStarted && pin == null) {
                            String fp = Tls.fingerprint(
                                    (java.security.cert.X509Certificate) s.getSession().getPeerCertificates()[0]);
                            post(() -> listener.onTrusted(fp));
                        }
                        everStarted = true;
                        tlsFailures = 0;
                        attempt = 0;
                    }
                }
            } catch (SSLException e) {
                // The TV rejects certificates it hasn't paired with during or right after the handshake.
                Log.d(TAG, "tls", e);
                // Two in a row, so a flaky network isn't mistaken for a forgotten pairing.
                if (open && !everStarted && ++tlsFailures >= 2) {
                    post(() -> listener.onState(State.NOT_PAIRED));
                    return;
                }
            } catch (Exception e) {
                Log.d(TAG, "connection", e);
            } finally {
                SSLSocket s = socket;
                socket = null;
                if (s != null) try { s.close(); } catch (IOException ignored) { }
            }
            if (!open) return;
            attempt++;
            if (attempt >= 2) post(() -> listener.onState(State.UNREACHABLE));
            try {
                Thread.sleep(Math.min(5000, 600L * attempt));
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Returns true once the TV says the remote session has started. */
    private boolean handle(Pb.M m) {
        if (!m.has(8)) Log.d(TAG, "<- " + m.fieldNumbers());
        if (m.has(1)) { // remote_configure
            features = FEATURES & (int) m.msg(1).num(1);
            Pb.W info = new Pb.W().num(3, 1).str(4, "1").str(5, "atvremote").str(6, "1.0.0");
            send(new Pb.W().msg(1, new Pb.W().num(1, features).msg(2, info)));
        } else if (m.has(2)) { // remote_set_active
            send(new Pb.W().msg(2, new Pb.W().num(1, features)));
        } else if (m.has(8)) { // ping
            send(new Pb.W().msg(9, new Pb.W().num(1, m.msg(8).num(1))));
        } else if (m.has(40)) { // remote_start
            boolean on = m.msg(40).num(1) != 0;
            post(() -> {
                listener.onState(State.CONNECTED);
                listener.onPower(on);
            });
            return true;
        } else if (m.has(50)) { // volume
            Pb.M v = m.msg(50);
            int level = (int) v.num(7), max = (int) v.num(6);
            boolean muted = v.num(8) != 0;
            post(() -> listener.onVolume(level, max, muted));
        } else if (m.has(20)) { // ime key inject: focused app and, when typing is possible, the text field
            Pb.M k = m.msg(20);
            imeCounter = (int) k.msg(1).num(1);
            Pb.M field = k.msg(2);
            fieldCounter = (int) field.num(1);
            if (field.has(1)) {
                String current = field.str(2);
                post(() -> listener.onKeyboardRequested(current));
            }
        } else if (m.has(21)) { // ime batch edit
            Pb.M b = m.msg(21);
            if (imeCounter == 0) imeCounter = (int) b.num(1);
            if (fieldCounter == 0) fieldCounter = (int) b.num(2);
        } else if (m.has(22)) { // keyboard shown on TV
            Pb.M f = m.msg(22).msg(2);
            if (f.has(1)) fieldCounter = (int) f.num(1);
            String current = f.str(2);
            post(() -> listener.onKeyboardRequested(current));
        }
        return false;
    }

    private void post(Runnable r) {
        main.post(() -> {
            if (open) r.run();
        });
    }
}

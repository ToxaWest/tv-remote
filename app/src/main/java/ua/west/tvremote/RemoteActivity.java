package ua.west.tvremote;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

public final class RemoteActivity extends Activity implements RemoteSession.Listener {

    // Android KeyEvent codes, which the protocol uses as-is.
    private static final int HOME = 3, BACK = 4, UP = 19, DOWN = 20, LEFT = 21, RIGHT = 22, CENTER = 23,
            VOL_UP = 24, VOL_DOWN = 25, POWER = 26, ENTER = 66, DEL = 67, PLAY_PAUSE = 85, REWIND = 89, FORWARD = 90,
            VOL_MUTE = 164;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable showConnecting = () -> showStatus(getString(R.string.state_connecting));

    private TvStore store;
    private RemoteSession session;
    private Discovery rediscovery;
    private RemoteSession.State state;
    private boolean powerOn = true;

    /** What the TV's text field holds, as far as we've told it. */
    private String sent = "";
    private boolean syncing;
    private boolean imeShown;

    private TextView name, status, volumeLabel;
    private View inputBar;
    private EditText text;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new TvStore(this);
        if (store.host() == null) {
            startActivity(new Intent(this, PairActivity.class));
            finish();
            return;
        }
        getWindow().setDecorFitsSystemWindows(false); // the default since Android 15
        setContentView(R.layout.activity_remote);
        Perms.requestLocalNetwork(this);

        name = findViewById(R.id.tv_name);
        status = findViewById(R.id.status);
        volumeLabel = findViewById(R.id.volume_label);
        inputBar = findViewById(R.id.input_bar);
        text = findViewById(R.id.text);

        View content = findViewById(R.id.content);
        int top = content.getPaddingTop(), bottom = content.getPaddingBottom();
        findViewById(R.id.root).setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsets.Type.ime());
            content.setPadding(content.getPaddingLeft(), top + bars.top, content.getPaddingRight(), bottom + bars.bottom);
            // One back gesture closes both: when the keyboard goes away, so does the text field.
            boolean imeNow = insets.isVisible(WindowInsets.Type.ime());
            if (imeShown && !imeNow && inputBar.getVisibility() == View.VISIBLE) hideInput();
            imeShown = imeNow;
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) inputBar.getLayoutParams();
            lp.bottomMargin = Math.max(ime.bottom, bars.bottom);
            inputBar.setLayoutParams(lp);
            return insets;
        });

        DpadView dpad = findViewById(R.id.dpad);
        dpad.setListener((zone, direction) -> {
            int code = switch (zone) {
                case DpadView.UP -> UP;
                case DpadView.DOWN -> DOWN;
                case DpadView.LEFT -> LEFT;
                case DpadView.RIGHT -> RIGHT;
                default -> CENTER;
            };
            key(code, direction);
        });

        bindKey(R.id.power, POWER, false);
        bindKey(R.id.back, BACK, false);
        bindKey(R.id.home, HOME, false);
        bindKey(R.id.vol_down, VOL_DOWN, true);
        bindKey(R.id.vol_up, VOL_UP, true);
        bindKey(R.id.mute, VOL_MUTE, false);
        bindKey(R.id.rewind, REWIND, false);
        bindKey(R.id.play_pause, PLAY_PAUSE, false);
        bindKey(R.id.forward, FORWARD, false);
        Press.bind(findViewById(R.id.keyboard), this::toggleInput, false);
        findViewById(R.id.tv_switch).setOnClickListener(v ->
                startActivity(new Intent(this, PairActivity.class)));

        text.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO) {
                submitText();
                return true;
            }
            return false;
        });
        text.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (!syncing) syncText(s.toString());
            }
        });
    }

    private void bindKey(int id, int code, boolean repeat) {
        Press.bind(findViewById(id), () -> key(code, RemoteSession.SHORT), repeat);
    }

    private void key(int code, int direction) {
        if (session != null) session.key(code, direction);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (store.host() == null) return;
        name.setText(store.name());
        connect();
    }

    @Override
    protected void onStop() {
        disconnect();
        stopRediscovery();
        super.onStop();
    }

    private void connect() {
        disconnect();
        state = null;
        session = new RemoteSession(store.host(), store.pin(), this);
    }

    private void disconnect() {
        handler.removeCallbacks(showConnecting);
        if (session != null) {
            session.close();
            session = null;
        }
    }

    // ---- Session callbacks ----

    @Override
    public void onState(RemoteSession.State s) {
        state = s;
        handler.removeCallbacks(showConnecting);
        switch (s) {
            case CONNECTING -> {
                // Only mention it if it takes a noticeable moment.
                if (status.getVisibility() != View.VISIBLE) handler.postDelayed(showConnecting, 700);
            }
            case CONNECTED -> {
                stopRediscovery();
                updateStatus();
            }
            case UNREACHABLE -> {
                showStatus(getString(R.string.state_unreachable));
                startRediscovery();
            }
            case NOT_PAIRED -> {
                disconnect();
                startActivity(new Intent(this, PairActivity.class)
                        .putExtra(PairActivity.EXTRA_NAME, store.name())
                        .putExtra(PairActivity.EXTRA_HOST, store.host())
                        .putExtra(PairActivity.EXTRA_REPAIR, true));
                finish();
            }
        }
    }

    @Override
    public void onPower(boolean on) {
        powerOn = on;
        updateStatus();
    }

    @Override
    public void onVolume(int level, int max, boolean muted) {
        if (muted) volumeLabel.setText(R.string.muted);
        else if (max > 0) volumeLabel.setText(getString(R.string.volume_level, level));
        else volumeLabel.setText(R.string.volume);
    }

    @Override
    public void onTrusted(String fingerprint) {
        store.savePin(fingerprint);
    }

    @Override
    public void onKeyboardRequested(String current) {
        if (inputBar.getVisibility() == View.VISIBLE) return;
        setFieldQuietly(current);
        showInput();
    }

    private void updateStatus() {
        if (state == RemoteSession.State.CONNECTED) {
            if (powerOn) status.setVisibility(View.GONE);
            else showStatus(getString(R.string.state_off));
        }
    }

    private void showStatus(CharSequence s) {
        status.setText(s);
        status.setVisibility(View.VISIBLE);
    }

    /** The TV's address may change (DHCP): look it up again by its name. */
    private void startRediscovery() {
        if (rediscovery != null) return;
        String tvName = store.name();
        rediscovery = new Discovery(this, (found, host) -> {
            if (found.equals(tvName) && !host.equals(store.host())) {
                store.updateHost(host);
                stopRediscovery();
                connect();
            }
        });
        rediscovery.start();
    }

    private void stopRediscovery() {
        if (rediscovery != null) {
            rediscovery.stop();
            rediscovery = null;
        }
    }

    // ---- Text input ----

    private void toggleInput() {
        if (inputBar.getVisibility() == View.VISIBLE) {
            hideInput();
        } else {
            setFieldQuietly("");
            showInput();
        }
    }

    private void setFieldQuietly(String value) {
        syncing = true;
        text.setText(value);
        text.setSelection(value.length());
        syncing = false;
        sent = value;
    }

    /** Mirrors the phone field onto the TV: erase what changed with DEL, then insert the new tail. */
    private void syncText(String now) {
        if (session == null) {
            sent = now;
            return;
        }
        int common = 0;
        int max = Math.min(sent.length(), now.length());
        while (common < max && sent.charAt(common) == now.charAt(common)) common++;
        // An emoji is two chars but one DEL on the TV, and must not be cut in half.
        if (common > 0 && Character.isHighSurrogate(now.charAt(common - 1))) common--;
        for (int i = sent.codePointCount(common, sent.length()); i > 0; i--) session.key(DEL, RemoteSession.SHORT);
        if (now.length() > common) session.insert(now.substring(common), now.length());
        sent = now;
    }

    private void showInput() {
        inputBar.setVisibility(View.VISIBLE);
        text.requestFocus();
        getSystemService(InputMethodManager.class).showSoftInput(text, 0);
    }

    private void hideInput() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(text.getWindowToken(), 0);
        text.clearFocus();
        inputBar.setVisibility(View.GONE);
    }

    private void submitText() {
        key(ENTER, RemoteSession.SHORT);
        hideInput();
    }

    // ---- Phone volume buttons control the TV while the remote is open ----

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            key(keyCode == KeyEvent.KEYCODE_VOLUME_UP ? VOL_UP : VOL_DOWN, RemoteSession.SHORT);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return true;
        return super.onKeyUp(keyCode, event);
    }
}

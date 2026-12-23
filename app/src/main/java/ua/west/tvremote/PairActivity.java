package ua.west.tvremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PairActivity extends Activity {

    static final String EXTRA_NAME = "name", EXTRA_HOST = "host", EXTRA_REPAIR = "repair";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Map<String, TextView> rows = new HashMap<>();
    private final Map<String, String> hosts = new HashMap<>();

    private Discovery discovery;
    private volatile Pairing pairing;
    private String tvName, tvHost;
    private int attempt;

    private LinearLayout list;
    private View choose, codeStep, progress;
    private TextView prompt, message;
    private EditText code;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setDecorFitsSystemWindows(false); // the default since Android 15
        setContentView(R.layout.activity_pair);
        Perms.requestLocalNetwork(this);

        View root = findViewById(R.id.root);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime()
                    | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return insets;
        });

        list = findViewById(R.id.list);
        choose = findViewById(R.id.choose);
        codeStep = findViewById(R.id.code_step);
        progress = findViewById(R.id.code_progress);
        prompt = findViewById(R.id.code_prompt);
        message = findViewById(R.id.message);
        code = findViewById(R.id.code);

        findViewById(R.id.manual).setOnClickListener(v -> askForIp());
        findViewById(R.id.cancel).setOnClickListener(v -> backToList(null));
        code.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                if (s.length() == 6 && code.isEnabled()) submit(s.toString().toUpperCase(java.util.Locale.ROOT));
            }
        });

        discovery = new Discovery(this, this::onFound);

        Intent in = getIntent();
        if (in.getStringExtra(EXTRA_HOST) != null) {
            if (in.getBooleanExtra(EXTRA_REPAIR, false)) showMessage(getString(R.string.pair_again), false);
            startPairing(in.getStringExtra(EXTRA_NAME), in.getStringExtra(EXTRA_HOST));
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        discovery.start();
    }

    @Override
    protected void onStop() {
        discovery.stop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        attempt++; // whatever is still running must not touch this screen or start a new pairing
        closePairing();
        worker.shutdown();
        super.onDestroy();
    }

    // ---- Step 1 ----

    private void onFound(String name, String host) {
        hosts.put(name, host);
        if (rows.containsKey(name)) return;
        TextView row = new TextView(this);
        row.setText(name);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        row.setTextColor(getColor(R.color.text_primary));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_row);
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_tv, 0, 0, 0);
        row.setCompoundDrawableTintList(getColorStateList(R.color.accent));
        row.setCompoundDrawablePadding(dp(16));
        row.setPadding(dp(18), 0, dp(18), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        lp.bottomMargin = dp(8);
        row.setOnClickListener(v -> startPairing(name, hosts.get(name)));
        list.addView(row, lp);
        rows.put(name, row);
    }

    private void askForIp() {
        EditText ip = new EditText(this);
        ip.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ip.setHint(R.string.pair_ip_hint);
        ip.setSingleLine();
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(ip);
        new AlertDialog.Builder(this)
                .setTitle(R.string.pair_manual)
                .setView(box)
                .setPositiveButton(R.string.pair_connect, (d, w) -> {
                    String host = ip.getText().toString().trim();
                    if (!host.isEmpty()) startPairing(host, host);
                })
                .setNegativeButton(R.string.pair_cancel, null)
                .show();
        ip.requestFocus();
    }

    // ---- Step 2 ----

    private void startPairing(String name, String host) {
        tvName = name;
        tvHost = host;
        int my = ++attempt;
        closePairing();
        choose.setVisibility(View.GONE);
        codeStep.setVisibility(View.VISIBLE);
        prompt.setText(getString(R.string.pair_starting, name));
        code.setText("");
        code.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        String client = clientName();
        worker.execute(() -> {
            try {
                Pairing p = Pairing.start(host, client);
                runOnUiThread(() -> {
                    if (my != attempt) {
                        // Cancelled meanwhile. Closing TLS writes data: never on the main thread.
                        new Thread(p::close).start();
                        return;
                    }
                    pairing = p;
                    prompt.setText(getString(R.string.pair_code_prompt, name));
                    progress.setVisibility(View.INVISIBLE);
                    code.setEnabled(true);
                    code.requestFocus();
                    getSystemService(InputMethodManager.class).showSoftInput(code, 0);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (my == attempt) backToList(getString(R.string.pair_failed, name));
                });
            }
        });
    }

    private void submit(String value) {
        Pairing p = pairing;
        if (p == null) return;
        int my = attempt;
        code.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            try {
                p.finish(value);
                p.close();
                runOnUiThread(() -> {
                    if (my != attempt) return;
                    pairing = null;
                    new TvStore(this).save(tvName, tvHost);
                    startActivity(new Intent(this, RemoteActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK));
                    finish();
                });
            } catch (Pairing.WrongCodeException e) {
                runOnUiThread(() -> {
                    if (my != attempt) return;
                    if (e.byTv) {
                        showMessage(getString(R.string.pair_new_code), true);
                        startPairing(tvName, tvHost);
                    } else {
                        showMessage(getString(R.string.pair_wrong_code), true);
                        progress.setVisibility(View.INVISIBLE);
                        code.setEnabled(true);
                        code.setText("");
                        code.requestFocus();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (my == attempt) backToList(getString(R.string.pair_failed, tvName));
                });
            }
        });
    }

    private void backToList(String error) {
        attempt++;
        closePairing();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(code.getWindowToken(), 0);
        codeStep.setVisibility(View.GONE);
        choose.setVisibility(View.VISIBLE);
        if (error != null) showMessage(error, true);
        else message.setVisibility(View.GONE);
    }

    private void closePairing() {
        Pairing p = pairing;
        pairing = null;
        if (p != null) worker.execute(p::close);
    }

    private void showMessage(String text, boolean error) {
        message.setText(text);
        message.setTextColor(getColor(error ? R.color.error : R.color.text_secondary));
        message.setVisibility(View.VISIBLE);
    }

    private String clientName() {
        String n = Settings.Global.getString(getContentResolver(), Settings.Global.DEVICE_NAME);
        return n != null && !n.isEmpty() ? n : Build.MODEL;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}

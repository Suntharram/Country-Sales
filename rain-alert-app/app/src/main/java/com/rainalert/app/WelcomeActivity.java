package com.rainalert.app;

import android.accounts.AccountManager;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Setup: pick the phone's Google account, create a key in AI Studio (Google does the sign-in there), paste it.
 * The chosen address is only a label kept on this phone; the app itself has no server and no login.
 */
public class WelcomeActivity extends Activity {
    private static final int PICK_ACCOUNT = 1;
    private Prefs prefs;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.welcome);
        prefs = new Prefs(this);
        findViewById(R.id.google).setOnClickListener(v -> pickAccount());
        findViewById(R.id.save_key).setOnClickListener(v -> save());
        findViewById(R.id.skip).setOnClickListener(v -> done());
        findViewById(R.id.remove).setOnClickListener(v -> { prefs.key(""); labels(); });
        labels();
    }

    private void labels() {
        String account = prefs.account();
        text(R.id.account, account.isEmpty() ? "Choose your Google account. Google AI Studio then opens so you can create a free key."
                : "Account: " + account);
        text(R.id.key_state, prefs.key().isEmpty() ? "Copy the key in AI Studio, come back here and tap the button. It stays hidden, only on this phone."
                : "A key is already saved and hidden. Paste a new one to replace it.");
        findViewById(R.id.remove).setVisibility(prefs.key().isEmpty() ? View.GONE : View.VISIBLE);
        text(R.id.skip, prefs.key().isEmpty() ? "Skip for now" : "Back to the app");
    }

    private void text(int id, String s) { ((TextView) findViewById(id)).setText(s); }
    private void toast(String s) { runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_LONG).show()); }

    private void pickAccount() {
        try {
            startActivityForResult(AccountManager.newChooseAccountIntent(null, null, new String[]{"com.google"},
                    null, null, null, null), PICK_ACCOUNT);
        } catch (ActivityNotFoundException e) {
            openStudio("");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK_ACCOUNT || result != RESULT_OK || data == null) return;
        String account = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
        prefs.account(account == null ? "" : account);
        labels();
        openStudio(prefs.account());
    }

    static Uri studio(String account) {
        String keys = "https://aistudio.google.com/apikey";
        return account.isEmpty() ? Uri.parse(keys) : Uri.parse("https://accounts.google.com/AccountChooser").buildUpon()
                .appendQueryParameter("Email", account).appendQueryParameter("continue", keys).build();
    }

    private void openStudio(String account) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, studio(account))); }
        catch (ActivityNotFoundException e) { toast("No browser found. Open aistudio.google.com/apikey on any device."); }
    }

    static boolean looksLikeKey(String s) { return s.matches("[A-Za-z0-9_.\\-]{20,200}"); }

    private void save() {
        EditText box = findViewById(R.id.key);
        String key = box.getText().toString().trim();
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        boolean pasted = key.isEmpty();
        if (pasted) {
            ClipData d = clip.getPrimaryClip();
            if (d != null && d.getItemCount() > 0) key = String.valueOf(d.getItemAt(0).coerceToText(this)).trim();
        }
        if (!looksLikeKey(key)) { toast("No key found. Copy the key in AI Studio first."); return; }
        String k = key;
        toast("Checking the key…");
        new Thread(() -> {
            try {
                Net.gemini(k, "Reply with OK", 20000);
            } catch (Net.HttpError e) {
                if (e.code != 429 && e.code < 500) { toast("Key not accepted: " + e.getMessage()); return; }
            } catch (Exception e) { toast("Could not check the key. Check your internet."); return; }
            prefs.key(k);
            toast("AI is ready");
            runOnUiThread(() -> {
                if (pasted && Build.VERSION.SDK_INT >= 28) clip.clearPrimaryClip();
                done();
            });
        }).start();
    }

    private void done() {
        prefs.welcomed();
        finish();
    }
}

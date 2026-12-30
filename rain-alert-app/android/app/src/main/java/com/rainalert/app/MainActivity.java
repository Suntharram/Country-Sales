package com.rainalert.app;

import android.Manifest;
import android.accounts.AccountManager;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.speech.RecognizerIntent;

import org.json.JSONObject;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.flutter.embedding.android.FlutterActivity;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;

/** Bridge between the Flutter screens and the phone. */
public class MainActivity extends FlutterActivity {
    private static final int NOTIFY = 1, SPEAK = 3, ACCOUNT = 4, PLACE = 5; // 2 and 6 are in Where
    private final Where where = new Where(this);
    private final ExecutorService io = Executors.newCachedThreadPool();
    private Prefs prefs;
    private MethodChannel channel;
    private MethodChannel.Result waitingSpeech, waitingAccount, waitingPlace;
    private String placeName = "";

    @Override protected void onCreate(Bundle state) {
        prefs = new Prefs(this);
        // A fresh install after today's alert time should not alert at once.
        if (!prefs.p.contains("last_daily")) Alerts.markDaily(prefs, ZonedDateTime.now());
        super.onCreate(state);
        Alerts.schedule(this);
        io.execute(() -> check(false)); // sends today's alert if it was missed
    }

    @Override public String getInitialRoute() { return route(getIntent()); }

    private static String route(Intent i) {
        return Intent.ACTION_SEND.equals(i.getAction()) ? "/shared" : i.getBooleanExtra("alert", false) ? "/alert" : "/";
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!"/".equals(route(intent)) && channel != null) channel.invokeMethod("open", route(intent));
    }

    @Override protected void onDestroy() {
        Speech.stop();
        io.shutdown();
        super.onDestroy();
    }

    @Override public void configureFlutterEngine(FlutterEngine engine) {
        super.configureFlutterEngine(engine);
        channel = new MethodChannel(engine.getDartExecutor().getBinaryMessenger(), "rain");
        channel.setMethodCallHandler(this::handle);
    }

    /** Speaks separately, so the screen does not wait for the voice. */
    private boolean check(boolean test) {
        List<String> aloud = new ArrayList<>();
        boolean loaded = Alerts.check(getApplicationContext(), test, aloud);
        new Thread(() -> { for (String s : aloud) Alerts.say(getApplicationContext(), s); }).start();
        return loaded;
    }

    interface Work { Object run() throws Exception; }

    /** Runs off the main thread and answers Flutter with the value or a readable error. */
    private void later(MethodChannel.Result r, Work w) {
        io.execute(() -> {
            try {
                Object v = w.run();
                runOnUiThread(() -> r.success(v));
            } catch (Net.HttpError e) {
                runOnUiThread(() -> r.error("http", e.getMessage(), null));
            } catch (Exception e) {
                runOnUiThread(() -> r.error("failed", "Could not connect. Check your internet.", null));
            }
        });
    }

    private void handle(MethodCall call, MethodChannel.Result r) {
        switch (call.method) {
            case "state": state(r); break;
            case "set": set(call.arguments()); state(r); break;
            case "forecast":
                Prefs.Place at = prefs.place(call.arguments());
                if (at == null) r.success(null);
                else later(r, () -> Net.forecast(at, 12000).json(prefs.language()).toString());
                break;
            case "lastAlert": r.success(prefs.p.getString("last_alert", null)); break;
            case "trip":
                later(r, () -> {
                    JSONObject all = Trip.all(prefs, 12000);
                    return all == null ? null : all.toString();
                });
                break;
            case "search": later(r, () -> Net.places(call.arguments(), prefs.place(Prefs.HERE)).toString()); break;
            case "savePlace": later(r, () -> {
                double lat = call.argument("lat"), lon = call.argument("lon");
                String name = call.argument("name");
                if (name.isEmpty()) try { name = Net.areaName(lat, lon); } catch (Exception e) { name = ""; }
                String id = call.argument("id");
                prefs.place(id, name.isEmpty() ? "Pinned place" : name, lat, lon);
                if (Prefs.HERE.equals(id)) prefs.p.edit().putBoolean("here_auto", false).apply(); // chosen by hand: keep it
                else if (Prefs.VIA.equals(id)) prefs.p.edit().putInt("route", 9).apply(); // the added road is the last one
                else prefs.p.edit().remove("via_place").putInt("route", 0).apply(); // a new trip starts with the quickest road
                return null;
            }); break;
            case "whereAmI": where.ask((result, l) -> r.success(l == null ? null : new double[]{l.getLatitude(), l.getLongitude()})); break;
            case "openGoogleMaps": openGoogleMaps(call.arguments()); r.success(null); break;
            case "googlePick": pick(GooglePick.search(call.arguments(), prefs.place(Prefs.HERE)), "", r); break;
            case "shared": shared(r); break;
            case "useLocation": useLocation(r); break;
            case "followLocation": followLocation(r); break;
            case "directions": directions(); r.success(null); break;
            case "removeVia": prefs.p.edit().remove("via_place").putInt("route", 0).apply(); r.success(null); break;
            case "test": later(r, () -> check(true)); break;
            case "testAlarm": Alerts.alarm(this, Alerts.TEST, System.currentTimeMillis() + 60_000, true); r.success(null); break;
            case "snooze": Alerts.alarm(this, Alerts.SNOOZE, System.currentTimeMillis() + 600_000, true); r.success(null); break;
            case "askNotifications":
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
                r.success(null);
                break;
            case "fix": fix(call.arguments()); r.success(null); break;
            case "listen": listen(r); break;
            case "ask":
                later(r, () -> Net.gemini(prefs.key(), Net.questionPrompt(
                        Net.forecast(prefs.place(Prefs.HERE), 12000), Trip.load(prefs, 12000), call.argument("before"), call.argument("question")), 30000));
                break;
            case "say": later(r, () -> { Speech.say(getApplicationContext(), call.arguments()); return null; }); break;
            case "stopSaying": Speech.stop(); r.success(null); break;
            case "google": google(r); break;
            case "pasteKey": pasteKey(call.arguments(), r); break;
            case "removeKey": prefs.key(""); state(r); break;
            default: r.notImplemented();
        }
    }

    private void state(MethodChannel.Result r) {
        try {
            r.success(prefs.json().put("notifications", notificationsOk()).put("version", version())
                    .put("battery", getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())).toString());
        } catch (org.json.JSONException e) { r.error("failed", e.getMessage(), null); }
    }

    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { return ""; }
    }

    private boolean notificationsOk() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        Alerts.channels(this);
        return nm.areNotificationsEnabled()
                && nm.getNotificationChannel(Alerts.LOUD).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private void set(Map<String, Object> values) {
        SharedPreferences.Editor e = prefs.p.edit();
        for (Map.Entry<String, Object> v : values.entrySet()) {
            if (v.getValue() instanceof Boolean) e.putBoolean(v.getKey(), (Boolean) v.getValue());
            else if (v.getValue() instanceof Integer) e.putInt(v.getKey(), (Integer) v.getValue());
            else e.putString(v.getKey(), String.valueOf(v.getValue()));
        }
        e.commit();
        // Choosing a time that has already passed today means "from tomorrow".
        if (values.containsKey("hour") && Alerts.dailyDue(prefs, ZonedDateTime.now())) Alerts.markDaily(prefs, ZonedDateTime.now());
        Alerts.schedule(this);
        if (values.containsKey("lead") || values.containsKey("level")) io.execute(() -> check(false));
    }

    // ---- Permissions and phone settings

    private boolean open(Intent i) {
        try { startActivity(i); return true; }
        catch (ActivityNotFoundException | SecurityException e) { return false; }
    }

    private void fix(String what) {
        Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
        if ("notifications".equals(what))
            open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        else if ("battery".equals(what)) {
            if (!open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())))) open(details);
        } else {
            // Phone makers have their own "Autostart" pages, and no standard way to open them.
            String[][] pages = {{"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                    {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                    {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                    {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"}};
            for (String[] p : pages) if (open(new Intent().setComponent(new ComponentName(p[0], p[1])))) return;
            open(details);
        }
    }

    /** Makes the phone's position the main place, under its area name. Answers how it went. */
    private void useLocation(MethodChannel.Result r) {
        where.ask((result, l) -> {
            if (l == null) { r.success(result); return; }
            later(r, () -> { here(l); return result; });
        });
    }

    /** Once the phone's position is used, it is kept up to date. Answers whether the place moved. */
    private void followLocation(MethodChannel.Result r) {
        if (!prefs.p.getBoolean("here_auto", false)) { r.success(false); return; }
        where.quietly((result, l) -> {
            Prefs.Place old = prefs.place(Prefs.HERE);
            if (l == null || Trip.km(new double[]{old.lat, old.lon}, new double[]{l.getLatitude(), l.getLongitude()}) < 1) r.success(false);
            else later(r, () -> { here(l); return true; });
        });
    }

    private void here(Location l) {
        String name = "";
        try { name = Net.areaName(l.getLatitude(), l.getLongitude()); } catch (Exception e) { android.util.Log.w("RainAlert", "No area name", e); }
        prefs.place(Prefs.HERE, name.isEmpty() ? "My location" : name, l.getLatitude(), l.getLongitude());
        prefs.p.edit().putBoolean("here_auto", true).apply();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == Where.PERMISSION) where.onPermission();
    }

    private static void answer(MethodChannel.Result r, Object v) { if (r != null) r.success(v); }

    /** Google Maps with the person's own account. A place shared from there comes back to this app. */
    private void openGoogleMaps(String query) {
        Prefs.Place near = prefs.place(Prefs.HERE);
        String q = Uri.encode(query);
        Intent app = query.isEmpty() ? getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps")
                : new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + near.lat + "," + near.lon + "?q=" + q)).setPackage("com.google.android.apps.maps");
        if (app == null || !open(app)) open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=" + q)));
    }

    /** Google's own map page inside the app; answers with the place that was tapped there. */
    private void pick(Uri page, String name, MethodChannel.Result r) {
        answer(waitingPlace, null);
        waitingPlace = r;
        placeName = name;
        startActivityForResult(new Intent(this, GooglePick.class).setData(page), PLACE);
    }

    /** A place shared from Google Maps. Most links only say where they lead once Google's page is open. */
    private void shared(MethodChannel.Result r) {
        String text = getIntent().getStringExtra(Intent.EXTRA_TEXT), subject = getIntent().getStringExtra(Intent.EXTRA_SUBJECT);
        if (text == null) { r.success(null); return; }
        io.execute(() -> {
            JSONObject found = null;
            try { found = MapLink.resolve(text, prefs.place(Prefs.HERE)); } catch (Exception e) { android.util.Log.w("RainAlert", "Link not read", e); }
            String place = found == null ? null : found.toString(), url = MapLink.url(text), title = MapLink.title(text);
            runOnUiThread(() -> {
                Uri page = url == null ? null : Uri.parse(url);
                if (place == null && page != null && GooglePick.allowed(page)) pick(page, !title.isEmpty() ? title : subject == null ? "" : subject, r);
                else r.success(place);
            });
        });
    }

    /** Google Maps with live traffic for the same trip. */
    private void directions() {
        Prefs.Place home = prefs.place(Prefs.HOME), work = prefs.place(Prefs.WORK), via = prefs.place(Prefs.VIA);
        if (home == null || work == null) return;
        Uri.Builder u = Uri.parse("https://www.google.com/maps/dir/?api=1&travelmode=driving").buildUpon()
                .appendQueryParameter("origin", home.lat + "," + home.lon).appendQueryParameter("destination", work.lat + "," + work.lon);
        if (via != null && prefs.route() == 9) u.appendQueryParameter("waypoints", via.lat + "," + via.lon);
        open(new Intent(Intent.ACTION_VIEW, u.build()));
    }

    // ---- Voice, Google account and AI key

    private void listen(MethodChannel.Result r) {
        Speech.stop();
        answer(waitingSpeech, null);
        waitingSpeech = r;
        try {
            startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en".equals(prefs.language()) ? "en-IN" : "ta-IN"), SPEAK);
        } catch (ActivityNotFoundException e) {
            waitingSpeech = null;
            r.error("voice", "Voice typing is not on this phone. Install the Google app, or type.", null);
        }
    }

    private void google(MethodChannel.Result r) {
        answer(waitingAccount, null);
        waitingAccount = r;
        try {
            startActivityForResult(AccountManager.newChooseAccountIntent(null, null, new String[]{"com.google"},
                    null, null, null, null), ACCOUNT);
        } catch (ActivityNotFoundException e) {
            waitingAccount = null;
            open(new Intent(Intent.ACTION_VIEW, studio("")));
            r.success(null);
        }
    }

    static Uri studio(String account) {
        String keys = "https://aistudio.google.com/apikey";
        return account.isEmpty() ? Uri.parse(keys) : Uri.parse("https://accounts.google.com/AccountChooser").buildUpon()
                .appendQueryParameter("Email", account).appendQueryParameter("continue", keys).build();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        boolean ok = result == RESULT_OK && data != null;
        if (request == Where.TURN_ON) where.onTurnedOn(result == RESULT_OK);
        else if (request == SPEAK) {
            ArrayList<String> said = ok ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
            answer(waitingSpeech, said == null || said.isEmpty() ? null : said.get(0));
            waitingSpeech = null;
        } else if (request == PLACE) {
            String name = !ok ? "" : placeName.isEmpty() ? data.getStringExtra("name") : placeName;
            if (result == GooglePick.OTHER) answer(waitingPlace, "{\"other\":true}");
            else answer(waitingPlace, ok ? new JSONObject(Map.of("name", name, "lat", data.getDoubleExtra("lat", 0),
                    "lon", data.getDoubleExtra("lon", 0))).toString() : null);
            waitingPlace = null;
        } else if (request == ACCOUNT) {
            if (ok) {
                String account = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
                prefs.p.edit().putString("account", account == null ? "" : account).apply();
                open(new Intent(Intent.ACTION_VIEW, studio(prefs.account())));
            }
            answer(waitingAccount, null);
            waitingAccount = null;
        }
    }

    static boolean looksLikeKey(String s) { return s.matches("[A-Za-z0-9_.\\-]{20,200}"); }

    /** Takes the typed key, or else the copied one. It is checked with Google before it is saved. */
    private void pasteKey(String typed, MethodChannel.Result r) {
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        String key = typed.trim();
        boolean copied = key.isEmpty();
        if (copied) {
            ClipData d = clip.getPrimaryClip();
            if (d != null && d.getItemCount() > 0) key = String.valueOf(d.getItemAt(0).coerceToText(this)).trim();
        }
        if (!looksLikeKey(key)) { r.error("key", "No key found. Copy the key in AI Studio first.", null); return; }
        String k = key;
        later(r, () -> {
            try { Net.gemini(k, "Reply with OK", 20000); }
            catch (Net.HttpError e) { if (e.code != 429 && e.code < 500) throw e; } // busy is fine, refused is not
            prefs.key(k);
            if (copied && Build.VERSION.SDK_INT >= 28) runOnUiThread(clip::clearPrimaryClip);
            return true;
        });
    }
}

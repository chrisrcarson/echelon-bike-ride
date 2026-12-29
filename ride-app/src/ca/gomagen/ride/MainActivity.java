package ca.gomagen.ride;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

public final class MainActivity extends Activity implements BikeLink.Listener {
    private static final int BG = 0xFF0E1114, TILE = 0xFF1A1F24, TEXT = 0xFFF2F5F7, DIM = 0xFF9AA5AE;
    private static final int GREEN = 0xFF35C98E, AMBER = 0xFFF2B84B, RED = 0xFFE5645A;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Ride ride = new Ride();
    private BikeLink link;
    private boolean demo;
    private TextView status, cadence, resistance, resistanceMax, power, time, distance, speed, calories, revs;
    private Button button;
    private View stats, classView;
    private ClassScreen youtube;
    private TextView sCadence, sResistance, sPower, sTime, sDistance, sCalories, sStatus;
    private Button sButton;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        link = new BikeLink(this, this);
        demo = getIntent().getBooleanExtra("demo", false);
        setContentView(build());
        refresh();
        if (demo) startDemo();
    }

    @Override protected void onStart() {
        super.onStart();
        if (classView.getVisibility() == View.VISIBLE) youtube.open();
        if (demo) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) link.open();
        else requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION}, 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) link.open();
        else setStatus("Allow location access so the tablet can find the bike", RED);
    }

    /** Leaves the bike free for other apps when nobody is riding. */
    @Override protected void onStop() {
        super.onStop();
        youtube.pause();
        if (!ride.active) link.close();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        link.close();
        youtube.destroy();
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void showClass(boolean show) {
        classView.setVisibility(show ? View.VISIBLE : View.GONE);
        stats.setVisibility(show ? View.GONE : View.VISIBLE);
        if (show) youtube.open();
        else youtube.pause();
    }

    @Override public void onBackPressed() {
        if (classView.getVisibility() != View.VISIBLE) super.onBackPressed();
        else if (!youtube.back()) showClass(false);
    }

    // --- Bike events ---

    @Override public void onState(BikeLink.State s) {
        if (s == BikeLink.State.READY && ride.active) sendStart();
        if (s != BikeLink.State.READY) ride.cadence = 0;
        refresh();
    }

    @Override public void onFrame(byte[] f) {
        ride.onFrame(f);
        refresh();
    }

    private void sendStart() {
        ride.awaitConfirm();
        startTries = 0;
        main.removeCallbacks(startCheck);
        startCheck.run();
    }

    private int startTries;

    /** Sends the start command up to three times; after that, shows the bike's numbers anyway. */
    private final Runnable startCheck = new Runnable() {
        @Override public void run() {
            if (!ride.active || ride.isConfirmed()) return;
            if (startTries++ == 3) {
                ride.confirmStart();
                return;
            }
            link.send(Protocol.frame(Protocol.WORKOUT, 1));
            main.postDelayed(this, 3000);
        }
    };

    private void onButton() {
        if (link.state() == BikeLink.State.VERIFICATION) {
            link.open();
        } else if (!ride.active) {
            ride.start();
            sendStart();
        } else {
            new AlertDialog.Builder(this).setTitle("End this ride?")
                    .setPositiveButton("End ride", (d, w) -> {
                        main.removeCallbacks(startCheck);
                        ride.end();
                        link.send(Protocol.frame(Protocol.WORKOUT, 0));
                        refresh();
                    })
                    .setNegativeButton("Keep riding", null).show();
        }
        refresh();
    }

    // --- Screen ---

    private void refresh() {
        cadence.setText(String.valueOf(ride.cadence));
        resistance.setText(ride.resistance == 0 ? "–" : String.valueOf(ride.resistance));
        resistanceMax.setText("of " + ride.maxResistance);
        power.setText(String.valueOf(Math.round(ride.watts())));
        int s = ride.seconds;
        time.setText(s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60));
        distance.setText(String.format(Locale.US, "%.2f", ride.distanceKm()));
        speed.setText(String.format(Locale.US, "%.1f", ride.speedKmh()));
        calories.setText(String.valueOf(Math.round(ride.calories())));
        revs.setText(String.valueOf(ride.revs));

        BikeLink.State st = link.state();
        boolean ready = demo || st == BikeLink.State.READY;
        if (demo) setStatus("DEMO: not real data", AMBER);
        else switch (st) {
            case READY: setStatus(ride.active ? "Riding" : ride.seconds > 0 ? "Ride finished" : "Bike connected", GREEN); break;
            case CONNECTING: setStatus("Connecting to the bike…", AMBER); break;
            case NOT_FOUND: setStatus("Bike not found. Turn the pedals, and close the Echelon app if it is open", AMBER); break;
            case BLUETOOTH_OFF: setStatus("Turn on Bluetooth in the tablet's settings", RED); break;
            case VERIFICATION: setStatus("The bike asked for Echelon verification, so the app stopped", RED); break;
            default: setStatus(ride.active ? "Connection lost. Looking for the bike…" : "Looking for the bike…", AMBER);
        }
        boolean retry = st == BikeLink.State.VERIFICATION;
        button.setText(retry ? "Try again" : ride.active ? "End ride" : "Start ride");
        button.setEnabled(ready || retry || ride.active);
        button.setAlpha(button.isEnabled() ? 1f : 0.35f);
        button.setBackground(round(ride.active ? RED : GREEN, 14));

        sCadence.setText(cadence.getText());
        sResistance.setText(resistance.getText());
        sPower.setText(power.getText());
        sTime.setText(time.getText());
        sDistance.setText(distance.getText());
        sCalories.setText(calories.getText());
        sButton.setText(button.getText());
        sButton.setEnabled(button.isEnabled());
        sButton.setAlpha(button.getAlpha());
        sButton.setBackground(round(ride.active ? RED : GREEN, 12));
    }

    private void setStatus(String s, int color) {
        status.setText(s);
        status.setTextColor(color);
        // Beside a video, only problems need words.
        sStatus.setText(s);
        sStatus.setTextColor(color);
        sStatus.setVisibility(color == GREEN ? View.GONE : View.VISIBLE);
    }

    private View build() {
        FrameLayout all = new FrameLayout(this);
        stats = buildStats();
        classView = buildClass();
        classView.setVisibility(View.GONE);
        all.addView(stats);
        all.addView(classView);
        return all;
    }

    /** YouTube on top, stats strip along the bottom. */
    private View buildClass() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        youtube = new ClassScreen(this);
        root.addView(youtube, new LinearLayout.LayoutParams(-1, 0, 1));
        sStatus = text(18, AMBER, false);
        sStatus.setGravity(Gravity.CENTER);
        sStatus.setPadding(0, dp(6), 0, 0);
        root.addView(sStatus, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(16), dp(4), dp(16), dp(4));
        Button close = action("Close", 20, v -> showClass(false));
        close.setTextColor(TEXT);
        close.setBackground(round(0xFF2A3138, 12));
        strip.addView(close, new LinearLayout.LayoutParams(dp(140), dp(60)));
        sCadence = cell(strip, "Cadence");
        sResistance = cell(strip, "Resistance");
        sPower = cell(strip, "Watts (est.)");
        sTime = cell(strip, "Time");
        sDistance = cell(strip, "km (est.)");
        sCalories = cell(strip, "kcal (est.)");
        sButton = action("", 20, v -> onButton());
        strip.addView(sButton, new LinearLayout.LayoutParams(dp(140), dp(60)));
        root.addView(strip, new LinearLayout.LayoutParams(-1, dp(88)));
        return root;
    }

    private TextView cell(LinearLayout strip, String label) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        TextView v = text(32, TEXT, true), l = text(15, DIM, false);
        v.setIncludeFontPadding(false);
        l.setIncludeFontPadding(false);
        l.setText(label);
        for (TextView x : new TextView[] {v, l}) {
            x.setGravity(Gravity.CENTER);
            c.addView(x, new LinearLayout.LayoutParams(-1, -2));
        }
        strip.addView(c, new LinearLayout.LayoutParams(0, -1, label.equals("Time") ? 1.4f : 1));
        return v;
    }

    private Button action(String label, int size, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(size);
        b.setTextColor(BG);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setOnClickListener(l);
        return b;
    }

    private View buildStats() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(24), dp(20), dp(24), dp(20));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        status = text(24, AMBER, false);
        bar.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        Button open = action("Cycle class", 24, v -> showClass(true));
        open.setTextColor(TEXT);
        open.setBackground(round(0xFF2A3138, 14));
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(dp(220), dp(72));
        op.rightMargin = dp(16);
        bar.addView(open, op);
        button = action("", 24, v -> onButton());
        bar.addView(button, new LinearLayout.LayoutParams(dp(220), dp(72)));
        root.addView(bar);

        LinearLayout top = row(root, 3);
        cadence = tile(top, "Cadence", "rpm", 150);
        resistance = tile(top, "Resistance", "", 150);
        resistanceMax = (TextView) ((LinearLayout) resistance.getParent()).getChildAt(2);
        power = tile(top, "Power (estimated)", "watts", 150);
        LinearLayout bottom = row(root, 2);
        time = tile(bottom, "Time", "", 52);
        distance = tile(bottom, "Distance (est.)", "km", 52);
        speed = tile(bottom, "Speed (est.)", "km/h", 52);
        calories = tile(bottom, "Calories (est.)", "kcal", 52);
        revs = tile(bottom, "Pedal turns", "", 52);
        return root;
    }

    private LinearLayout row(LinearLayout root, float weight) {
        LinearLayout r = new LinearLayout(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, weight);
        p.topMargin = dp(16);
        root.addView(r, p);
        return r;
    }

    private TextView tile(LinearLayout row, String label, String unit, int size) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(TILE, 18));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        if (row.getChildCount() > 0) p.leftMargin = dp(16);
        row.addView(t, p);
        TextView l = text(22, DIM, false), v = text(size, TEXT, true), u = text(22, DIM, false);
        l.setText(label);
        u.setText(unit);
        v.setIncludeFontPadding(false);
        for (TextView x : new TextView[] {l, v, u}) {
            x.setGravity(Gravity.CENTER);
            t.addView(x, new LinearLayout.LayoutParams(-1, -2));
        }
        return v;
    }

    private TextView text(int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setFontFeatureSettings("tnum");
        return t;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    // --- Demo: adb shell am start -n ca.gomagen.ride/.MainActivity --ez demo true ---

    private void startDemo() {
        ride.start();
        ride.confirmStart();
        ride.onFrame(Protocol.frame(Protocol.RESISTANCE, 18));
        main.post(new Runnable() {
            int s = 3700, r = 5180;
            @Override public void run() {
                int rpm = 100 + s % 9;
                onFrame(Protocol.frame(Protocol.STATS, s >> 8, s & 255, 0, 0, r >> 8, r & 255, 0, rpm, 0));
                s++;
                r += 2;
                main.postDelayed(this, 1000);
            }
        });
    }
}

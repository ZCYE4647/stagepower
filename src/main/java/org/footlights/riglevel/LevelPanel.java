package org.footlights.riglevel;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.fragment.app.Fragment;
import java.util.Date;
import java.util.Locale;

/** Live two-axis measurements relative to a locally saved reference plane. */
public final class LevelPanel extends Fragment {
    private static final String TAG = "FootlightsLevel";
    private static final int BACKGROUND = 0xff15212a;
    private static final int CARD = 0xff20323c;
    private static final int TEXT = 0xfff1f5ef;
    private static final int MUTED = 0xffbed0d4;
    private static final int ACCENT = 0xff63ddba;
    private static final int ALERT = 0xffffc981;
    private static final String TOLERANCE_KEY = "toleranceDegrees";
    private static final float[] QUICK_TOLERANCES = {1f, 3f, 5f, 10f};
    private static final float[] TOLERANCES = {0.25f, 0.5f, 1f, 3f, 5f, 10f};

    private SensorManager sensorManager;
    private Reading reading;
    private Sample heldReading;
    private boolean registered;

    static LevelPanel forRetake(String fixture, String production, String zone) {
        Bundle args = new Bundle();
        args.putString("fixture", fixture);
        args.putString("production", production);
        args.putString("zone", zone);
        LevelPanel panel = new LevelPanel();
        panel.setArguments(args);
        return panel;
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        heldReading = Sample.restore(state);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        Context context = requireContext();
        SharedPreferences prefs = context.getSharedPreferences("reference-plane", Context.MODE_PRIVATE);
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setFillViewport(true);
        scroll.setKeepScreenOn(prefs.getBoolean("keepAwake", false));

        LinearLayout board = column(context);
        board.setPadding(dp(context, 20), dp(context, 16), dp(context, 20), dp(context, 32));
        scroll.addView(board);
        Bundle retake = getArguments();
        label(board, retake == null ? "Rig level" : "Remeasure " + retake.getString("fixture"), 30, TEXT)
                .setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label(board, "Lay the phone face up with its top edge on the reference line.", 15, MUTED);

        LinearLayout instrument = column(context);
        instrument.setBackground(round(CARD, dp(context, 16)));
        instrument.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 10));
        LinearLayout.LayoutParams instrumentParams = new LinearLayout.LayoutParams(-1, -2);
        instrumentParams.setMargins(0, dp(context, 9), 0, dp(context, 10));
        board.addView(instrument, instrumentParams);

        TextView quality = label(instrument, "Waiting for gravity…", 14, MUTED);
        quality.setGravity(Gravity.CENTER);
        LinearLayout readout = new LinearLayout(context);
        readout.setGravity(Gravity.CENTER_VERTICAL);
        instrument.addView(readout);
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int gaugeHeight = dp(context, landscape ? 102 : 139);
        LevelGauge gauge = new LevelGauge(context);
        readout.addView(gauge, new LinearLayout.LayoutParams(0, gaugeHeight, 2f));
        LinearLayout values = column(context);
        readout.addView(values, new LinearLayout.LayoutParams(0, -2, 3f));
        int readoutSize = getResources().getConfiguration().screenWidthDp < 360 ? 17 : 19;
        TextView tilt = label(values, "Pitch  —\nRoll   —", readoutSize, TEXT);
        tilt.setTypeface(Typeface.MONOSPACE);
        TextView verdict = label(values, "", 15, ACCENT);
        TextView reference = label(instrument, "", 13, MUTED);
        reference.setGravity(Gravity.CENTER);

        LinearLayout mainControls = row(board);
        Button zero = button(mainControls, "Use this angle as zero", true, true);
        Button hold = button(mainControls, "Hold reading", false, true);
        LinearLayout tools = row(board);
        Button tolerance = button(tools, "", false, true);
        Button flat = button(tools, "Restore level reference", false, true);
        LinearLayout destinations = row(board);
        Button record = button(destinations, retake == null ? "Open fixture marks" : "Use new reading", true, true);
        record.setOnClickListener(view -> openMarks());
        if (retake == null) {
            button(destinations, "Convert captured tilt", false, true).setOnClickListener(view -> openConverter());
        } else {
            button(destinations, "Cancel retake", false, true).setOnClickListener(view ->
                    getParentFragmentManager().popBackStack());
        }
        LinearLayout preferences = row(board);
        Button smoothing = button(preferences, "", false, true);
        Button options = button(preferences, "Level options", false, true);
        label(board, "Pitch follows the long edge. Roll follows the short edge. Keep the same phone orientation at each fixture.", 13, MUTED);

        Reading next = new Reading(prefs, quality, tilt, verdict, reference, gauge, zero, hold,
                tolerance, smoothing, retake == null ? null : record, heldReading);
        reading = next;
        zero.setOnClickListener(view -> next.zero());
        hold.setOnClickListener(view -> next.toggleHold());
        flat.setOnClickListener(view -> next.restorePlane());
        tolerance.setOnClickListener(view -> next.cycleTolerance());
        smoothing.setOnClickListener(view -> next.toggleSmoothing());
        options.setOnClickListener(view -> next.showOptions(context, scroll));

        sensorManager = (SensorManager) context.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        reading.startSampling();
        Sensor gravity = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        registered = gravity != null && sensorManager.registerListener(reading, gravity, SensorManager.SENSOR_DELAY_UI);
        if (registered) {
            Log.i(TAG, "Started accelerometer");
        } else {
            reading.setUnavailable();
        }
    }

    @Override
    public void onPause() {
        reading.stopSampling();
        if (registered) {
            sensorManager.unregisterListener(reading);
            registered = false;
            Log.i(TAG, "Stopped accelerometer");
        }
        super.onPause();
    }

    @Override
    public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        Sample held = reading == null ? heldReading : reading.pinned;
        if (held != null) held.save(out);
    }

    @Override
    public void onDestroyView() {
        heldReading = reading.pinned;
        reading = null;
        sensorManager = null;
        super.onDestroyView();
    }

    private void openMarks() {
        Sample sample = reading.capture();
        Bundle retake = getArguments();
        if (retake != null) {
            if (sample != null) {
                RigActivity.open(this, MarkBook.forRetake(retake.getString("fixture"), retake.getString("production"),
                        retake.getString("zone"), sample.pitch, sample.roll, sample.tolerance, sample.time), "retake-capture");
            }
            return;
        }
        MarkBook book = sample == null ? MarkBook.forReading("No sample yet")
                : MarkBook.forReading(sample.pitch, sample.roll, sample.tolerance, sample.time);
        RigActivity.open(this, book, "marks");
    }

    private void openConverter() {
        Sample sample = reading.capture();
        FieldTools fieldTools = sample == null ? new FieldTools() : FieldTools.forReading(sample.pitch, sample.roll);
        RigActivity.open(this, fieldTools, "tools");
    }

    private static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private static LinearLayout row(LinearLayout board) {
        LinearLayout row = new LinearLayout(board.getContext());
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        board.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private static TextView label(LinearLayout panel, String text, int size, int color) {
        TextView label = new TextView(panel.getContext());
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setPadding(0, dp(panel.getContext(), 2), 0, dp(panel.getContext(), 5));
        panel.addView(label, new LinearLayout.LayoutParams(-1, -2));
        return label;
    }

    private static Button button(LinearLayout panel, String name, boolean primary, boolean half) {
        Context context = panel.getContext();
        Button control = new Button(context);
        control.setText(name);
        control.setAllCaps(false);
        control.setTextSize(14);
        control.setTextColor(new ColorStateList(new int[][] { new int[] {-android.R.attr.state_enabled}, new int[0] },
                new int[] { 0xff829599, primary ? 0xff122823 : TEXT }));
        control.setMinHeight(dp(context, 48));
        control.setMinimumHeight(dp(context, 48));
        control.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));
        int radius = dp(context, 11);
        control.setBackground(new RippleDrawable(ColorStateList.valueOf(0x387ce8c8),
                round(primary ? ACCENT : CARD, radius), round(0xffffffff, radius)));
        LinearLayout.LayoutParams layout = half ? new LinearLayout.LayoutParams(0, -2, 1f)
                : new LinearLayout.LayoutParams(-1, -2);
        layout.setMargins(half && panel.getChildCount() > 0 ? dp(context, 7) : 0,
                0, 0, dp(context, 7));
        panel.addView(control, layout);
        return control;
    }

    private static GradientDrawable round(int color, float radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(radius);
        return result;
    }

    private static int dp(Context context, int amount) {
        return Math.round(amount * context.getResources().getDisplayMetrics().density);
    }

    private static String toleranceLabel(float amount) {
        return (amount == (int) amount ? Integer.toString((int) amount) : Float.toString(amount)) + "°";
    }

    private static final class Sample {
        final float pitch;
        final float roll;
        final float tolerance;
        final long time;

        Sample(float pitch, float roll, float tolerance, long time) {
            this.pitch = pitch;
            this.roll = roll;
            this.tolerance = tolerance;
            this.time = time;
        }

        void save(Bundle state) {
            state.putFloat("level.pinnedPitch", pitch);
            state.putFloat("level.pinnedRoll", roll);
            state.putFloat("level.pinnedToleranceDegrees", tolerance);
            state.putLong("level.pinnedTime", time);
        }

        static Sample restore(Bundle state) {
            if (state == null || !state.containsKey("level.pinnedTime")) return null;
            return new Sample(state.getFloat("level.pinnedPitch"), state.getFloat("level.pinnedRoll"),
                    state.getFloat("level.pinnedToleranceDegrees", state.getInt("level.pinnedTolerance", 3)),
                    state.getLong("level.pinnedTime"));
        }
    }

    private static final class Reading implements SensorEventListener {
        private static final long FRAME_INTERVAL = 100_000_000L;
        private static final long STABLE_INTERVAL = 550_000_000L;

        private final SharedPreferences prefs;
        private final TextView quality;
        private final TextView tilt;
        private final TextView verdict;
        private final TextView reference;
        private final LevelGauge gauge;
        private final Button zero;
        private final Button hold;
        private final Button toleranceButton;
        private final Button smoothButton;
        private final Button retakeButton;
        private float tolerance;
        private float pitch;
        private float roll;
        private float zeroPitch;
        private float zeroRoll;
        private float previousRawPitch;
        private float previousRawRoll;
        private float windowPitch;
        private float windowRoll;
        private boolean calibrated;
        private boolean smooth;
        private boolean hasEstimate;
        private boolean usable;
        private boolean stationary;
        private boolean accelerometerUnavailable;
        private boolean listening;
        private long stableSince;
        private long lastFrame;
        private long measuredAt;
        private Sample pinned;
        private String sensorStatus = "Waiting for gravity…";

        Reading(SharedPreferences prefs, TextView quality, TextView tilt, TextView verdict,
                TextView reference, LevelGauge gauge, Button zero, Button hold, Button toleranceButton,
                Button smoothButton, Button retakeButton, Sample pinned) {
            this.prefs = prefs;
            this.quality = quality;
            this.tilt = tilt;
            this.verdict = verdict;
            this.reference = reference;
            this.gauge = gauge;
            this.zero = zero;
            this.hold = hold;
            this.toleranceButton = toleranceButton;
            this.smoothButton = smoothButton;
            this.retakeButton = retakeButton;
            this.pinned = pinned;
            float remembered = prefs.getFloat(TOLERANCE_KEY, prefs.getInt("margin", 3));
            tolerance = 3f;
            for (float candidate : TOLERANCES) {
                if (candidate == remembered) tolerance = candidate;
            }
            zeroPitch = prefs.getFloat("pitch", 0);
            zeroRoll = prefs.getFloat("roll", 0);
            calibrated = prefs.getBoolean("calibrated", zeroPitch != 0 || zeroRoll != 0);
            smooth = prefs.getBoolean("smooth", true);
            refreshControls();
            render();
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            if (!listening) return;
            long elapsed = event.timestamp - lastFrame;
            if (elapsed < FRAME_INTERVAL) return;
            lastFrame = event.timestamp;
            float x = event.values[0];
            float y = event.values[1];
            float z = event.values[2];
            float magnitude = (float) Math.sqrt(x * x + y * y + z * z);
            boolean nearGravity = magnitude >= SensorManager.GRAVITY_EARTH - 1.8f
                    && magnitude <= SensorManager.GRAVITY_EARTH + 1.8f;
            if (!nearGravity || z < 0.5f) {
                usable = false;
                hasEstimate = false;
                stationary = false;
                stableSince = 0;
                sensorStatus = z < 0.5f ? "Place the phone face up" : "Hold the phone steady";
                render();
                return;
            }

            float rawPitch = (float) Math.toDegrees(Math.atan2(-y, Math.hypot(x, z)));
            float rawRoll = (float) Math.toDegrees(Math.atan2(x, Math.hypot(y, z)));
            boolean shifted = Math.abs(rawPitch - previousRawPitch) > 0.5f
                    || Math.abs(rawRoll - previousRawRoll) > 0.5f;
            previousRawPitch = rawPitch;
            previousRawRoll = rawRoll;
            float allowedMotion = Math.min(0.5f, tolerance * 0.7f);
            if (stableSince == 0 || elapsed > FRAME_INTERVAL * 4
                    || Math.hypot(rawPitch - windowPitch, rawRoll - windowRoll) > allowedMotion) {
                stableSince = event.timestamp;
                windowPitch = rawPitch;
                windowRoll = rawRoll;
            }
            float alpha = smooth && hasEstimate && !shifted
                    ? (float) (1d - Math.exp(-elapsed / 180_000_000d)) : 1f;
            pitch += (rawPitch - pitch) * alpha;
            roll += (rawRoll - roll) * alpha;
            long dwell = tolerance < 1f ? 850_000_000L : STABLE_INTERVAL;
            float allowedLag = Math.min(0.25f, tolerance * 0.35f);
            stationary = event.timestamp - stableSince >= dwell
                    && Math.hypot(rawPitch - pitch, rawRoll - roll) <= allowedLag;
            hasEstimate = true;
            usable = true;
            measuredAt = System.currentTimeMillis();
            sensorStatus = stationary ? "Stable reading" : "Settling";
            render();
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }

        Sample capture() {
            return pinned != null || stationary ? preview() : null;
        }

        private Sample preview() {
            if (pinned != null) return pinned;
            if (!usable) return null;
            return new Sample(pitch - zeroPitch, roll - zeroRoll, tolerance, measuredAt);
        }

        void startSampling() {
            listening = true;
            accelerometerUnavailable = false;
            hasEstimate = false;
            usable = false;
            stationary = false;
            stableSince = 0;
            lastFrame = 0;
            sensorStatus = "Waiting for gravity…";
            render();
        }

        void stopSampling() {
            listening = false;
        }

        void setUnavailable() {
            listening = false;
            accelerometerUnavailable = true;
            sensorStatus = "Sensor unavailable";
            render();
        }

        void zero() {
            if (!stationary || pinned != null) return;
            saveReference(pitch, roll, true);
        }

        void restorePlane() {
            saveReference(0, 0, false);
        }

        private void saveReference(float pitch, float roll, boolean custom) {
            zeroPitch = pitch;
            zeroRoll = roll;
            calibrated = custom;
            prefs.edit().putFloat("pitch", pitch).putFloat("roll", roll).putBoolean("calibrated", custom).apply();
            refreshControls();
            render();
        }

        void toggleHold() {
            pinned = pinned == null ? capture() : null;
            refreshControls();
            render();
        }

        void cycleTolerance() {
            int index = 0;
            while (index < QUICK_TOLERANCES.length && QUICK_TOLERANCES[index] <= tolerance) index++;
            setTolerance(QUICK_TOLERANCES[index % QUICK_TOLERANCES.length]);
        }

        private void setTolerance(float amount) {
            if (amount < tolerance) {
                stableSince = 0;
                stationary = false;
                if (usable) sensorStatus = "Settling";
            }
            tolerance = amount;
            prefs.edit().putFloat(TOLERANCE_KEY, amount).apply();
            refreshControls();
            render();
        }

        void toggleSmoothing() {
            smooth = !smooth;
            prefs.edit().putBoolean("smooth", smooth).apply();
            refreshControls();
        }

        void showOptions(Context context, ScrollView scroll) {
            new AlertDialog.Builder(context).setTitle("Level options")
                    .setItems(new String[] { "Choose tolerance", scroll.getKeepScreenOn()
                            ? "Allow screen timeout" : "Keep screen awake" }, (dialog, option) -> {
                        if (option == 0) chooseTolerance(context);
                        else {
                            boolean keepAwake = !scroll.getKeepScreenOn();
                            scroll.setKeepScreenOn(keepAwake);
                            prefs.edit().putBoolean("keepAwake", keepAwake).apply();
                        }
                    })
                    .setNegativeButton("Close", null).show();
        }

        private void chooseTolerance(Context context) {
            String[] labels = new String[TOLERANCES.length];
            int selected = -1;
            for (int i = 0; i < TOLERANCES.length; i++) {
                labels[i] = "±" + toleranceLabel(TOLERANCES[i]);
                if (tolerance == TOLERANCES[i]) selected = i;
            }
            new AlertDialog.Builder(context).setTitle("Tolerance per axis")
                    .setSingleChoiceItems(labels, selected, (dialog, item) -> {
                        setTolerance(TOLERANCES[item]);
                        dialog.dismiss();
                    })
                    .setNegativeButton("Cancel", null).show();
        }

        private void refreshControls() {
            String referenceText = calibrated ? "Reference · calibrated plane" : "Reference · gravity";
            if (pinned != null) {
                String time = android.text.format.DateFormat.getTimeFormat(reference.getContext()).format(new Date(pinned.time));
                referenceText = "Held at " + time + " · ±" + toleranceLabel(pinned.tolerance);
            }
            setText(reference, referenceText);
            setText(toleranceButton, "Tolerance  ±" + toleranceLabel(tolerance));
            setText(smoothButton, smooth ? "Smooth on" : "Smooth off");
            setText(hold, pinned == null ? "Hold reading" : "Resume live");
        }

        private void render() {
            setText(quality, pinned == null ? sensorStatus : "Held reading");
            zero.setEnabled(stationary && pinned == null);
            hold.setEnabled(stationary || pinned != null);
            if (retakeButton != null) retakeButton.setEnabled(stationary || pinned != null);
            Sample sample = preview();
            if (sample == null) {
                setText(tilt, "Pitch  —\nRoll   —");
                setText(verdict, accelerometerUnavailable ? "An accelerometer is required" : "No usable measurement");
                verdict.setTextColor(MUTED);
                gauge.clear();
                return;
            }
            boolean precision = sample.tolerance < 1f;
            float minimumDisplay = precision ? 0.005f : 0.05f;
            float pitch = Math.abs(sample.pitch) < minimumDisplay ? 0 : sample.pitch;
            float roll = Math.abs(sample.roll) < minimumDisplay ? 0 : sample.roll;
            String format = precision ? "Pitch  %+.2f°\nRoll   %+.2f°" : "Pitch  %+.1f°\nRoll   %+.1f°";
            setText(tilt, String.format(Locale.US, format, pitch, roll));
            boolean confirmed = pinned != null || stationary;
            boolean aligned = Math.abs(sample.pitch) <= sample.tolerance && Math.abs(sample.roll) <= sample.tolerance;
            setText(verdict, confirmed ? (aligned ? "Within tolerance" : "Adjust the platform") : "Live preview");
            verdict.setTextColor(confirmed ? (aligned ? ACCENT : ALERT) : MUTED);
            gauge.update(pitch, roll, sample.tolerance, confirmed, aligned);
        }

        private static void setText(TextView view, String text) {
            if (!text.contentEquals(view.getText())) view.setText(text);
        }
    }
}

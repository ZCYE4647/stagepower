package org.footlights.riglevel;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteException;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import java.io.IOException;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Capture and review fixture readings throughout a load-in. */
public final class MarkBook extends Fragment {
    private static final int BACKGROUND = 0xff15212a;
    private static final int SURFACE = 0xff233540;
    private static final int TEXT = 0xfff2f7f5;
    private static final int SECONDARY = 0xffbfcfd3;
    private static final int ACCENT = 0xff82e7cb;
    private static final int ALERT = 0xffffc68c;
    private static final int SAVE_DOCUMENT = 4107;
    private static final int PAGE_SIZE = 25;
    private static final String[] STATUS = {
            FixtureNotebook.ALL, FixtureNotebook.PASS, FixtureNotebook.ADJUST, FixtureNotebook.UNRATED
    };
    private static final String DRAFTS = "fixture-notebook-drafts";

    private FixtureNotebook.Reading reading;
    private boolean history;
    private boolean manualCapture;
    private String fixture = "";
    private String production = "";
    private String zone = "";
    private String note = "";
    private String search = "";
    private int filter;
    private int limit = PAGE_SIZE;

    static MarkBook forReading(String measurement) {
        Bundle args = new Bundle();
        args.putString("angles", measurement);
        return from(args);
    }

    static MarkBook forReading(float pitch, float roll, float tolerance, long measuredAt) {
        return from(sampleArgs(pitch, roll, tolerance, measuredAt));
    }

    static MarkBook forRetake(String fixture, String production, String zone,
            float pitch, float roll, float tolerance, long measuredAt) {
        return retakeFrom(sampleArgs(pitch, roll, tolerance, measuredAt), fixture, production, zone);
    }

    private static MarkBook retakeFrom(Bundle args, String fixture, String production, String zone) {
        args.putString("retake-fixture", fixture);
        args.putString("retake-production", production);
        args.putString("retake-zone", zone);
        return from(args);
    }

    private static Bundle sampleArgs(float pitch, float roll, float tolerance, long measuredAt) {
        Bundle args = new Bundle();
        args.putFloat("pitch", pitch);
        args.putFloat("roll", roll);
        args.putFloat("precision-tolerance", tolerance);
        args.putLong("measured-at", measuredAt);
        return args;
    }

    private static MarkBook from(Bundle args) {
        MarkBook book = new MarkBook();
        book.setArguments(args);
        return book;
    }

    @Override public void onAttach(Context context) {
        super.onAttach(context);
        setRetainInstance(true);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Bundle args = getArguments();
        if (args != null && args.containsKey("pitch")) {
            reading = new FixtureNotebook.Reading(args.getFloat("pitch"), args.getFloat("roll"),
                    args.getFloat("precision-tolerance", args.getInt("tolerance", 3)), args.getLong("measured-at"));
        } else if (args != null) {
            FixtureNotebook.Reading fallback = new FixtureNotebook.Reading(
                    args.getString("angles", "No sample yet"), 0);
            if (fallback.pitch != null && fallback.roll != null) reading = fallback;
        }
        SharedPreferences drafts = requireContext().getSharedPreferences(DRAFTS, Context.MODE_PRIVATE);
        production = drafts.getString("production", "");
        zone = drafts.getString("zone", "");
        history = reading == null;
        manualCapture = reading == null;
        if (state != null) {
            history = state.getBoolean("history", history);
            manualCapture = state.getBoolean("manual-capture", manualCapture);
            fixture = state.getString("fixture", "");
            production = state.getString("production", production);
            zone = state.getString("zone", zone);
            note = state.getString("note", "");
            search = state.getString("search", "");
            filter = state.getInt("filter");
            limit = state.getInt("limit", PAGE_SIZE);
        }
    }

    @Override public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        Context context = requireContext();
        Bundle args = getArguments();
        if (args != null && args.containsKey("retake-fixture")) return retakeForm(context, args);
        FixtureNotebook store = new FixtureNotebook(context);
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        LinearLayout page = column(context);
        int margin = dp(context, 18);
        page.setPadding(margin, margin, margin, dp(context, 28));
        page.setFocusableInTouchMode(true);
        scroll.addView(page);

        page.addView(label(context, "Fixture marks", 29, TEXT, true));
        LinearLayout tabs = horizontal(context);
        Button captureTab = button(context, "Capture");
        Button historyTab = button(context, "History");
        addHalf(tabs, captureTab);
        addHalf(tabs, historyTab);
        page.addView(tabs);

        LinearLayout capture = column(context);
        page.addView(capture);
        LinearLayout summary = card(context);
        TextView heading = label(context, "", 21, TEXT, true);
        TextView readingDetails = label(context, "", 15, SECONDARY, false);
        summary.addView(heading);
        summary.addView(readingDetails);
        Button source = button(context, "");
        if (reading != null) summary.addView(source);
        capture.addView(summary);

        EditText manualPitch = angleField(context, "Pitch (degrees)", "");
        EditText manualRoll = angleField(context, "Roll (degrees)", "");
        SharedPreferences levels = context.getSharedPreferences("reference-plane", Context.MODE_PRIVATE);
        float currentTolerance = levels.getFloat("toleranceDegrees", levels.getInt("margin", 3));
        EditText manualTolerance = angleField(context, "Tolerance (degrees)", FixtureNotebook.number(currentTolerance));
        manualPitch.setId(R.id.mark_pitch);
        manualRoll.setId(R.id.mark_roll);
        manualTolerance.setId(R.id.mark_tolerance);
        LinearLayout manualInputs = column(context);
        LinearLayout angles = horizontal(context);
        addHalf(angles, manualPitch);
        addHalf(angles, manualRoll);
        manualInputs.addView(angles);
        manualInputs.addView(manualTolerance);
        capture.addView(manualInputs);
        Runnable showSource = () -> {
            boolean external = manualCapture || reading == null;
            manualInputs.setVisibility(external ? View.VISIBLE : View.GONE);
            heading.setText(external ? "External level" : reading.summary);
            readingDetails.setText(external ? "Record a measurement from another inclinometer." : readingStatus(reading));
            readingDetails.setTextColor(external ? SECONDARY : statusColor(reading));
            source.setText(external ? "Use phone reading" : "Use external level");
        };
        showSource.run();
        source.setOnClickListener(view -> {
            manualCapture = !manualCapture;
            showSource.run();
        });
        EditText fixtureInput = field(context, "Position name", fixture, 80, false);
        EditText productionInput = field(context, "Show or production", production, 80, false);
        EditText zoneInput = field(context, "Stage zone", zone, 80, false);
        EditText noteInput = field(context, "Measurement notes", note, 500, true);
        fixtureInput.setId(R.id.mark_fixture);
        productionInput.setId(R.id.mark_production);
        zoneInput.setId(R.id.mark_zone);
        noteInput.setId(R.id.mark_note);
        capture.addView(fixtureInput);
        capture.addView(productionInput);
        capture.addView(zoneEntry(context, zoneInput));
        capture.addView(noteInput);
        Button save = button(context, "Save fixture mark");
        capture.addView(save);

        LinearLayout log = column(context);
        page.addView(log);
        EditText query = field(context, "Search fixtures, shows, zones or notes", search, 140, false);
        query.setId(R.id.mark_query);
        log.addView(query);
        Button status = button(context, "Status: " + STATUS[filter]);
        Button export = button(context, "Export CSV");
        LinearLayout filterBar = horizontal(context);
        addHalf(filterBar, status);
        addHalf(filterBar, export);
        log.addView(filterBar);
        LinearLayout results = column(context);
        log.addView(results);

        Runnable refresh = () -> showResults(results, store);
        Runnable openHistory = () -> {
            history = true;
            capture.setVisibility(View.GONE);
            log.setVisibility(View.VISIBLE);
            styleButton(captureTab, false);
            styleButton(historyTab, true);
            refresh.run();
        };
        Runnable openCapture = () -> {
            history = false;
            capture.setVisibility(View.VISIBLE);
            log.setVisibility(View.GONE);
            styleButton(captureTab, true);
            styleButton(historyTab, false);
        };

        watch(fixtureInput, value -> fixture = value);
        watch(productionInput, value -> production = value);
        watch(zoneInput, value -> zone = value);
        watch(noteInput, value -> note = value);
        watch(query, value -> {
            search = value;
            limit = PAGE_SIZE;
            refresh.run();
        });
        status.setOnClickListener(view -> {
            filter = (filter + 1) % STATUS.length;
            limit = PAGE_SIZE;
            status.setText("Status: " + STATUS[filter]);
            refresh.run();
        });
        export.setOnClickListener(view -> selectDocument());
        captureTab.setOnClickListener(view -> openCapture.run());
        historyTab.setOnClickListener(view -> openHistory.run());
        save.setOnClickListener(view -> {
            String name = fixture.trim();
            if (name.isEmpty()) {
                fixtureInput.setError("Enter a position name");
                fixtureInput.requestFocus();
                return;
            }
            FixtureNotebook.Reading entry = manualCapture || reading == null
                    ? manualReading(manualPitch, manualRoll, manualTolerance) : reading;
            if (entry == null) return;
            try {
                store.save(name, production.trim(), zone.trim(), note.trim(), entry);
                context.getSharedPreferences(DRAFTS, Context.MODE_PRIVATE).edit()
                        .putString("production", production.trim()).putString("zone", zone.trim()).apply();
            } catch (SQLiteException ex) {
                toast(context, "Could not save the fixture mark.");
                return;
            }
            fixtureInput.setText("");
            noteInput.setText("");
            manualPitch.setText("");
            manualRoll.setText("");
            query.setText("");
            filter = 0;
            status.setText("Status: " + STATUS[filter]);
            limit = PAGE_SIZE;
            InputMethodManager keyboard = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            keyboard.hideSoftInputFromWindow(fixtureInput.getWindowToken(), 0);
            page.requestFocus();
            openHistory.run();
            scroll.smoothScrollTo(0, 0);
            toast(context, "Saved " + name);
        });

        Button setup = button(context, "Review measurement setup");
        setup.setOnClickListener(view -> RigActivity.open(this, new SetupCheck(), "setup"));
        page.addView(setup);
        Button back = button(context, "Back to level");
        back.setOnClickListener(view -> getParentFragmentManager().popBackStack());
        page.addView(back);
        if (history) openHistory.run();
        else openCapture.run();
        page.requestFocus();
        return scroll;
    }

    private interface ReadEntry {
        FixtureNotebook.Reading get();
    }

    private View retakeForm(Context context, Bundle args) {
        String name = args.getString("retake-fixture");
        String show = args.getString("retake-production");
        String location = args.getString("retake-zone");
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        LinearLayout page = column(context);
        int margin = dp(context, 18);
        page.setPadding(margin, margin, margin, margin);
        page.setFocusableInTouchMode(true);
        scroll.addView(page);
        page.addView(label(context, "Remeasure fixture", 27, TEXT, true));
        LinearLayout identity = card(context);
        identity.addView(label(context, name, 21, TEXT, true));
        if (!show.isEmpty()) identity.addView(label(context, "Show · " + show, 15, SECONDARY, false));
        if (!location.isEmpty()) identity.addView(label(context, "Zone · " + location, 15, SECONDARY, false));
        page.addView(identity);

        boolean phone = args.containsKey("pitch");
        ReadEntry capture;
        if (phone) {
            page.addView(label(context, "Phone reading", 18, TEXT, true));
            page.addView(label(context, reading.summary, 19, TEXT, false));
            page.addView(label(context, readingStatus(reading) + "  ·  " + localDate(reading.measuredAt),
                    15, statusColor(reading), false));
            capture = () -> reading;
        } else {
            page.addView(label(context, "New external reading", 18, TEXT, true));
            SharedPreferences levels = context.getSharedPreferences("reference-plane", Context.MODE_PRIVATE);
            float marginDegrees = args.getFloat("previous-tolerance",
                    levels.getFloat("toleranceDegrees", levels.getInt("margin", 3)));
            EditText pitch = angleField(context, "Pitch (degrees)", "");
            EditText roll = angleField(context, "Roll (degrees)", "");
            EditText tolerance = angleField(context, "Tolerance (degrees)", FixtureNotebook.number(marginDegrees));
            pitch.setId(R.id.mark_pitch);
            roll.setId(R.id.mark_roll);
            tolerance.setId(R.id.mark_tolerance);
            page.addView(pitch);
            page.addView(roll);
            page.addView(tolerance);
            capture = () -> manualReading(pitch, roll, tolerance);
        }
        EditText remarks = field(context, "Measurement notes", "", 500, true);
        remarks.setId(R.id.mark_note);
        page.addView(remarks);
        Button save = button(context, "Save new reading");
        save.setOnClickListener(view -> {
            FixtureNotebook.Reading entry = capture.get();
            if (entry == null) return;
            try {
                new FixtureNotebook(context).save(name, show, location, remarks.getText().toString().trim(), entry);
            } catch (SQLiteException ex) {
                toast(context, "Could not save the new reading.");
                return;
            }
            save.setEnabled(false);
            toast(context, "Saved new reading for " + name);
            FragmentManager manager = getParentFragmentManager();
            if (phone) manager.popBackStack("level-retake", FragmentManager.POP_BACK_STACK_INCLUSIVE);
            else manager.popBackStack();
        });
        page.addView(save);
        Button cancel = button(context, "Cancel");
        cancel.setOnClickListener(view -> getParentFragmentManager().popBackStack());
        page.addView(cancel);
        page.requestFocus();
        return scroll;
    }

    private void showResults(LinearLayout results, FixtureNotebook store) {
        Context context = results.getContext();
        results.removeAllViews();
        List<FixtureNotebook.Mark> rows;
        try {
            rows = store.find(search.trim(), STATUS[filter], limit + 1);
        } catch (SQLiteException ex) {
            results.addView(label(context, "Could not open saved fixture marks.", 16, ALERT, false));
            return;
        }
        if (rows.isEmpty()) {
            String empty = search.trim().isEmpty() && filter == 0 ? "No marks recorded" : "No matching marks";
            results.addView(label(context, empty, 16, SECONDARY, false));
        }
        for (FixtureNotebook.Mark mark : rows.subList(0, Math.min(limit, rows.size()))) {
            LinearLayout row = card(context);
            row.addView(label(context, mark.fixture, 19, TEXT, true));
            String location = mark.production;
            if (!mark.zone.isEmpty()) location = location.isEmpty() ? mark.zone : location + "  ·  " + mark.zone;
            if (!location.isEmpty()) row.addView(label(context, location, 15, SECONDARY, false));
            row.addView(label(context, mark.reading.summary, 17, TEXT, false));
            row.addView(label(context, readingStatus(mark.reading), 14, statusColor(mark.reading), false));
            String provenance = mark.reading.origin;
            if (mark.reading.measuredAt > 0) provenance += "  ·  " + localDate(mark.reading.measuredAt);
            row.addView(label(context, provenance, 14, SECONDARY, false));
            Button details = button(context, "Details");
            details.setContentDescription("Details for " + mark.fixture);
            details.setOnClickListener(view -> openDetail(context, store, mark, () -> showResults(results, store)));
            row.addView(details);
            results.addView(row);
        }
        if (rows.size() > limit) {
            Button more = button(context, "Show older marks");
            more.setOnClickListener(view -> {
                limit += PAGE_SIZE;
                showResults(results, store);
            });
            results.addView(more);
        }
    }

    private void openDetail(Context context, FixtureNotebook store, FixtureNotebook.Mark mark, Runnable refresh) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout body = column(context);
        int inset = dp(context, 18);
        body.setPadding(inset, inset, inset, 0);
        scroll.addView(body);
        body.addView(label(context, mark.reading.summary, 18, TEXT, true));
        body.addView(label(context, readingStatus(mark.reading), 14, statusColor(mark.reading), false));
        String provenance = mark.reading.origin;
        if (mark.reading.measuredAt > 0) provenance += "  ·  " + localDate(mark.reading.measuredAt);
        body.addView(label(context, provenance, 14, SECONDARY, false));
        Button remeasure = button(context, "Remeasure fixture");
        body.addView(remeasure);
        Button compare = button(context, "Compare previous reading");
        compare.setOnClickListener(view -> comparePrevious(context, store, mark));
        body.addView(compare);
        EditText title = field(context, "Position name", mark.fixture, 80, false);
        EditText show = field(context, "Show or production", mark.production, 80, false);
        EditText position = field(context, "Stage zone", mark.zone, 80, false);
        EditText remarks = field(context, "Measurement notes", mark.note, 500, true);
        body.addView(title);
        body.addView(show);
        body.addView(zoneEntry(context, position));
        body.addView(remarks);
        AlertDialog dialog = new AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Mark details")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Delete mark", (d, which) -> confirmDelete(context, store, mark, refresh))
                .setPositiveButton("Save changes", null)
                .create();
        dialog.show();
        remeasure.setOnClickListener(view -> showRetakeOptions(this, mark, dialog::dismiss));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = title.getText().toString().trim();
            if (name.isEmpty()) {
                title.setError("Enter a position name");
                return;
            }
            try {
                boolean updated = store.update(mark.id, name, show.getText().toString().trim(),
                        position.getText().toString().trim(), remarks.getText().toString().trim());
                toast(context, updated ? "Mark updated" : "This mark was removed");
                dialog.dismiss();
                refresh.run();
            } catch (SQLiteException ex) {
                toast(context, "Could not update the fixture mark.");
            }
        });
    }

    static void showRetakeOptions(Fragment from, FixtureNotebook.Mark mark) {
        showRetakeOptions(from, mark, null);
    }

    private static void showRetakeOptions(Fragment from, FixtureNotebook.Mark mark, Runnable onStart) {
        new AlertDialog.Builder(from.requireContext(), android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Remeasure " + mark.fixture)
                .setItems(new String[] {"Use phone level", "Enter external reading"}, (choice, index) -> {
                    if (onStart != null) onStart.run();
                    if (index == 0) {
                        RigActivity.open(from, LevelPanel.forRetake(mark.fixture, mark.production, mark.zone), "level-retake");
                    } else {
                        Bundle args = new Bundle();
                        if (mark.reading.tolerance != null) args.putFloat("previous-tolerance", mark.reading.tolerance);
                        RigActivity.open(from, retakeFrom(args, mark.fixture, mark.production, mark.zone), "external-retake");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void comparePrevious(Context context, FixtureNotebook store, FixtureNotebook.Mark current) {
        FixtureNotebook.Mark previous;
        try {
            previous = store.previous(current);
        } catch (SQLiteException ex) {
            toast(context, "Could not load the previous reading.");
            return;
        }
        AlertDialog.Builder comparison = new AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Reading comparison")
                .setPositiveButton("Done", null);
        if (previous == null) {
            comparison.setMessage("Save another reading with the same fixture, show and zone to compare changes.")
                    .show();
            return;
        }
        String currentDetails = describeReading("Current", current.reading);
        String previousDetails = describeReading("Previous", previous.reading);
        String changes = describeChanges(current.reading, previous.reading);
        comparison.setMessage(current.fixture + "\n\n" + currentDetails + "\n\n" + previousDetails
                + "\n\n" + changes).show();
    }

    private static String describeReading(String title, FixtureNotebook.Reading reading) {
        String time = reading.measuredAt > 0 ? localDate(reading.measuredAt) : "Date unavailable";
        return title + " · " + time + "\n" + reading.summary + "\n" + readingStatus(reading) + "\n" + reading.origin;
    }

    private static String describeChanges(FixtureNotebook.Reading current, FixtureNotebook.Reading previous) {
        if (current.pitch == null || current.roll == null || previous.pitch == null || previous.roll == null) {
            return "Angle changes require pitch and roll in both records.";
        }
        return String.format(Locale.US, "Pitch change %+.2f°\nRoll change %+.2f°",
                current.pitch - previous.pitch, current.roll - previous.roll);
    }

    private void confirmDelete(Context context, FixtureNotebook store, FixtureNotebook.Mark mark, Runnable refresh) {
        new AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Delete fixture mark?")
                .setMessage(mark.fixture)
                .setNegativeButton("Keep mark", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    try {
                        store.delete(mark.id);
                        refresh.run();
                    } catch (SQLiteException ex) {
                        toast(context, "Could not delete the fixture mark.");
                    }
                }).show();
    }

    private void selectDocument() {
        Intent target = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        target.addCategory(Intent.CATEGORY_OPENABLE);
        target.setType("text/csv");
        target.putExtra(Intent.EXTRA_TITLE, "footlights-fixture-marks.csv");
        try {
            startActivityForResult(target, SAVE_DOCUMENT);
        } catch (ActivityNotFoundException ex) {
            toast(requireContext(), "This device has no document picker.");
        }
    }

    @Override public void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SAVE_DOCUMENT || result != Activity.RESULT_OK || data == null) return;
        Uri destination = data.getData();
        if (destination == null) return;
        Context context = requireContext().getApplicationContext();
        new Thread(() -> writeExport(context, destination), "fixture-csv-export").start();
    }

    private static void writeExport(Context context, Uri destination) {
        String message;
        try {
            int count = new FixtureNotebook(context).export(destination);
            message = "CSV saved with " + count + (count == 1 ? " mark" : " marks");
        } catch (IOException | SecurityException | SQLiteException ex) {
            message = "Could not save CSV to that destination.";
        }
        String result = message;
        new Handler(Looper.getMainLooper()).post(() -> toast(context, result));
    }

    @Override public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("history", history);
        out.putBoolean("manual-capture", manualCapture);
        out.putString("fixture", fixture);
        out.putString("production", production);
        out.putString("zone", zone);
        out.putString("note", note);
        out.putString("search", search);
        out.putInt("filter", filter);
        out.putInt("limit", limit);
    }

    private static String readingStatus(FixtureNotebook.Reading reading) {
        if (reading.tolerance == null) return reading.status;
        return reading.status + "  ·  ±" + FixtureNotebook.number(reading.tolerance) + "°";
    }

    private static int statusColor(FixtureNotebook.Reading reading) {
        if (FixtureNotebook.PASS.equals(reading.status)) return ACCENT;
        if (FixtureNotebook.ADJUST.equals(reading.status)) return ALERT;
        return SECONDARY;
    }

    private static String localDate(long time) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(time));
    }

    private static int dp(Context context, int amount) {
        return Math.round(amount * context.getResources().getDisplayMetrics().density);
    }

    private static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private static LinearLayout horizontal(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        return layout;
    }

    private static void addHalf(LinearLayout row, View child) {
        row.addView(child, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private static GradientDrawable rounded(Context context, int fill) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(context, 10));
        return background;
    }

    private static LinearLayout card(Context context) {
        LinearLayout card = column(context);
        int padding = dp(context, 14);
        card.setPadding(padding, dp(context, 8), padding, dp(context, 8));
        card.setBackground(rounded(context, SURFACE));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, dp(context, 8), 0, dp(context, 6));
        card.setLayoutParams(params);
        return card;
    }

    private static TextView label(Context context, String value, int size, int color, boolean heading) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (heading) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        text.setPadding(0, dp(context, 3), 0, dp(context, 3));
        return text;
    }

    private static EditText field(Context context, String hint, String value, int max, boolean multiline) {
        EditText field = new EditText(context);
        field.setHint(hint);
        if (!multiline) field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        field.setTextColor(TEXT);
        field.setHintTextColor(SECONDARY);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
        field.setText(value);
        field.setTextSize(16);
        field.setGravity(Gravity.TOP | Gravity.START);
        if (multiline) field.setMinLines(2);
        return field;
    }

    private static Button button(Context context, String title) {
        Button button = new Button(context);
        button.setText(title);
        button.setAllCaps(false);
        button.setMinHeight(dp(context, 48));
        button.setTextSize(15);
        styleButton(button, false);
        return button;
    }

    private static void styleButton(Button control, boolean current) {
        control.setTextColor(current ? ACCENT : TEXT);
        control.setSelected(current);
    }

    private interface FieldChange {
        void accept(String value);
    }

    private static LinearLayout zoneEntry(Context context, EditText input) {
        LinearLayout row = horizontal(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        Button pick = button(context, "Choose stage zone");
        pick.setTextSize(13);
        row.addView(pick);
        pick.setOnClickListener(view -> {
            String current = input.getText().toString().trim();
            int selected = -1;
            for (int i = 0; i < StagePlot.ZONES.length; i++) {
                if (StagePlot.ZONES[i].equalsIgnoreCase(current)) selected = i;
            }
            new AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Stage zone")
                    .setSingleChoiceItems(StagePlot.ZONES, selected, (dialog, index) -> {
                        input.setText(StagePlot.ZONES[index]);
                        dialog.dismiss();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        return row;
    }

    private static EditText angleField(Context context, String hint, String value) {
        EditText input = field(context, hint, value, 8, false);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return input;
    }

    private static FixtureNotebook.Reading manualReading(EditText pitch, EditText roll, EditText tolerance) {
        Float pitchValue = parseAngle(pitch);
        Float rollValue = parseAngle(roll);
        if (pitchValue == null || rollValue == null) return null;
        float degrees;
        try {
            degrees = Float.parseFloat(tolerance.getText().toString().trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            degrees = Float.NaN;
        }
        if (Float.isNaN(degrees) || degrees < 0.25f || degrees > 30f) {
            tolerance.setError("Enter a tolerance from 0.25° to 30°");
            return null;
        }
        return new FixtureNotebook.Reading(pitchValue, rollValue, degrees,
                System.currentTimeMillis(), FixtureNotebook.MANUAL);
    }

    private static Float parseAngle(EditText input) {
        float angle;
        try {
            angle = Float.parseFloat(input.getText().toString().trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            angle = Float.NaN;
        }
        if (Float.isNaN(angle) || angle < -180 || angle > 180) {
            input.setError("Enter an angle from −180° to 180°");
            return null;
        }
        return angle;
    }

    private static void watch(EditText input, FieldChange change) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                change.accept(text.toString());
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private static void toast(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }
}

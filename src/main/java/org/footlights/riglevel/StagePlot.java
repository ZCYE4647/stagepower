package org.footlights.riglevel;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.database.sqlite.SQLiteException;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.fragment.app.Fragment;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class StagePlot extends Fragment {
    static final String[] ZONES = FixtureNotebook.STAGE_ZONES;
    private static final int PAGE_SIZE = 20;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String production;
    private boolean adjustOnly;
    private int zone = -1;
    private boolean history;
    private int offset;
    private ExecutorService worker;
    private Future<?> pending;
    private int generation;
    private FixtureNotebook notebook;
    private ScrollView scroll;
    private LinearLayout page;
    private AlertDialog picker;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        Bundle args = state != null ? state : getArguments();
        if (args != null) {
            production = args.getString("production");
            adjustOnly = args.getBoolean("adjustOnly");
            zone = args.getInt("zone", -1);
            history = args.getBoolean("history");
            offset = args.getInt("offset");
        }
    }

    @Override
    public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("production", production);
        out.putBoolean("adjustOnly", adjustOnly);
        out.putInt("zone", zone);
        out.putBoolean("history", history);
        out.putInt("offset", offset);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        Context context = requireContext();
        notebook = new FixtureNotebook(context);
        worker = Executors.newSingleThreadExecutor();
        scroll = new ScrollView(context);
        page = FieldUi.page(scroll);
        render();
        return scroll;
    }

    @Override
    public void onDestroyView() {
        generation++;
        if (picker != null) picker.dismiss();
        if (pending != null) pending.cancel(true);
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        picker = null;
        pending = null;
        worker = null;
        notebook = null;
        page = null;
        scroll = null;
        super.onDestroyView();
    }

    private interface Query<T> {
        T read(FixtureNotebook store);
    }

    private interface Display<T> {
        void show(T result);
    }

    private <T> void load(Query<T> query, Display<T> display) {
        int request = ++generation;
        if (pending != null) pending.cancel(true);
        FixtureNotebook store = notebook;
        pending = worker.submit(() -> {
            try {
                T result = query.read(store);
                main.post(() -> {
                    if (request == generation && page != null) display.show(result);
                });
            } catch (SQLiteException failure) {
                main.post(() -> {
                    if (request != generation || page == null) return;
                    page.removeAllViews();
                    FieldUi.text(page, "Could not read fixture marks.", 16, FieldUi.TEXT);
                    FieldUi.button(page, "Try again").setOnClickListener(v -> render());
                });
            }
        });
    }

    private void render() {
        page.removeAllViews();
        scroll.scrollTo(0, 0);
        if (zone < 0) renderMap();
        else renderZone();
    }

    private static String productionName(String name) {
        if (name == null) return "All productions";
        return name.isEmpty() ? "No production assigned" : name;
    }

    private void renderMap() {
        FieldUi.heading(page, "Stage map", 29);
        FieldUi.text(page, "Audience view. Each fixture shows its latest measurement in that production and zone.",
                15, FieldUi.MUTED);
        Button filter = FieldUi.button(page, productionName(production));
        CheckBox only = new CheckBox(page.getContext());
        only.setText("Only fixtures needing adjustment");
        only.setTextColor(FieldUi.TEXT);
        only.setChecked(adjustOnly);
        page.addView(only);
        only.setOnCheckedChangeListener((button, checked) -> {
            adjustOnly = checked;
            render();
        });
        TextView status = FieldUi.text(page, "Loading fixtures…", 15, FieldUi.MUTED);
        LinearLayout grid = new LinearLayout(page.getContext());
        grid.setOrientation(LinearLayout.VERTICAL);
        page.addView(grid);
        String selectedProduction = production;
        // Wait for the counts before allowing a second request to take over this screen.
        filter.setEnabled(false);
        load(store -> store.mapTotals(selectedProduction), totals -> {
            filter.setEnabled(true);
            filter.setOnClickListener(v -> load(FixtureNotebook::productions, names -> chooseProduction(names)));
            int all = 0;
            int adjust = 0;
            for (FixtureNotebook.ZoneTotals group : totals) {
                all += group.fixtures;
                adjust += group.adjust;
            }
            if (all == 0) status.setText("No fixtures recorded for this selection.");
            else status.setText(count(all, "fixture") + " · " + adjust + " to adjust");
            LinearLayout row = null;
            for (int i = 0; i < ZONES.length; i++) {
                if (i % 3 == 0) {
                    row = new LinearLayout(page.getContext());
                    row.setBaselineAligned(false);
                    grid.addView(row);
                }
                addZone(row, i, totals[i], true);
            }
            TextView audience = FieldUi.text(grid, "Audience", 16, FieldUi.ACCENT);
            audience.setGravity(Gravity.CENTER_HORIZONTAL);
            FixtureNotebook.ZoneTotals other = totals[ZONES.length];
            if (other.fixtures > 0 && (!adjustOnly || other.adjust > 0)) addZone(grid, ZONES.length, other, false);
        });
    }

    private void chooseProduction(List<String> names) {
        String[] labels = new String[names.size() + 1];
        labels[0] = productionName(null);
        for (int i = 0; i < names.size(); i++) labels[i + 1] = productionName(names.get(i));
        picker = new AlertDialog.Builder(requireContext()).setTitle("Production")
                .setItems(labels, (dialog, index) -> {
                    production = index == 0 ? null : names.get(index - 1);
                    render();
                }).setNegativeButton("Cancel", null).show();
    }

    private void addZone(LinearLayout target, int index, FixtureNotebook.ZoneTotals totals, boolean inGrid) {
        String title = zoneName(index);
        String label = adjustOnly ? totals.adjust + " to adjust" : count(totals.fixtures, "fixture");
        if (!adjustOnly && totals.adjust > 0) label += "\n" + totals.adjust + " to adjust";
        Button cell = FieldUi.button(target, title + "\n" + label);
        boolean enabled = (adjustOnly ? totals.adjust : totals.fixtures) > 0;
        cell.setEnabled(enabled);
        int tint = totals.adjust > 0 ? 0xff65482a
                : totals.pass > 0 && totals.pass == totals.fixtures ? 0xff22473f : FieldUi.PANEL;
        cell.setBackgroundTintList(ColorStateList.valueOf(tint));
        cell.setTextColor(enabled ? FieldUi.TEXT : FieldUi.MUTED);
        cell.setContentDescription(title + ", " + count(totals.fixtures, "fixture") + ", " + totals.adjust + " to adjust");
        if (inGrid) {
            cell.setMinHeight(FieldUi.dp(target.getContext(), 68));
            cell.setTextSize(13);
            cell.setPadding(FieldUi.dp(target.getContext(), 3), 0, FieldUi.dp(target.getContext(), 3), 0);
            cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        cell.setOnClickListener(v -> {
            StagePlot detail = new StagePlot();
            Bundle args = new Bundle();
            args.putInt("zone", index);
            args.putString("production", production);
            args.putBoolean("adjustOnly", adjustOnly);
            detail.setArguments(args);
            RigActivity.open(this, detail, "stage-zone");
        });
    }

    private static String zoneName(int index) {
        return index == ZONES.length ? "Other zones" : ZONES[index];
    }

    private void renderZone() {
        FieldUi.heading(page, zoneName(zone), 28);
        FieldUi.text(page, productionName(production), 16, FieldUi.MUTED);
        FieldUi.button(page, "Back to stage map").setOnClickListener(v -> getParentFragmentManager().popBackStack());
        Button mode = FieldUi.button(page, history
                ? (adjustOnly ? "Show fixtures needing adjustment" : "Show current fixtures")
                : "View all reading history");
        mode.setOnClickListener(v -> {
            history = !history;
            offset = 0;
            render();
        });
        String modeText = history ? "Reading history" : (adjustOnly ? "Fixtures needing adjustment" : "Current fixtures");
        FieldUi.heading(page, modeText, 21);
        TextView range = FieldUi.text(page, "Loading…", 15, FieldUi.MUTED);
        int selectedZone = zone;
        int first = offset;
        String selectedProduction = production;
        boolean showHistory = history;
        boolean pendingOnly = adjustOnly;
        load(store -> store.zonePage(selectedProduction, selectedZone, showHistory, pendingOnly, first, PAGE_SIZE + 1), marks -> {
            int visible = Math.min(PAGE_SIZE, marks.size());
            if (visible == 0 && first > 0) {
                offset = Math.max(0, first - PAGE_SIZE);
                render();
                return;
            }
            if (visible == 0) {
                range.setText(showHistory ? "No readings in this zone." : "No matching fixtures in this zone.");
                return;
            }
            range.setText((first + 1) + "–" + (first + visible));
            DateFormat dates = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
            for (int i = 0; i < visible; i++) {
                FixtureNotebook.Mark mark = marks.get(i);
                FieldUi.heading(page, mark.fixture, 18);
                String context = productionName(mark.production);
                if (selectedZone == ZONES.length) context += " · " + (mark.zone.isEmpty() ? "No zone assigned" : mark.zone);
                FieldUi.text(page, context, 14, FieldUi.MUTED);
                String measurement = mark.reading.status + "\n" + mark.reading.summary;
                if (mark.reading.measuredAt > 0) measurement += "\n" + dates.format(new Date(mark.reading.measuredAt));
                if (!mark.note.isEmpty()) measurement += "\n" + mark.note;
                FieldUi.text(page, measurement, 15, FieldUi.TEXT);
                if (!showHistory) {
                    Button retake = FieldUi.button(page, "Retake " + mark.fixture);
                    retake.setOnClickListener(v -> MarkBook.showRetakeOptions(this, mark));
                }
            }
            if (first > 0) FieldUi.button(page, "Previous page").setOnClickListener(v -> {
                offset = Math.max(0, first - PAGE_SIZE);
                render();
            });
            if (marks.size() > visible) FieldUi.button(page, "Next page").setOnClickListener(v -> {
                offset = first + PAGE_SIZE;
                render();
            });
        });
    }

    private static String count(int number, String singular) {
        return number + " " + singular + (number == 1 ? "" : "s");
    }
}

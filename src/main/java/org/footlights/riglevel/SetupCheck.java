package org.footlights.riglevel;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.fragment.app.Fragment;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.Date;

public final class SetupCheck extends Fragment {
    private static final String[] PROFILES = {"Deck", "Scenery", "Lighting position"};
    private static final String[][] CHECKS = {
        {"Choose a reference surface", "Align the phone with the marked edge", "Zero the reference before moving",
         "Check the reading at both ends", "Record each out-of-tolerance position"},
        {"Choose a reference surface", "Align the phone with the marked edge", "Zero the reference before moving",
         "Measure the footing and working edge", "Repeat the reading after adjustment"},
        {"Choose a reference surface", "Align the phone with the marked edge", "Zero the reference before moving",
         "Mark the repeatable measurement point", "Compare the reading with the fixture mark"}
    };
    private int template;
    private SharedPreferences draft;
    private LinearLayout checkList;
    private Button profile;
    private TextView progress;
    private TextView previous;
    private EditText production;
    private EditText note;
    private boolean loading;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        draft = requireContext().getSharedPreferences("field-inspections", Context.MODE_PRIVATE);
        template = draft.getInt("template", 0);
        if (template < 0 || template >= PROFILES.length) template = 0;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        ScrollView scroll = new ScrollView(requireContext());
        LinearLayout page = FieldUi.page(scroll);
        FieldUi.heading(page, "Measurement setup", 29);
        FieldUi.text(page, "Use the same reference and marked edge for repeatable readings.", 15, FieldUi.MUTED);
        profile = FieldUi.button(page, "");
        profile.setOnClickListener(v -> chooseTemplate());
        production = new EditText(requireContext());
        production.setHint("Show or production");
        production.setSingleLine();
        production.setTextSize(16);
        production.setFilters(new InputFilter[] {new InputFilter.LengthFilter(80)});
        page.addView(production);
        saveDraft(production, "production");
        progress = FieldUi.text(page, "", 17, FieldUi.ACCENT);
        checkList = new LinearLayout(requireContext());
        checkList.setOrientation(LinearLayout.VERTICAL);
        page.addView(checkList);
        note = new EditText(requireContext());
        note.setHint("Inspection note");
        note.setTextSize(16);
        note.setMaxLines(3);
        note.setFilters(new InputFilter[] {new InputFilter.LengthFilter(500)});
        page.addView(note);
        saveDraft(note, "note");

        Button save = FieldUi.button(page, "Save inspection");
        save.setOnClickListener(v -> saveInspection());
        Button reset = FieldUi.button(page, "Reset checks");
        reset.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setTitle("Reset " + PROFILES[template] + " checks?")
                .setMessage("This clears the current checks and draft note.")
                .setNegativeButton("Keep draft", null)
                .setPositiveButton("Reset", (dialog, which) -> {
                    draft.edit().remove(key("bits")).remove(key("note")).apply();
                    showTemplate();
                }).show());
        previous = FieldUi.text(page, "", 15, FieldUi.MUTED);
        FieldUi.button(page, "Inspection history").setOnClickListener(v -> showInspectionHistory());
        showTemplate();
        return scroll;
    }

    private void saveDraft(EditText input, String field) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!loading) draft.edit().putString(key(field), s.toString()).apply();
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private String key(String field) {
        return "profile_" + template + "_" + field;
    }

    private void chooseTemplate() {
        new AlertDialog.Builder(requireContext()).setTitle("Inspection template")
                .setSingleChoiceItems(PROFILES, template, (dialog, selected) -> {
                    dialog.dismiss();
                    template = selected;
                    draft.edit().putInt("template", selected).apply();
                    showTemplate();
                }).setNegativeButton("Cancel", null).show();
    }

    private void showTemplate() {
        loading = true;
        profile.setText("Template · " + PROFILES[template]);
        int checked = draft.getInt(key("bits"), 0);
        checkList.removeAllViews();
        String[] steps = CHECKS[template];
        for (int i = 0; i < steps.length; i++) {
            final int bit = 1 << i;
            CheckBox box = new CheckBox(requireContext());
            box.setText(steps[i]);
            box.setTextSize(16);
            box.setMinHeight(FieldUi.dp(requireContext(), 48));
            box.setChecked((checked & bit) != 0);
            box.setOnCheckedChangeListener((v, enabled) -> {
                int bits = draft.getInt(key("bits"), 0);
                bits = enabled ? bits | bit : bits & ~bit;
                draft.edit().putInt(key("bits"), bits).apply();
                showProgress(bits);
            });
            checkList.addView(box);
        }
        SharedPreferences savedBook = requireContext().getSharedPreferences("fixture-notebook-drafts", Context.MODE_PRIVATE);
        production.setText(draft.getString(key("production"), savedBook.getString("production", "")));
        note.setText(draft.getString(key("note"), ""));
        loading = false;
        showProgress(checked);
        showSavedInspection();
    }

    private void showProgress(int checked) {
        progress.setText(Integer.bitCount(checked) + " of " + CHECKS[template].length + " complete");
    }

    private void saveInspection() {
        long when = System.currentTimeMillis();
        int bits = draft.getInt(key("bits"), 0);
        String show = production.getText().toString().trim();
        String observation = note.getText().toString().trim();
        JSONArray older = readHistory();
        JSONObject newRecord = new JSONObject();
        try {
            newRecord.put("when", when);
            newRecord.put("bits", bits);
            newRecord.put("note", observation);
            newRecord.put("production", show);
        } catch (JSONException failure) {
            throw new IllegalStateException("Could not encode inspection record", failure);
        }
        JSONArray history = new JSONArray().put(newRecord);
        for (int index = 0; index < Math.min(99, older.length()); index++) history.put(older.opt(index));
        draft.edit().putLong(key("savedAt"), when)
                .putInt(key("savedCount"), Integer.bitCount(bits))
                .putString(key("savedNote"), observation)
                .putString(key("savedProduction"), show)
                .putString(key("history"), history.toString())
                .apply();
        showSavedInspection();
    }

    private JSONArray readHistory() {
        try {
            return new JSONArray(draft.getString(key("history"), "[]"));
        } catch (JSONException failure) {
            return new JSONArray();
        }
    }

    private void showInspectionHistory() {
        JSONArray history = readHistory();
        ScrollView scroll = new ScrollView(requireContext());
        LinearLayout page = FieldUi.page(scroll);
        if (history.length() == 0) {
            FieldUi.text(page, "Save an inspection to start this history.", 16, FieldUi.MUTED);
        }
        for (int i = 0; i < history.length(); i++) {
            JSONObject record = history.optJSONObject(i);
            if (record == null) continue;
            long when = record.optLong("when");
            int bits = record.optInt("bits");
            String time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(when));
            FieldUi.heading(page, time, 17);
            String show = record.optString("production");
            if (!show.isEmpty()) FieldUi.text(page, show, 15, FieldUi.ACCENT);
            StringBuilder details = new StringBuilder();
            for (int j = 0; j < CHECKS[template].length; j++) {
                details.append((bits & (1 << j)) != 0 ? "✓ " : "○ ");
                details.append(CHECKS[template][j]).append('\n');
            }
            String observation = record.optString("note");
            if (!observation.isEmpty()) details.append(observation);
            FieldUi.text(page, details.toString().trim(), 15, FieldUi.MUTED);
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(PROFILES[template] + " inspection history")
                .setView(scroll)
                .setPositiveButton("Close", null).show();
    }

    private void showSavedInspection() {
        long when = draft.getLong(key("savedAt"), 0);
        if (when == 0) {
            previous.setText("No inspection saved for " + PROFILES[template]);
            return;
        }
        String time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(when));
        String summary = "Last inspection · " + time + "\n" + draft.getInt(key("savedCount"), 0)
                + " of " + CHECKS[template].length + " checks complete";
        String show = draft.getString(key("savedProduction"), "");
        if (!show.isEmpty()) summary += "\n" + show;
        String savedNote = draft.getString(key("savedNote"), "");
        previous.setText(savedNote.isEmpty() ? summary : summary + "\n" + savedNote);
    }

    @Override
    public void onDestroyView() {
        checkList = null;
        profile = null;
        progress = null;
        previous = null;
        production = null;
        note = null;
        super.onDestroyView();
    }
}
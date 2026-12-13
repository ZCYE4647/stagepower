package org.footlights.riglevel;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.fragment.app.Fragment;
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.text.ParsePosition;

public final class FieldTools extends Fragment {
    private static final int SPAN_ID = R.id.tool_span;
    private static final int ANGLE_ID = R.id.tool_angle;
    private static final int RISE_ID = R.id.tool_rise;

    static FieldTools forReading(float pitch, float roll) {
        Bundle snapshot = new Bundle();
        snapshot.putFloat("pitch", pitch);
        snapshot.putFloat("roll", roll);
        FieldTools tools = new FieldTools();
        tools.setArguments(snapshot);
        return tools;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        ScrollView scroll = new ScrollView(requireContext());
        LinearLayout page = FieldUi.page(scroll);
        FieldUi.heading(page, "Rise / run", 29);
        FieldUi.text(page, "Convert a tilt reading to height difference across a known horizontal span.",
                15, FieldUi.MUTED);
        FieldUi.button(page, "Open stage map").setOnClickListener(v -> RigActivity.open(this, new StagePlot(), "stage-map"));
        EditText span = number(page, "Horizontal span (m)", SPAN_ID, false);
        span.setText("1");
        LinearLayout presets = new LinearLayout(requireContext());
        page.addView(presets);
        double[] presetSpans = {0.5, 1, 2};
        for (double preset : presetSpans) {
            String value = NumberFormat.getNumberInstance().format(preset);
            Button use = FieldUi.button(presets, value + " m");
            use.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            use.setOnClickListener(v -> span.setText(value));
        }

        EditText angle = number(page, "Angle (°)", ANGLE_ID, true);
        Bundle snapshot = getArguments();
        if (snapshot != null && snapshot.containsKey("pitch")) {
            LinearLayout axes = new LinearLayout(requireContext());
            page.addView(axes);
            float pitch = snapshot.getFloat("pitch");
            float roll = snapshot.getFloat("roll");
            useAxis(axes, angle, "Pitch", pitch);
            useAxis(axes, angle, "Roll", roll);
            angle.setText(format(pitch));
        }
        Button height = FieldUi.button(page, "Calculate rise");
        TextView riseResult = FieldUi.text(page, "", 17, FieldUi.ACCENT);
        height.setOnClickListener(v -> {
            Double m = length(span);
            Double degrees = value(angle);
            if (degrees == null || Math.abs(degrees) >= 89) angle.setError("Enter an angle between -89° and +89°");
            if (m == null || degrees == null || Math.abs(degrees) >= 89) {
                riseResult.setText("");
                return;
            }
            double slope = Math.tan(Math.toRadians(degrees));
            riseResult.setText(format(slope * m * 1000) + " mm rise over " + format(m) + " m\n"
                    + format(slope * 100) + "% grade");
        });

        EditText rise = number(page, "Height difference (mm)", RISE_ID, true);
        Button tilt = FieldUi.button(page, "Calculate angle");
        TextView tiltResult = FieldUi.text(page, "", 17, FieldUi.ACCENT);
        tilt.setOnClickListener(v -> {
            Double m = length(span);
            Double millimetres = value(rise);
            if (millimetres == null || Math.abs(millimetres) > 1_000_000) rise.setError("Enter a height difference in mm");
            if (m == null || millimetres == null || Math.abs(millimetres) > 1_000_000) {
                tiltResult.setText("");
                return;
            }
            double slope = millimetres / (1000 * m);
            tiltResult.setText(format(Math.toDegrees(Math.atan(slope))) + "° inclination\n"
                    + format(slope * 100) + "% grade");
        });
        return scroll;
    }

    private static void useAxis(LinearLayout axes, EditText target, String axis, float value) {
        Button use = FieldUi.button(axes, axis + " " + format(value) + "°");
        use.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        use.setOnClickListener(v -> target.setText(format(value)));
    }

    private static EditText number(LinearLayout page, String hint, int id, boolean signed) {
        EditText field = new EditText(page.getContext());
        field.setId(id);
        field.setSingleLine();
        field.setSelectAllOnFocus(true);
        field.setHint(hint);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | (signed ? InputType.TYPE_NUMBER_FLAG_SIGNED : 0));
        page.addView(field);
        return field;
    }

    private static Double length(EditText span) {
        Double m = value(span);
        if (m != null && m >= 0.01 && m <= 1000) return m;
        span.setError("Enter a span from 0.01 to 1,000 m");
        return null;
    }

    private static Double value(EditText field) {
        String raw = field.getText().toString().trim();
        NumberFormat formatter = NumberFormat.getNumberInstance();
        formatter.setGroupingUsed(false);
        ParsePosition position = new ParsePosition(0);
        Number number = formatter.parse(raw, position);
        if (number == null || position.getIndex() != raw.length()) return null;
        double value = number.doubleValue();
        return Double.isNaN(value) || Double.isInfinite(value) ? null : value;
    }

    private static String format(double value) {
        return new DecimalFormat("0.##").format(value);
    }
}
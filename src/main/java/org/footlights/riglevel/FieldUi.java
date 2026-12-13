package org.footlights.riglevel;

import android.content.Context;
import android.view.ViewGroup;
import android.graphics.Typeface;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class FieldUi {
    static final int BACKGROUND = 0xff111c24;
    static final int PANEL = 0xff1d2d38;
    static final int TEXT = 0xfff2f6f6;
    static final int MUTED = 0xffb3c7ce;
    static final int ACCENT = 0xff76e0cb;

    private FieldUi() {}

    static int dp(Context context, int units) {
        return Math.round(units * context.getResources().getDisplayMetrics().density);
    }

    static LinearLayout page(ScrollView scroll) {
        Context context = scroll.getContext();
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        int inset = dp(context, 18);
        page.setPadding(inset, dp(context, 17), inset, dp(context, 26));
        scroll.addView(page);
        return page;
    }

    static TextView text(ViewGroup parent, String content, int sp, int color) {
        TextView text = new TextView(parent.getContext());
        text.setText(content);
        text.setTextSize(sp);
        text.setTextColor(color);
        int inset = dp(parent.getContext(), 5);
        text.setPadding(0, inset, 0, inset);
        parent.addView(text);
        return text;
    }

    static TextView heading(ViewGroup parent, String content, int sp) {
        TextView heading = text(parent, content, sp, TEXT);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return heading;
    }

    static Button button(ViewGroup parent, String label) {
        Button button = new Button(parent.getContext());
        button.setAllCaps(false);
        button.setText(label);
        parent.addView(button);
        return button;
    }
}
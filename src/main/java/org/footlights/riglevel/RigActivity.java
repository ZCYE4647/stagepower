package org.footlights.riglevel;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

public final class RigActivity extends FragmentActivity {
    private static final int BOARD_ID = 0x00420001;
    private Button home;
    private Button map;
    private Button tools;
    private Button setup;

    static void open(Fragment from, Fragment destination, String tag) {
        navigate(from.getParentFragmentManager(), destination, tag);
    }

    private static void navigate(FragmentManager manager, Fragment destination, String tag) {
        Fragment current = manager.findFragmentById(BOARD_ID);
        if (manager.isStateSaved() || (current != null && tag.equals(current.getTag()))) return;
        manager.beginTransaction()
                .replace(BOARD_ID, destination, tag)
                .addToBackStack(tag)
                .commit();
    }

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(FieldUi.BACKGROUND);
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(FieldUi.dp(this, 6), 0, FieldUi.dp(this, 6), 0);
        toolbar.setBackgroundColor(0xff0c151c);
        home = tab(toolbar, "Level");
        home.setContentDescription("Footlights home");
        map = tab(toolbar, "Map");
        setup = tab(toolbar, "Setup");
        tools = tab(toolbar, "Tools");
        root.addView(toolbar);
        View rule = new View(this);
        rule.setBackgroundColor(0xff304552);
        root.addView(rule, new LinearLayout.LayoutParams(-1, FieldUi.dp(this, 1)));
        FrameLayout container = new FrameLayout(this);
        container.setId(BOARD_ID);
        root.addView(container, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        FragmentManager manager = getSupportFragmentManager();
        home.setOnClickListener(v -> {
            if (!manager.isStateSaved()) manager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        });
        map.setOnClickListener(v -> {
            if (manager.isStateSaved()) return;
            Fragment current = manager.findFragmentById(BOARD_ID);
            if (current != null && "stage-zone".equals(current.getTag())) {
                manager.popBackStack();
            } else {
                navigate(manager, new StagePlot(), "stage-map");
            }
        });
        setup.setOnClickListener(v -> navigate(manager, new SetupCheck(), "setup"));
        tools.setOnClickListener(v -> navigate(manager, new FieldTools(), "tools"));
        manager.addOnBackStackChangedListener(() -> showSelectedTab(manager));
        if (savedState == null) {
            manager.beginTransaction().add(BOARD_ID, new LevelPanel(), "rig-level").commit();
        }
        showSelectedTab(manager);
    }

    private Button tab(LinearLayout toolbar, String label) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setPadding(FieldUi.dp(this, 8), 0, FieldUi.dp(this, 8), 0);
        button.setText(label);
        toolbar.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }

    private void showSelectedTab(FragmentManager manager) {
        Fragment screen = manager.findFragmentById(BOARD_ID);
        boolean setupOpen = screen instanceof SetupCheck;
        boolean toolsOpen = screen instanceof FieldTools;
        boolean mapOpen = screen instanceof StagePlot;
        tint(home, !setupOpen && !toolsOpen && !mapOpen);
        tint(map, mapOpen);
        tint(setup, setupOpen);
        tint(tools, toolsOpen);
    }

    private static void tint(Button button, boolean selected) {
        button.setTextColor(selected ? FieldUi.ACCENT : FieldUi.MUTED);
        button.setSelected(selected);
    }
}
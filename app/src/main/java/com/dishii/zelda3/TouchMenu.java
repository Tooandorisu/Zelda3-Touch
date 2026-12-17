package com.dishii.zelda3;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/**
 * The phone's pause menu: save states, picture, touch controls and the
 * engine's optional features. The game is frozen while it is open; requested
 * changes are applied on its first frame after closing.
 */
final class TouchMenu {

    private static final int GOLD = 0xFFE5C04F, ROW = 0xFF24262E, PANEL = 0xF2141519;
    private static final int SLOTS = 5;
    private static final int[] SOUND_BUFFERS = {512, 1024, 2048};
    private static final String[] SOUND_LABELS = {"Short", "Medium", "Long"};
    private static final int[] SIZES = {70, 85, 100, 115, 130};
    private static final int[] OPACITIES = {15, 30, 45, 60, 80};
    private static final int[] ASPECTS = {0, 16, 18};
    private static final String[] ASPECT_INI = {"4:3", "16:9", "18:9"};

    /** An on/off engine feature: menu text, section and key in zelda3.ini, its
     *  kFeatures0_ bit, and whether ON in the menu means the bit is clear. */
    private static final class Feature {
        final String label, section, key;
        final int mask;
        final boolean invert;
        Feature(String label, String key, int mask) { this(label, "[Features]", key, mask, false); }
        Feature(String label, String section, String key, int mask, boolean invert) {
            this.label = label;
            this.section = section;
            this.key = key;
            this.mask = mask;
            this.invert = invert;
        }
    }

    private static final Feature[] FEATURES = {
        new Feature("Switch items with L and R, extra item on X", "ItemSwitchLR", 2),
        new Feature("Turn while dashing", "TurnWhileDashing", 4),
        new Feature("Collect items with the sword", "CollectItemsWithSword", 16),
        new Feature("Break pots with the sword (level 2 and up)", "BreakPotsWithSword", 32),
        new Feature("Four active bombs", "MoreActiveBombs", 512),
        new Feature("Carry up to 9999 rupees", "CarryMoreRupees", 2048),
        new Feature("Mirror also warps to the Dark World", "MirrorToDarkworld", 8),
        new Feature("Cancel bird travel with X", "CancelBirdTravel", 8192),
        new Feature("Show full counters in yellow", "ShowMaxItemsInYellow", 256),
        new Feature("Skip the intro with a button", "SkipIntroOnKeypress", 128),
        new Feature("Low health beep", "[Features]", "DisableLowHealthBeep", 64, true),
        new Feature("Dim flashing effects", "[Graphics]", "DimFlashes", 65536, false),
        new Feature("Fix small bugs in the original", "MiscBugFixes", 4096),
        new Feature("Fix bugs that change gameplay", "GameChangingBugFixes", 16384),
    };

    private final Activity activity;
    private final TouchControlsView controls;
    private final PerfView perf;
    private final SaveBackup backup;
    private final float density;
    private final FrameLayout root;
    private final LinearLayout list;
    private final ScrollView scroll;

    TouchMenu(Activity activity, TouchControlsView controls, PerfView perf, SaveBackup backup) {
        this.activity = activity;
        this.controls = controls;
        this.perf = perf;
        this.backup = backup;
        density = activity.getResources().getDisplayMetrics().density;

        root = new FrameLayout(activity);
        root.setBackgroundColor(0x99000000);
        root.setVisibility(View.GONE);
        root.setOnClickListener(v -> close());

        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18), dp(14), dp(18), dp(18));
        // swallow taps between rows, only the area outside the panel closes
        list.setClickable(true);

        scroll = new ScrollView(activity);
        scroll.setBackgroundColor(PANEL);
        scroll.addView(list);
        root.addView(scroll, new FrameLayout.LayoutParams(
                dp(480), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
    }

    View view() { return root; }
    boolean isOpen() { return root.getVisibility() == View.VISIBLE; }

    void open() {
        if (isOpen()) return;
        controls.releaseAll();
        GameState.setTouchPaused(true);
        build();
        scroll.scrollTo(0, 0);
        root.setVisibility(View.VISIBLE);
    }

    void close() {
        if (!isOpen()) return;
        root.setVisibility(View.GONE);
        GameState.setTouchPaused(false);
    }

    // ---- contents ----

    private void build() {
        list.removeAllViews();
        button(list, "Resume", GOLD, Color.BLACK, v -> close());

        heading("Save states");
        for (int slot = 1; slot <= SLOTS; slot++) slotRow(slot);
        toggle("Continue where I left off",
                IniFile.getBool(activity, "[General]", "Autosave"), on -> {
            GameState.setAutosave(on);
            IniFile.set(activity, "[General]", "Autosave", on ? "1" : "0");
        });

        heading("Touch controls");
        choice("Size", SIZES, controls.getSizePercent(), "%", controls::setSizePercent);
        choice("Opacity", OPACITIES, controls.getOpacity(), "%", controls::setOpacity);
        toggle("Stick follows the thumb", controls.isFloating(), controls::setFloating);
        toggle("Vibrate on press", controls.isHaptics(), controls::setHaptics);
        LinearLayout row = new LinearLayout(activity);
        list.addView(row);
        half(row, "Move buttons", v -> {
            close();
            controls.setEditing(true);
        });
        half(row, "Reset positions", v -> {
            controls.resetLayout();
            toast("Buttons are back in place");
        });

        heading("Picture");
        aspectRow();
        toggle("CRT filter", GameState.isCrtFilter(), on -> {
            GameState.setCrtFilter(on);
            IniFile.set(activity, "[Graphics]", "CrtFilter", on ? "1" : "0");
        });

        heading("Sound and performance");
        soundRow();
        toggle("Show performance", perf.isOn(), perf::setOn);

        heading("Backup and help");
        row = new LinearLayout(activity);
        list.addView(row);
        half(row, "Back up saves", v -> backup.startExport());
        half(row, "Restore saves", v -> backup.startImport());
        row = new LinearLayout(activity);
        row.setPadding(0, dp(6), 0, 0);
        list.addView(row);
        half(row, "Problem report", v -> ProblemReport.show(activity));

        heading("Gameplay");
        int feats = GameState.getFeatures();
        for (Feature f : FEATURES) {
            toggle(f.label, ((feats & f.mask) != 0) != f.invert, on -> {
                boolean bit = on != f.invert;
                GameState.setFeature(f.mask, bit);
                IniFile.set(activity, f.section, f.key, bit ? "1" : "0");
            });
        }
    }

    private void slotRow(int slot) {
        File file = new File(activity.getExternalFilesDir(null), "saves/save" + slot + ".sav");
        boolean used = file.length() > 0;
        String when = used ? DateUtils.formatDateTime(activity, file.lastModified(),
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_ALL)
                : "Empty";
        LinearLayout row = row("Slot " + slot + "   " + when);
        TextView save = small(row, "Save");
        confirm(save, used, "Overwrite?", () -> {
            GameState.requestSaveState(slot);
            close();
            toast("Saving to slot " + slot);
        });
        TextView load = small(row, "Load");
        load.setEnabled(used);
        load.setAlpha(used ? 1f : 0.3f);
        confirm(load, true, "Sure?", () -> {
            GameState.requestLoadState(slot);
            close();
        });
    }

    /** Run the action on the first tap, or on the second when asking first. */
    private void confirm(TextView b, boolean ask, String question, Runnable action) {
        boolean[] asked = {!ask};
        b.setOnClickListener(v -> {
            if (asked[0]) {
                action.run();
            } else {
                asked[0] = true;
                b.setText(question);
                b.setTextColor(GOLD);
            }
        });
    }

    private void aspectRow() {
        String now = IniFile.get(activity, "[General]", "ExtendedAspectRatio");
        int[] at = {0};
        for (int i = 0; i < ASPECT_INI.length; i++)
            if (now != null && now.contains(ASPECT_INI[i])) at[0] = i;
        LinearLayout row = row("Shape");
        TextView b = small(row, ASPECT_INI[at[0]]);
        row.setOnClickListener(v -> {
            at[0] = (at[0] + 1) % ASPECTS.length;
            b.setText(ASPECT_INI[at[0]]);
            GameState.setAspect(ASPECTS[at[0]]);
            IniFile.set(activity, "[General]", "ExtendedAspectRatio", ASPECT_INI[at[0]]);
        });
        b.setClickable(false);
    }

    /** More buffered sound survives longer hiccups but lags further behind. */
    private void soundRow() {
        String now = IniFile.get(activity, "[Sound]", "AudioSamples");
        int[] at = {0};
        for (int i = 0; i < SOUND_BUFFERS.length; i++)
            if (String.valueOf(SOUND_BUFFERS[i]).equals(now)) at[0] = i;
        LinearLayout row = row("Sound buffer (longer if it crackles)");
        TextView b = small(row, SOUND_LABELS[at[0]]);
        b.setClickable(false);
        row.setOnClickListener(v -> {
            at[0] = (at[0] + 1) % SOUND_BUFFERS.length;
            b.setText(SOUND_LABELS[at[0]]);
            IniFile.set(activity, "[Sound]", "AudioSamples", String.valueOf(SOUND_BUFFERS[at[0]]));
            toast("Used the next time the game starts");
        });
    }

    // ---- building blocks ----

    private interface OnToggle { void set(boolean on); }
    private interface OnChoice { void set(int value); }

    private void heading(String s) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextColor(GOLD);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(18), 0, dp(6));
        list.addView(t);
    }

    private LinearLayout row(String label) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(ROW));
        row.setPadding(dp(14), dp(4), dp(8), dp(4));
        row.setMinimumHeight(dp(50));
        TextView t = new TextView(activity);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        list.addView(row, lp);
        return row;
    }

    private void toggle(String label, boolean value, OnToggle action) {
        LinearLayout row = row(label);
        TextView state = small(row, "");
        state.setClickable(false);
        boolean[] on = {value};
        showToggle(state, value);
        row.setOnClickListener(v -> {
            on[0] = !on[0];
            showToggle(state, on[0]);
            action.set(on[0]);
        });
    }

    private void showToggle(TextView t, boolean on) {
        t.setText(on ? "On" : "Off");
        t.setTextColor(on ? Color.BLACK : Color.LTGRAY);
        t.setBackground(round(on ? GOLD : 0xFF3A3D48));
    }

    private void choice(String label, int[] values, int current, String unit, OnChoice action) {
        LinearLayout row = row(label);
        int[] at = {0};
        for (int i = 0; i < values.length; i++) if (values[i] <= current) at[0] = i;
        TextView less = small(row, "\u2212");
        TextView now = new TextView(activity);
        now.setText(values[at[0]] + unit);
        now.setTextColor(Color.WHITE);
        now.setGravity(Gravity.CENTER);
        row.addView(now, new LinearLayout.LayoutParams(dp(58), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView more = small(row, "+");
        View.OnClickListener step = v -> {
            int next = at[0] + (v == more ? 1 : -1);
            if (next < 0 || next >= values.length) return;
            at[0] = next;
            now.setText(values[next] + unit);
            action.set(values[next]);
        };
        less.setOnClickListener(step);
        more.setOnClickListener(step);
    }

    private TextView small(LinearLayout row, String s) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(60));
        t.setMinHeight(dp(42));
        t.setPadding(dp(12), 0, dp(12), 0);
        t.setBackground(round(0xFF3A3D48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(6);
        row.addView(t, lp);
        return t;
    }

    private TextView button(LinearLayout parent, String s, int bg, int fg, View.OnClickListener l) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextColor(fg);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setBackground(round(bg));
        t.setOnClickListener(l);
        parent.addView(t, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private void half(LinearLayout row, String s, View.OnClickListener l) {
        TextView t = button(row, s, 0xFF3A3D48, Color.WHITE, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(3), 0, dp(3), 0);
        t.setLayoutParams(lp);
    }

    private GradientDrawable round(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(8 * density);
        return d;
    }

    private void toast(String s) { Toast.makeText(activity, s, Toast.LENGTH_SHORT).show(); }
    private int dp(float v) { return Math.round(v * density); }
}

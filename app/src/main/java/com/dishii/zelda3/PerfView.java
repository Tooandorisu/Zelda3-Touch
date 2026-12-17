package com.dishii.zelda3;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.widget.TextView;

import java.util.Locale;

/** Small line of measurements at the top of the screen, off by default. */
final class PerfView extends TextView {

    private final int[] stats = new int[7];
    private boolean on;

    private final Runnable update = new Runnable() {
        @Override
        public void run() {
            if (!on) return;
            GameState.getStats(stats);
            setText(format(stats));
            postDelayed(this, 500);
        }
    };

    PerfView(Context context) {
        super(context);
        setTypeface(Typeface.MONOSPACE);
        setTextSize(11);
        setTextColor(Color.WHITE);
        setBackgroundColor(0xB0000000);
        setPadding(12, 4, 12, 4);
        setOn(context.getSharedPreferences("touch", 0).getBoolean("perf", false));
    }

    boolean isOn() { return on; }

    void setOn(boolean value) {
        on = value;
        getContext().getSharedPreferences("touch", 0).edit().putBoolean("perf", value).apply();
        setVisibility(value ? View.VISIBLE : View.GONE);
        removeCallbacks(update);
        if (value) {
            GameState.resetStats();
            post(update);
        }
    }

    /** See ZeldaGetStats in main.c for the order of the numbers. */
    static String format(int[] s) {
        if (s[0] < 1000 || s[1] == 0) return "measuring\u2026";
        return String.format(Locale.US,
                "%.1f fps  work %.1f ms  late %.1f%%  worst %d ms  sound late %d/%d",
                s[1] * 1000.0 / s[0], s[3] / 1000.0, s[2] * 100.0 / s[1], s[4] / 1000, s[6], s[5]);
    }
}

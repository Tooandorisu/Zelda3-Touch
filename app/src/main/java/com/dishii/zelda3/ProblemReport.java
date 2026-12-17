package com.dishii.zelda3;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.ApplicationExitInfo;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Everything worth knowing about a crash, on screen, so a screenshot will do. */
final class ProblemReport {
    private ProblemReport() {}

    static void show(Activity activity) {
        String text = build(activity);
        new AlertDialog.Builder(activity)
                .setTitle("Problem report")
                .setMessage(text)
                .setPositiveButton("Close", null)
                .setNeutralButton("Copy", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager)
                            activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("Zelda3 Touch", text));
                })
                .show();
    }

    private static String build(Context ctx) {
        StringBuilder sb = new StringBuilder();
        String version = "?";
        try {
            version = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
            // only a label
        }
        sb.append("Version ").append(version).append(", ").append(Build.MANUFACTURER).append(' ')
                .append(Build.MODEL).append(", Android ").append(Build.VERSION.RELEASE).append('\n');
        int[] stats = new int[7];
        GameState.getStats(stats);
        sb.append(PerfView.format(stats)).append('\n');

        if (Build.VERSION.SDK_INT >= 30) {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            SimpleDateFormat time = new SimpleDateFormat("d MMM HH:mm", Locale.getDefault());
            sb.append("\nHow the last sessions ended:\n");
            for (ApplicationExitInfo e : am.getHistoricalProcessExitReasons(null, 0, 5)) {
                sb.append(time.format(new Date(e.getTimestamp()))).append("  ")
                        .append(reason(e.getReason()));
                if (e.getStatus() != 0) sb.append(" (").append(e.getStatus()).append(')');
                if (e.getDescription() != null) sb.append(": ").append(e.getDescription());
                sb.append('\n');
            }
        }
        File dir = ctx.getExternalFilesDir(null);
        String error = read(new File(dir, "error.txt"), 500);
        if (!error.isEmpty()) sb.append("\nEngine error:\n").append(error).append('\n');
        String crash = read(new File(dir, "crash.txt"), 1500);
        if (!crash.isEmpty()) sb.append("\nApp crash:\n").append(crash).append('\n');
        return sb.toString();
    }

    private static String reason(int r) {
        switch (r) {
            case ApplicationExitInfo.REASON_EXIT_SELF: return "closed itself";
            case ApplicationExitInfo.REASON_SIGNALED: return "stopped by the system";
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "phone needed the memory";
            case ApplicationExitInfo.REASON_CRASH: return "APP CRASH";
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "ENGINE CRASH";
            case ApplicationExitInfo.REASON_ANR: return "FROZE";
            case ApplicationExitInfo.REASON_USER_REQUESTED: return "closed by you";
            default: return "reason " + r;
        }
    }

    /** The start of a small text file, or "" when there is none. */
    static String read(File f, int max) {
        byte[] buf = new byte[max];
        try (FileInputStream in = new FileInputStream(f)) {
            int n = in.read(buf);
            return n <= 0 ? "" : new String(buf, 0, n, "UTF-8");
        } catch (IOException e) {
            return "";
        }
    }
}

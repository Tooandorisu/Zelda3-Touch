package com.dishii.zelda3;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Back up and restore through Android's own file picker. Leaving for the picker
 *  makes the engine write its autosave (when that is on), so a backup is up to date. */
final class SaveBackup {

    private static final int EXPORT = 2001, IMPORT = 2002;
    private final Activity activity;

    SaveBackup(Activity activity) { this.activity = activity; }

    void startExport() {
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, "Zelda3-Touch-saves-" + day + ".zip");
        start(i, EXPORT);
    }

    void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        start(i, IMPORT);
    }

    private void start(Intent i, int request) {
        try {
            activity.startActivityForResult(i, request);
        } catch (RuntimeException e) {
            toast("This phone has no file picker");
        }
    }

    void onResult(int request, int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == EXPORT) {
            try (OutputStream out = activity.getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IOException("couldn't open the file");
                int n = BackupZip.write(activity.getExternalFilesDir(null), out);
                toast("Backed up " + n + " files");
            } catch (IOException | RuntimeException e) {
                fail("Backup failed", e);
            }
        } else if (request == IMPORT) {
            new AlertDialog.Builder(activity)
                    .setTitle("Restore these saves?")
                    .setMessage("Saves and settings in the backup replace the ones on this phone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Restore", (d, w) -> restore(uri))
                    .show();
        }
    }

    private void restore(Uri uri) {
        try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("couldn't open the file");
            BackupZip.read(activity.getExternalFilesDir(null), in);
        } catch (IOException | RuntimeException e) {
            fail("Restore failed", e);
            return;
        }
        // The running game still holds the old progress. Keep it from writing
        // that back, and start over from the restored files.
        GameState.setAutosave(false);
        GameState.setTouchPaused(true);
        new AlertDialog.Builder(activity)
                .setTitle("Saves restored")
                .setMessage("The game closes now. Open it again to continue from the backup.")
                .setCancelable(false)
                .setPositiveButton("Close the game", (d, w) -> {
                    activity.finishAndRemoveTask();
                    android.os.Process.killProcess(android.os.Process.myPid());
                })
                .show();
    }

    private void fail(String title, Exception e) {
        Log.w("Zelda3Touch", title, e);
        new AlertDialog.Builder(activity).setTitle(title)
                .setMessage(String.valueOf(e.getMessage())).setPositiveButton("OK", null).show();
    }

    private void toast(String s) { Toast.makeText(activity, s, Toast.LENGTH_SHORT).show(); }
}

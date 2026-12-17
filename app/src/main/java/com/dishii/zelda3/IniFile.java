package com.dishii.zelda3;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;

/** Single-setting reads and writes of zelda3.ini that leave the rest alone. */
final class IniFile {
    private IniFile() {}

    static String get(Context ctx, String section, String key) {
        try (BufferedReader in = reader(ctx)) {
            String line, cur = "", v = null;
            while ((line = in.readLine()) != null) {
                String t = line.trim();
                if (t.startsWith("[")) cur = t;
                else if (cur.equalsIgnoreCase(section) && isKey(t, key))
                    v = t.substring(t.indexOf('=') + 1).trim();
            }
            return v;
        } catch (IOException e) {
            return null;
        }
    }

    static boolean getBool(Context ctx, String section, String key) {
        String v = get(ctx, section, key);
        return v != null && (v.equals("1") || v.equalsIgnoreCase("on")
                || v.equalsIgnoreCase("true") || v.equalsIgnoreCase("yes"));
    }

    static void set(Context ctx, String section, String key, String value) {
        StringBuilder sb = new StringBuilder();
        boolean done = false;
        try (BufferedReader in = reader(ctx)) {
            String line, cur = "";
            while ((line = in.readLine()) != null) {
                String t = line.trim();
                if (t.startsWith("[")) cur = t;
                else if (!done && cur.equalsIgnoreCase(section) && isKey(t, key)) {
                    line = key + " = " + value;
                    done = true;
                }
                sb.append(line).append('\n');
            }
        } catch (IOException e) {
            Log.w("Zelda3Touch", "couldn't read zelda3.ini", e);
            return;
        }
        if (!done) {
            int at = sb.indexOf(section + "\n");
            String entry = key + " = " + value + "\n";
            if (at >= 0) sb.insert(at + section.length() + 1, entry);
            else sb.append(section).append('\n').append(entry);
        }
        File tmp = new File(file(ctx).getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(sb.toString().getBytes("UTF-8"));
        } catch (IOException e) {
            Log.w("Zelda3Touch", "couldn't write zelda3.ini", e);
            return;
        }
        if (!tmp.renameTo(file(ctx))) Log.w("Zelda3Touch", "couldn't replace zelda3.ini");
    }

    private static boolean isKey(String line, String key) {
        return line.regionMatches(true, 0, key, 0, key.length())
                && line.substring(key.length()).trim().startsWith("=");
    }

    private static File file(Context ctx) {
        return new File(ctx.getExternalFilesDir(null), "zelda3.ini");
    }

    private static BufferedReader reader(Context ctx) throws IOException {
        return new BufferedReader(new InputStreamReader(new FileInputStream(file(ctx)), "UTF-8"));
    }
}

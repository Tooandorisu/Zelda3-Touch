package com.dishii.zelda3;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Saves and settings to and from a zip. Only these files go in either
 *  direction, so nothing built from the ROM ends up in a backup. */
final class BackupZip {
    private BackupZip() {}

    private static final int MAX_FILE = 70 << 20, MAX_FILES = 64;

    private static boolean allowed(String name) {
        return name.equals("zelda3.ini") || name.equals("saves/sram.dat")
                || name.equals("saves/sram.bak") || name.matches("saves/save[0-9]{1,3}\\.sav");
    }

    /** @return number of files written */
    static int write(File dir, OutputStream target) throws IOException {
        int n = 0;
        try (ZipOutputStream zip = new ZipOutputStream(target)) {
            for (String name : list(dir)) {
                zip.putNextEntry(new ZipEntry(name));
                try (InputStream in = new FileInputStream(new File(dir, name))) {
                    copy(in, zip, Integer.MAX_VALUE);
                }
                zip.closeEntry();
                n++;
            }
        }
        return n;
    }

    private static java.util.List<String> list(File dir) {
        java.util.List<String> names = new java.util.ArrayList<>();
        if (new File(dir, "zelda3.ini").isFile()) names.add("zelda3.ini");
        String[] saves = new File(dir, "saves").list();
        if (saves != null) {
            java.util.Arrays.sort(saves);
            for (String s : saves) if (allowed("saves/" + s)) names.add("saves/" + s);
        }
        return names;
    }

    /**
     * Reads the whole archive before changing anything, so a bad file leaves
     * the current saves alone.
     * @return number of files restored
     */
    static int read(File dir, InputStream source) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(source)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (!allowed(e.getName())) continue;
                if (files.size() >= MAX_FILES) throw new IOException("too many files");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                copy(zip, out, MAX_FILE);
                byte[] data = out.toByteArray();
                if (e.getName().contains("/sram.") && data.length != 8192)
                    throw new IOException("damaged save file");
                files.put(e.getName(), data);
            }
        }
        boolean saves = false;
        for (String n : files.keySet()) saves |= n.startsWith("saves/");
        if (!saves) throw new IOException("there are no saves in that file");
        new File(dir, "saves").mkdirs();
        for (Map.Entry<String, byte[]> f : files.entrySet()) {
            File tmp = new File(dir, f.getKey() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(f.getValue());
            }
            if (!tmp.renameTo(new File(dir, f.getKey()))) throw new IOException("couldn't write " + f.getKey());
        }
        return files.size();
    }

    private static void copy(InputStream in, OutputStream out, int max) throws IOException {
        byte[] buf = new byte[16384];
        long total = 0;
        for (int n; (n = in.read(buf)) > 0; ) {
            if ((total += n) > max) throw new IOException("file too large");
            out.write(buf, 0, n);
        }
    }
}

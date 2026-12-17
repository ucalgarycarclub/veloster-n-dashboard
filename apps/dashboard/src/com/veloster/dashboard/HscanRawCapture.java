package com.veloster.dashboard;

import android.os.Environment;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Raw copy of what the dashboard reads from @hscan_mux, for mapping the Canadian head unit's other functions.
 * Test builds only (the caller limits it to jsn_ca). Writes external-storage/vn-hscan-raw-<wall clock>.bin, at most
 * 4 MB per session and at most MAX_FILES files (delete them to capture again); never writes to the socket.
 * Record: "VNHR" magic once, then per chunk: long elapsedRealtime, long sequence, int length, bytes.
 */
final class HscanRawCapture {
    static final long LIMIT = 4L * 1024 * 1024;
    static final int MAX_FILES = 5;
    private DataOutputStream out;
    private long written;

    static HscanRawCapture open() {
        File root = Environment.getExternalStorageDirectory();
        try {
            if (root == null || !root.isDirectory()) throw new IOException("no external storage: " + root);
            String[] old = root.list();
            int existing = 0;
            if (old != null) for (String n : old) if (n.startsWith("vn-hscan-raw-")) existing++;
            if (existing >= MAX_FILES) {
                android.util.Log.i("VehicleDash", "hscan raw capture skipped: " + existing + " files in " + root);
                return null;
            }
            File file = new File(root, "vn-hscan-raw-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(new java.util.Date()) + ".bin");
            HscanRawCapture c = new HscanRawCapture();
            c.out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file), 16384));
            c.out.writeBytes("VNHR");
            android.util.Log.i("VehicleDash", "hscan raw capture on: " + file.getAbsolutePath());
            return c;
        } catch (IOException e) {
            android.util.Log.w("VehicleDash", "hscan raw capture unavailable in " + root, e);
            return null;
        }
    }

    /** False once the limit is reached or a write fails; the caller then drops this capture. */
    boolean write(byte[] bytes, long time, long sequence) {
        if (out == null) return false;
        try {
            out.writeLong(time); out.writeLong(sequence); out.writeInt(bytes.length); out.write(bytes);
            written += 20 + bytes.length;
            if (written < LIMIT) return true;
        } catch (IOException e) {
            android.util.Log.w("VehicleDash", "hscan raw capture stopped", e);
        }
        close();
        return false;
    }

    void close() {
        if (out == null) return;
        try { out.close(); } catch (IOException ignored) { }
        out = null;
        android.util.Log.i("VehicleDash", "hscan raw capture closed after " + written + " bytes");
    }
}

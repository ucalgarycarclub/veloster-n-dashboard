package com.veloster.dashboard;

import android.os.Environment;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Opt-in raw copy of what the dashboard reads from @hscan_mux, for mapping an unverified head unit's framing.
 * Off unless /sdcard/vn-hscan-capture exists (adb shell touch /sdcard/vn-hscan-capture). Writes only to
 * /sdcard/vn-hscan-raw-<elapsed ms>.bin, at most 4 MB per session; never writes to the socket.
 * Record: "VNHR" magic once, then per chunk: long elapsedRealtime, long sequence, int length, bytes.
 */
final class HscanRawCapture {
    static final long LIMIT = 4L * 1024 * 1024;
    private DataOutputStream out;
    private long written;

    static HscanRawCapture openIfRequested(long now) {
        try {
            File root = Environment.getExternalStorageDirectory();
            if (root == null || !new File(root, "vn-hscan-capture").exists()) return null;
            HscanRawCapture c = new HscanRawCapture();
            c.out = new DataOutputStream(new BufferedOutputStream(
                    new FileOutputStream(new File(root, "vn-hscan-raw-" + now + ".bin")), 16384));
            c.out.writeBytes("VNHR");
            android.util.Log.i("VehicleDash", "hscan raw capture on");
            return c;
        } catch (IOException e) {
            android.util.Log.w("VehicleDash", "hscan raw capture unavailable", e);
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

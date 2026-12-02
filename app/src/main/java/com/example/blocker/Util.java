package com.example.blocker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.util.Base64;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;

final class Util {

    static final String PREFS = "blocker";
    static final String IMAGE = "block_image.jpg";

    private Util() {
    }

    static String randomSalt() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return Base64.encodeToString(b, Base64.NO_WRAP);
    }

    static String hash(String salt, String password) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((salt + password).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) {
                sb.append(String.format("%02x", x));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static int parseColor(String s, int fallback) {
        try {
            return Color.parseColor(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    static void saveImage(Context c, Uri uri) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        int sample = 1;
        while (o.outWidth / sample > 1600 || o.outHeight / sample > 1600) {
            sample *= 2;
        }
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        Bitmap bm;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            bm = BitmapFactory.decodeStream(in, null, o);
        }
        if (bm == null) {
            throw new IOException("decode failed");
        }
        try (FileOutputStream out = new FileOutputStream(new File(c.getFilesDir(), IMAGE))) {
            bm.compress(Bitmap.CompressFormat.JPEG, 90, out);
        }
    }
}

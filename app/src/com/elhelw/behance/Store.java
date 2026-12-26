package com.elhelw.behance;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** Saves downloaded bytes into Pictures/Behance/&lt;project&gt; where the gallery can see them. */
public final class Store {

    private Store() {
    }

    public static Uri save(Activity activity, byte[] data, String name, String mime, String folder) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                return saveToMediaStore(activity, data, name, mime, folder);
            }
            return saveToFile(activity, data, name, mime, folder);
        } catch (Exception error) {
            return null;
        }
    }

    private static Uri saveToMediaStore(Activity activity, byte[] data, String name, String mime, String folder)
            throws Exception {
        ContentResolver resolver = activity.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Images.Media.MIME_TYPE, mime);
        values.put(MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/Behance/" + folder);
        values.put(MediaStore.Images.Media.IS_PENDING, 1);

        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            return null;
        }
        OutputStream stream = resolver.openOutputStream(uri);
        if (stream == null) {
            return null;
        }
        stream.write(data);
        stream.close();

        ContentValues done = new ContentValues();
        done.put(MediaStore.Images.Media.IS_PENDING, 0);
        resolver.update(uri, done, null, null);
        return uri;
    }

    private static Uri saveToFile(Activity activity, byte[] data, String name, String mime, String folder)
            throws Exception {
        File dir = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Behance/" + folder);
        if (!dir.exists() && !dir.mkdirs()) {
            return null;
        }
        File file = new File(dir, name);
        FileOutputStream stream = new FileOutputStream(file);
        stream.write(data);
        stream.close();
        MediaScannerConnection.scanFile(activity, new String[]{file.getAbsolutePath()},
                new String[]{mime}, null);
        return Uri.fromFile(file);
    }
}

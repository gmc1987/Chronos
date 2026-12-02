package com.gmc1987.chronos.mobile.core.common;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;

/** Coordinates the platform document picker and camera. */
public final class DocumentPicker {
    private static final int OPEN_REQUEST = 4811;
    private static final int SAVE_REQUEST = 4812;
    private static final int CAMERA_REQUEST = 4813;
    private Consumer<File> cameraCallback;
    private File cameraFile;
    private Consumer<Uri> openCallback;
    private Consumer<Uri> saveCallback;

    public void open(Activity activity, Consumer<Uri> callback) {
        openCallback = callback;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        activity.startActivityForResult(intent, OPEN_REQUEST);
    }

    public void openImage(Activity activity, Consumer<Uri> callback) {
        openCallback = callback;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*");
        activity.startActivityForResult(intent, OPEN_REQUEST);
    }

    public void takePhoto(Activity activity, Consumer<File> callback) {
        try {
            File directory = new File(activity.getCacheDir(), "asset-intake");
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new IOException("无法创建照片缓存");
            }
            cameraFile = File.createTempFile("intake-", ".jpg", directory);
            Uri output = FileProvider.getUriForFile(activity, activity.getPackageName() + ".asset-intake-photos", cameraFile);
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    .putExtra(MediaStore.EXTRA_OUTPUT, output)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("asset-intake", output));
            cameraCallback = callback;
            activity.startActivityForResult(intent, CAMERA_REQUEST);
        } catch (IOException | android.content.ActivityNotFoundException | SecurityException error) {
            cameraCallback = null;
            if (cameraFile != null) cameraFile.delete();
            cameraFile = null;
            android.widget.Toast.makeText(activity, "无法打开相机，请从相册选择", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    public void create(Activity activity, String fileName, String mimeType, Consumer<Uri> callback) {
        saveCallback = callback;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mimeType == null || mimeType.isEmpty() ? "application/octet-stream" : mimeType)
                .putExtra(Intent.EXTRA_TITLE, fileName);
        activity.startActivityForResult(intent, SAVE_REQUEST);
    }

    public boolean handle(int requestCode, int resultCode, Intent data) {
        if (requestCode == CAMERA_REQUEST) {
            Consumer<File> callback = cameraCallback;
            File file = cameraFile;
            cameraCallback = null;
            cameraFile = null;
            if (file != null && callback != null && resultCode == Activity.RESULT_OK) {
                callback.accept(file);
            } else if (file != null) {
                file.delete();
            }
            return true;
        }
        Consumer<Uri> callback;
        if (requestCode == OPEN_REQUEST) {
            callback = openCallback;
            openCallback = null;
        } else if (requestCode == SAVE_REQUEST) {
            callback = saveCallback;
            saveCallback = null;
        } else {
            return false;
        }
        if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null
                && callback != null) callback.accept(data.getData());
        return true;
    }
}

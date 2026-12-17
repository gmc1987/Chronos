package com.gmc1987.chronos.mobile.core.common;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.net.Uri;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.os.Build;
import java.io.InputStream;

public final class PhotoImages {
    private PhotoImages() { }

    public static Bitmap decode(ContentResolver resolver, Uri uri) throws Exception {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri),
                    (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int width = info.getSize().getWidth();
                        int height = info.getSize().getHeight();
                        float scale = 2600f / Math.max(width, height);
                        if (scale < 1) {
                            decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
                        }
                    });
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream stream = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, bounds);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 2600) options.inSampleSize *= 2;
        Bitmap image;
        try (InputStream stream = resolver.openInputStream(uri)) {
            image = BitmapFactory.decodeStream(stream, null, options);
            if (image == null) throw new IllegalArgumentException("无法读取照片");
        }
        try (InputStream stream = resolver.openInputStream(uri)) {
            ExifInterface exif = new ExifInterface(stream);
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            Matrix transform = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: transform.setScale(-1, 1); break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL: transform.setScale(1, -1); break;
                case ExifInterface.ORIENTATION_ROTATE_90: transform.setRotate(90); break;
                case ExifInterface.ORIENTATION_ROTATE_180: transform.setRotate(180); break;
                case ExifInterface.ORIENTATION_ROTATE_270: transform.setRotate(270); break;
                case ExifInterface.ORIENTATION_TRANSPOSE:
                    transform.setScale(-1, 1);
                    transform.postRotate(270);
                    break;
                case ExifInterface.ORIENTATION_TRANSVERSE:
                    transform.setScale(-1, 1);
                    transform.postRotate(90);
                    break;
                default: break;
            }
            return transform.isIdentity() ? image
                    : Bitmap.createBitmap(image, 0, 0, image.getWidth(), image.getHeight(), transform, true);
        } catch (java.io.IOException unsupportedExif) {
            return image;
        }
    }
}

package com.gmc1987.chronos.mobile.feature.assetintake;

import android.graphics.Bitmap;
import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** On-device OCR for equipment labels. No photographed asset text leaves the device. */
final class AssetLabelOcr {
    private static final String SERIAL = "S\\h*[/._-]?\\h*N\\.?|SERIAL(?:\\h*(?:NUMBER|NO\\.?))?|(?:设备)?序列号";
    private static final String BRAND = "BRAND|品牌";
    private static final String MODEL = "MODEL(?:\\h*(?:NUMBER|NO\\.?))?|型号";
    private static final String SPECIFICATION = "SPEC(?:IFICATION)?\\.?|规格|配置";
    private static final String ALL_LABELS = SERIAL + "|" + BRAND + "|" + MODEL + "|" + SPECIFICATION;
    static final class Result {
        final String serialNumber;
        final String brand;
        final String modelName;
        final String specification;

        Result(String serialNumber, String brand, String modelName, String specification) {
            this.serialNumber = serialNumber;
            this.brand = brand;
            this.modelName = modelName;
            this.specification = specification;
        }

        boolean hasValue() {
            return !serialNumber.isEmpty() || !brand.isEmpty() || !modelName.isEmpty() || !specification.isEmpty();
        }
    }

    private AssetLabelOcr() { }

    static void recognize(Bitmap bitmap, OnSuccessListener<Result> success, OnFailureListener failure) {
        InputImage image = InputImage.fromBitmap(bitmap, 0);
        TextRecognizer latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        TextRecognizer chineseRecognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        Task<Text> latin = latinRecognizer.process(image).addOnCompleteListener(task -> latinRecognizer.close());
        Task<Text> chinese = chineseRecognizer.process(image).addOnCompleteListener(task -> chineseRecognizer.close());
        Tasks.whenAllComplete(latin, chinese).addOnSuccessListener(tasks -> {
            if (!latin.isSuccessful() && !chinese.isSuccessful()) {
                Exception error = latin.getException();
                failure.onFailure(error == null ? new IllegalStateException("铭牌识别中断") : error);
                return;
            }
            Result en = parse(latin.isSuccessful() ? latin.getResult().getText() : "");
            Result zh = parse(chinese.isSuccessful() ? chinese.getResult().getText() : "");
            success.onSuccess(new Result(prefer(en.serialNumber, zh.serialNumber), prefer(zh.brand, en.brand),
                    prefer(zh.modelName, en.modelName), prefer(zh.specification, en.specification)));
        });
    }

    static Result parse(String text) {
        String serial = field(text, SERIAL);
        if (!serial.matches("[A-Za-z0-9][A-Za-z0-9._/\\-]{0,127}")) serial = "";
        return new Result(serial, field(text, BRAND), field(text, MODEL), field(text, SPECIFICATION));
    }

    private static String field(String text, String labels) {
        Pattern pattern = Pattern.compile("(?i)(?:^|\\h)(?:" + labels + ")(?:\\h*[:：#]\\h*|\\h+|$)");
        Pattern nextLabel = Pattern.compile("(?i)(?:^|\\h)(?:" + ALL_LABELS + ")\\h*[:：#]");
        String[] lines = text.split("\\r?\\n");
        for (int index = 0; index < lines.length; index++) {
            Matcher match = pattern.matcher(lines[index]);
            if (!match.find()) continue;
            String value = lines[index].substring(match.end()).trim();
            if (value.isEmpty() && index + 1 < lines.length && !lines[index + 1].contains(":")
                    && !lines[index + 1].contains("：")) {
                value = lines[index + 1].trim();
            }
            Matcher next = nextLabel.matcher(value);
            if (next.find()) value = value.substring(0, next.start()).trim();
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private static String prefer(String first, String second) {
        return first.isEmpty() ? second : first;
    }
}

package com.gmc1987.chronos.mobile.feature.assetintake;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.AdapterView;
import android.view.Gravity;
import android.view.View;
import com.gmc1987.chronos.mobile.MainActivity;
import com.gmc1987.chronos.mobile.core.common.AsyncRunner;
import com.gmc1987.chronos.mobile.core.common.ScreenHost;
import com.gmc1987.chronos.mobile.core.common.UiKit;
import com.gmc1987.chronos.mobile.core.common.ErrorMessages;
import com.gmc1987.chronos.mobile.core.network.HttpClient;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AssetIntakeScreen {
    private static final class Option {
        final String id;
        final String label;

        Option(String id, String label) {
            this.id = id;
            this.label = label;
        }

        @Override public String toString() { return label; }
    }

    private static final class Options {
        final List<Option> organizations;
        final List<Option> categories;
        final List<Option> sources;

        Options(List<Option> organizations, List<Option> categories, List<Option> sources) {
            this.organizations = organizations;
            this.categories = categories;
            this.sources = sources;
        }
    }

    private static final class Venues {
        final List<Option> options;
        final int pages;

        Venues(List<Option> options, int pages) {
            this.options = options;
            this.pages = pages;
        }
    }

    private final MainActivity activity;
    private final UiKit ui;
    private final AsyncRunner async;
    private final ScreenHost host;
    private final HttpClient http;
    private final Runnable back;
    private final String clientKey = UUID.randomUUID().toString();
    private Bitmap photo;
    private int recognitionVersion;
    private Option place;
    private int page;
    private int venueVersion;

    public AssetIntakeScreen(Activity activity, UiKit ui, AsyncRunner async, ScreenHost host, HttpClient http, Runnable back) {
        this.activity = (MainActivity) activity;
        this.ui = ui;
        this.async = async;
        this.host = host;
        this.http = http;
        this.back = back;
    }

    public void show() {
        host.setBackAction(back);
        LinearLayout screen = ui.vertical();
        screen.setBackgroundColor(UiKit.BACKGROUND);
        LinearLayout navigation = ui.horizontal();
        navigation.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        Button backButton = ui.textAction("‹ 返回");
        backButton.setOnClickListener(button -> {
            host.setBackAction(null);
            back.run();
        });
        navigation.addView(backButton, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(48)));
        TextView title = ui.label("拍照批量入库", 20, UiKit.TEXT, true);
        title.setGravity(Gravity.CENTER);
        navigation.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        navigation.addView(new View(activity), new LinearLayout.LayoutParams(ui.dp(64), 1));
        screen.addView(navigation, new LinearLayout.LayoutParams(-1, ui.dp(52)));

        LinearLayout view = ui.vertical();
        view.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(28));

        Spinner org = spinner(view, "选择所属机构");
        EditText name = ui.input("资产名称", false);
        view.addView(name);
        view.addView(ui.label("设备铭牌识别（可修改）", 16, UiKit.TEXT, true));
        TextView ocrHint = ui.label("拍摄设备铭牌后，将自动识别序列号、品牌、型号和规格。", 13, UiKit.MUTED, false);
        view.addView(ocrHint);
        EditText serialNumber = ui.input("设备序列号", false);
        serialNumber.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        view.addView(serialNumber);
        EditText brand = ui.input("品牌", false);
        view.addView(brand);
        EditText modelName = ui.input("型号", false);
        view.addView(modelName);
        EditText specification = ui.input("规格", false);
        view.addView(specification);
        Spinner category = spinner(view, "选择资产类型");
        Spinner source = spinner(view, "选择资产来源");
        EditText quantity = ui.input("资产数量（1 至 50 件）", false);
        quantity.setInputType(InputType.TYPE_CLASS_NUMBER);
        quantity.setText("1");
        view.addView(quantity);
        EditText reason = ui.multilineInput("入库说明", 3);
        view.addView(reason);
        TextView selectedVenue = new TextView(activity);
        selectedVenue.setText("请选择存放场地");
        view.addView(selectedVenue);
        EditText venueQuery = ui.input("搜索场地", false);
        view.addView(venueQuery);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        view.addView(list);
        Runnable searchVenues = () -> {
            page = 0;
            venues(option(org), venueQuery.getText().toString().trim(), list, selectedVenue);
        };
        ui.onInputChanged(venueQuery, () -> {
            venueQuery.removeCallbacks(searchVenues);
            venueVersion++;
            list.removeAllViews();
            venueQuery.postDelayed(searchVenues, 250);
        });
        org.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View item, int position, long id) {
                place = null;
                selectedVenue.setText("请选择存放场地");
                venueQuery.removeCallbacks(searchVenues);
                searchVenues.run();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });

        ImageView preview = new ImageView(activity);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight((int) (180 * activity.getResources().getDisplayMetrics().density));
        LinearLayout photoActions = ui.horizontal();
        Button camera = ui.textAction("拍摄资产照片");
        camera.setOnClickListener(button -> activity.withCameraPermission(() -> activity.documentPicker()
                .takePhoto(activity, file -> async.run(() -> {
                    try {
                        return image(Uri.fromFile(file));
                    } finally {
                        file.delete();
                    }
                }, image -> applyPhoto(image, preview, serialNumber, brand, modelName, specification, ocrHint), this::showError))));
        photoActions.addView(camera, new LinearLayout.LayoutParams(0, -1, 1));
        Button album = ui.textAction("从相册选择");
        album.setOnClickListener(button -> activity.documentPicker().openImage(activity, uri ->
                async.run(() -> image(uri), image -> applyPhoto(image, preview, serialNumber, brand, modelName, specification, ocrHint), this::showError)));
        photoActions.addView(album, new LinearLayout.LayoutParams(0, -1, 1));
        Button recognize = ui.textAction("识别照片中的铭牌");
        recognize.setOnClickListener(button -> {
            if (photo == null) {
                android.widget.Toast.makeText(activity, "请先拍摄或选择资产照片", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            recognize(photo, serialNumber, brand, modelName, specification, ocrHint);
        });
        photoActions.addView(recognize, new LinearLayout.LayoutParams(0, -1, 1.3f));
        view.addView(photoActions, new LinearLayout.LayoutParams(-1, ui.dp(56)));
        view.addView(preview);
        Button submit = ui.primaryButton("提交入库审核");
        submit.setOnClickListener(button -> {
            String count = quantity.getText().toString();
            String assetName = name.getText().toString().trim();
            String serial = serialNumber.getText().toString().trim();
            String description = reason.getText().toString().trim();
            Option organization = option(org);
            Option kind = option(category);
            Option origin = option(source);
            Bitmap image = photo;
            if (assetName.isEmpty() || description.isEmpty() || place == null || image == null || organization.id.isEmpty()
                    || kind.id.isEmpty() || origin.id.isEmpty() || !count.matches("[1-9]|[1-4][0-9]|50")) {
                android.widget.Toast.makeText(activity, "请填齐信息、拍摄照片并录入 1 至 50 件", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            if (!serial.isEmpty() && !"1".equals(count)) {
                android.widget.Toast.makeText(activity, "设备序列号对应单台资产，请将数量设为 1", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            Map<String, String> fields = new HashMap<>();
            fields.put("organizationId", organization.id);
            fields.put("venueId", place.id);
            fields.put("clientKey", clientKey);
            fields.put("assetName", assetName);
            fields.put("category", kind.id);
            fields.put("source", origin.id);
            fields.put("reason", description);
            fields.put("quantity", count);
            fields.put("serialNumber", serial);
            fields.put("brand", brand.getText().toString().trim());
            fields.put("modelName", modelName.getText().toString().trim());
            fields.put("specification", specification.getText().toString().trim());
            submit.setEnabled(false);
            async.run(() -> {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                image.compress(Bitmap.CompressFormat.JPEG, 70, bytes);
                return http.uploadMultipart("/portal/facility/asset-intake", "intake.jpg", "image/jpeg", bytes.toByteArray(), fields);
            }, response -> {
                submit.setText("已提交入库审核");
                android.widget.Toast.makeText(activity, "审核通过后生成资产卡片", android.widget.Toast.LENGTH_LONG).show();
                back.run();
            }, error -> { submit.setEnabled(true); showError(error); });
        });
        view.addView(submit);
        screen.addView(ui.scroll(view), new LinearLayout.LayoutParams(-1, 0, 1));
        host.show(screen);
        async.run(() -> new Options(options(http.get("/admin/organizations/options").getJSONArray("data"), "id", "organizationName", false),
                dictionary("FACILITY_ASSET_TYPE"), dictionary("FACILITY_ASSET_SOURCE")),
                data -> {
                    adapt(org, "选择所属机构", data.organizations);
                    if (data.organizations.size() == 1) org.setSelection(1);
                    adapt(category, "选择资产类型", data.categories);
                    adapt(source, "选择资产来源", data.sources);
                }, this::showError);
    }

    private Bitmap image(Uri uri) throws Exception {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(activity.getContentResolver(), uri),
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
        try (InputStream stream = activity.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, bounds);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 2600) options.inSampleSize *= 2;
        Bitmap image;
        try (InputStream stream = activity.getContentResolver().openInputStream(uri)) {
            image = BitmapFactory.decodeStream(stream, null, options);
            if (image == null) throw new IllegalArgumentException("无法读取照片");
        }
        try (InputStream stream = activity.getContentResolver().openInputStream(uri)) {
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

    private void applyPhoto(Bitmap image, ImageView preview, EditText serialNumber, EditText brand,
                            EditText modelName, EditText specification, TextView hint) {
        photo = image;
        preview.setImageBitmap(image);
        recognize(image, serialNumber, brand, modelName, specification, hint);
    }

    private void recognize(Bitmap image, EditText serialNumber, EditText brand, EditText modelName,
                           EditText specification, TextView hint) {
        int version = ++recognitionVersion;
        hint.setText("正在识别设备铭牌…");
        AssetLabelOcr.recognize(image, result -> {
            if (version != recognitionVersion) return;
            if (!result.serialNumber.isEmpty()) serialNumber.setText(result.serialNumber);
            if (!result.brand.isEmpty()) brand.setText(result.brand);
            if (!result.modelName.isEmpty()) modelName.setText(result.modelName);
            if (!result.specification.isEmpty()) specification.setText(result.specification);
            hint.setText(result.hasValue() ? "已填入可识别字段，请核对后提交。" : "未识别到明确字段，可手动填写。" );
        }, error -> {
            if (version == recognitionVersion) hint.setText("铭牌识别失败，请手动填写或重新拍摄。");
        });
    }

    private void venues(Option org, String query, LinearLayout list, TextView selected) {
        int version = ++venueVersion;
        list.removeAllViews();
        if (org.id.isEmpty()) return;
        String path = "/admin/facility/governance/assets/directory-options?kind=VENUE&size=10&page=" + page
                + "&organizationId=" + Uri.encode(org.id) + "&keyword=" + Uri.encode(query);
        async.run(() -> {
            JSONObject data = http.get(path).getJSONObject("data");
            return new Venues(options(data.getJSONArray("content"), "id", "name", false), data.getInt("totalPages"));
        }, data -> {
            if (version != venueVersion) return;
            if (data.options.isEmpty()) list.addView(ui.label("没有匹配的场地", 14, UiKit.MUTED, false));
            for (Option item : data.options) {
                Button select = ui.textAction(item.label);
                select.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                select.setOnClickListener(button -> {
                    place = item;
                    selected.setText(item.label);
                });
                list.addView(select, new LinearLayout.LayoutParams(-1, -2));
            }
            if (page > 0) {
                Button previous = ui.textAction("上一页");
                previous.setOnClickListener(button -> { page--; venues(org, query, list, selected); });
                list.addView(previous);
            }
            if (page + 1 < data.pages) {
                Button next = ui.textAction("下一页");
                next.setOnClickListener(button -> { page++; venues(org, query, list, selected); });
                list.addView(next);
            }
        }, error -> { if (version == venueVersion) showError(error); });
    }

    private List<Option> dictionary(String code) throws Exception {
        return options(http.get("/dicts/list?dictCode=" + code).getJSONArray("data"), "dictValue", "dictName", true);
    }

    private List<Option> options(JSONArray rows, String key, String label, boolean filter) throws Exception {
        List<Option> result = new ArrayList<Option>();
        for (int index = 0; index < rows.length(); index++) {
            JSONObject row = rows.getJSONObject(index);
            if (!filter || row.optInt("status") == 1) result.add(new Option(row.getString(key), row.getString(label)));
        }
        return result;
    }

    private Spinner spinner(LinearLayout group, String prompt) {
        Spinner field = new Spinner(activity);
        adapt(field, prompt, Collections.emptyList());
        group.addView(field);
        return field;
    }

    private void adapt(Spinner spinner, String placeholder, List<Option> options) {
        List<Option> values = new ArrayList<Option>();
        values.add(new Option("", placeholder));
        values.addAll(options);
        spinner.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, values));
    }

    private Option option(Spinner spinner) { return (Option) spinner.getSelectedItem(); }

    private void showError(Exception error) {
        android.widget.Toast.makeText(activity, ErrorMessages.display(error, "操作失败"), android.widget.Toast.LENGTH_LONG).show();
    }
}

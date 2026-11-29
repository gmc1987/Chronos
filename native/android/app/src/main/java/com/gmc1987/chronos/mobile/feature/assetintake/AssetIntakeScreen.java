package com.gmc1987.chronos.mobile.feature.assetintake;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.AdapterView;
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
        LinearLayout view = ui.page("拍照批量入库");
        Button backButton = ui.navigationButton("‹ 返回");
        backButton.setOnClickListener(button -> back.run());
        view.addView(backButton);

        Spinner org = spinner(view, "选择所属机构");
        EditText name = ui.input("资产名称", false);
        view.addView(name);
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
        Button find = ui.secondaryButton("查询场地");
        view.addView(find);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        view.addView(list);
        find.setOnClickListener(button -> {
            page = 0;
            venues(option(org), venueQuery.getText().toString(), list, selectedVenue);
        });
        org.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View item, int position, long id) {
                page = 0;
                place = null;
                selectedVenue.setText("请选择存放场地");
                venues(option(org), venueQuery.getText().toString(), list, selectedVenue);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });

        ImageView preview = new ImageView(activity);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight((int) (180 * activity.getResources().getDisplayMetrics().density));
        Button camera = ui.secondaryButton("拍摄资产照片");
        camera.setOnClickListener(button -> activity.withCameraPermission(() -> activity.documentPicker()
                .takePhoto(activity, image -> { photo = image; preview.setImageBitmap(image); })));
        view.addView(camera);
        Button album = ui.secondaryButton("从相册选择");
        album.setOnClickListener(button -> activity.documentPicker().openImage(activity, uri ->
                async.run(() -> image(uri), image -> { photo = image; preview.setImageBitmap(image); }, this::showError)));
        view.addView(album);
        view.addView(preview);
        Button submit = ui.primaryButton("提交入库审核");
        submit.setOnClickListener(button -> {
            String count = quantity.getText().toString();
            String assetName = name.getText().toString().trim();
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
            Map<String, String> fields = new HashMap<>();
            fields.put("organizationId", organization.id);
            fields.put("venueId", place.id);
            fields.put("clientKey", clientKey);
            fields.put("assetName", assetName);
            fields.put("category", kind.id);
            fields.put("source", origin.id);
            fields.put("reason", description);
            fields.put("quantity", count);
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
        host.show(ui.scroll(view));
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
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream stream = activity.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, bounds);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 2000) options.inSampleSize *= 2;
        try (InputStream stream = activity.getContentResolver().openInputStream(uri)) {
            Bitmap image = BitmapFactory.decodeStream(stream, null, options);
            if (image == null) throw new IllegalArgumentException("无法读取照片");
            return image;
        }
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
            for (Option item : data.options) {
                Button select = ui.secondaryButton(item.label);
                select.setOnClickListener(button -> { place = item; selected.setText(item.label); });
                list.addView(select);
            }
            if (page > 0) {
                Button previous = ui.secondaryButton("上一页");
                previous.setOnClickListener(button -> { page--; venues(org, query, list, selected); });
                list.addView(previous);
            }
            if (page + 1 < data.pages) {
                Button next = ui.secondaryButton("下一页");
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

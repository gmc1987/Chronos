package com.gmc1987.chronos.mobile.feature.repair;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;
import com.gmc1987.chronos.mobile.MainActivity;
import com.gmc1987.chronos.mobile.core.common.AsyncRunner;
import com.gmc1987.chronos.mobile.core.common.ErrorMessages;
import com.gmc1987.chronos.mobile.core.common.PhotoImages;
import com.gmc1987.chronos.mobile.core.common.ScreenHost;
import com.gmc1987.chronos.mobile.core.common.UiKit;
import com.gmc1987.chronos.mobile.core.network.HttpClient;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Native repair form with mandatory photo upload. */
public final class RepairFormScreen {
    private static final String[] CATEGORIES = {"ELECTRICAL", "WATER", "NETWORK", "HVAC", "FURNITURE", "SECURITY", "OTHER"};
    private static final String[] URGENCIES = {"NORMAL", "URGENT", "CRITICAL"};
    private final MainActivity activity;
    private final UiKit ui;
    private final AsyncRunner async;
    private final ScreenHost host;
    private final HttpClient http;
    private final Runnable back;
    private Bitmap photo;
    private boolean decodingPhoto;

    public RepairFormScreen(Activity activity, UiKit ui, AsyncRunner async, ScreenHost host, HttpClient http, Runnable back) {
        this.activity = (MainActivity) activity;
        this.ui = ui;
        this.async = async;
        this.host = host;
        this.http = http;
        this.back = back;
    }

    public void show() {
        LinearLayout page = ui.vertical();
        EditText title = ui.input("故障标题", false);
        EditText location = ui.input("故障位置", false);
        EditText description = ui.multilineInput("详细描述", 4);
        Spinner category = spinner("电气", "给排水", "网络", "空调", "家具", "安防", "其他");
        Spinner urgency = spinner("普通", "紧急", "重大");
        Spinner organization = spinner("正在加载报修机构…");
        organization.setEnabled(false);
        List<String> organizationIds = new ArrayList<>();
        Button retryOrganizations = ui.textAction("重新加载报修机构");
        retryOrganizations.setVisibility(View.GONE);
        page.addView(ui.label("故障信息", 14, UiKit.MUTED, true));
        LinearLayout fault = ui.insetGroup();
        fault.addView(ui.label("报修机构", 14, UiKit.TEXT, false));
        fault.addView(organization, new LinearLayout.LayoutParams(-1, ui.dp(44)));
        fault.addView(retryOrganizations);
        fault.addView(title);
        fault.addView(ui.label("故障分类", 14, UiKit.TEXT, false));
        fault.addView(category);
        fault.addView(ui.label("紧急程度", 14, UiKit.TEXT, false));
        fault.addView(urgency);
        fault.addView(location);
        fault.addView(description);
        page.addView(fault);

        page.addView(ui.label("联系信息", 14, UiKit.MUTED, true));
        LinearLayout contactGroup = ui.insetGroup();
        EditText contact = ui.input("联系人", false);
        EditText phone = ui.input("联系电话", false);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        contactGroup.addView(contact);
        contactGroup.addView(phone);
        page.addView(contactGroup);
        page.addView(ui.label("故障照片", 14, UiKit.MUTED, true));
        page.addView(photoGroup());

        Button submit = ui.textAction("提交");
        submit.setOnClickListener(v -> {
            int index = organization.getSelectedItemPosition();
            if (index < 0 || index >= organizationIds.size() || organizationIds.get(index).isEmpty()) {
                toast("请先选择报修机构");
                return;
            }
            submit(submit, text(title), text(location), text(description),
                    CATEGORIES[category.getSelectedItemPosition()], URGENCIES[urgency.getSelectedItemPosition()],
                    text(contact), text(phone), organizationIds.get(index));
        });
        ui.showNavigationScreen(host, "提交报修", back, submit, page);
        retryOrganizations.setOnClickListener(v -> loadOrganizations(organization, organizationIds, submit, retryOrganizations));
        loadOrganizations(organization, organizationIds, submit, retryOrganizations);
    }

    private void loadOrganizations(Spinner picker, List<String> ids, Button submit, Button retry) {
        retry.setVisibility(View.GONE);
        submit.setEnabled(false);
        async.run(() -> http.get("/portal/facility/repair-organizations").getJSONArray("data"), options -> {
            if (!picker.isAttachedToWindow()) return;
            ids.clear();
            List<String> names = new ArrayList<>();
            if (options.length() > 1) {
                ids.add("");
                names.add("请选择报修机构");
            }
            for (int index = 0; index < options.length(); index++) {
                JSONObject option = options.optJSONObject(index);
                if (option == null) continue;
                ids.add(option.optString("id"));
                names.add(option.optString("name"));
            }
            if (ids.isEmpty()) {
                names.add("暂无可用报修机构");
                retry.setVisibility(View.VISIBLE);
                toast("当前账号没有有效的报修机构，请联系管理员核实账号归属和任职");
            }
            picker.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, names));
            picker.setEnabled(ids.size() > 1);
            submit.setEnabled(!ids.isEmpty());
        }, error -> {
            if (!retry.isAttachedToWindow()) return;
            retry.setVisibility(View.VISIBLE);
            toast(ErrorMessages.display(error, "报修机构加载失败"));
        });
    }

    private LinearLayout photoGroup() {
        LinearLayout group = ui.insetGroup();
        ImageView preview = new ImageView(activity);
        preview.setContentDescription("故障照片预览");
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(ui.dp(180));
        preview.setVisibility(View.GONE);

        LinearLayout actions = ui.horizontal();
        Button camera = ui.textAction("拍摄故障照片");
        Button album = ui.textAction("从相册选择");
        camera.setOnClickListener(v -> activity.withCameraPermission(() -> activity.documentPicker()
                .takePhoto(activity, file -> loadPhoto(preview, camera, album, () -> {
                    try {
                        return PhotoImages.decode(activity.getContentResolver(), Uri.fromFile(file));
                    } finally {
                        file.delete();
                    }
                }))));
        album.setOnClickListener(v -> activity.documentPicker().openImage(activity, uri ->
                loadPhoto(preview, camera, album, () -> PhotoImages.decode(activity.getContentResolver(), uri))));
        actions.addView(camera, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        actions.addView(album, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        group.addView(actions);
        group.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        return group;
    }

    private void loadPhoto(ImageView preview, Button camera, Button album, AsyncRunner.Work<Bitmap> read) {
        decodingPhoto = true;
        camera.setEnabled(false);
        album.setEnabled(false);
        Runnable finish = () -> {
            decodingPhoto = false;
            camera.setEnabled(true);
            album.setEnabled(true);
        };
        async.run(read, image -> {
            finish.run();
            if (!preview.isAttachedToWindow()) return;
            photo = image;
            preview.setImageBitmap(image);
            preview.setVisibility(View.VISIBLE);
        }, error -> {
            finish.run();
            if (camera.isAttachedToWindow()) toast(ErrorMessages.display(error, "无法读取故障照片"));
        });
    }

    private void submit(Button button, String title, String location, String description, String category,
                        String urgency, String contact, String phone, String organizationId) {
        if (decodingPhoto) {
            toast("正在读取照片，请稍后提交");
            return;
        }
        Bitmap selectedPhoto = photo;
        if (title.isEmpty() || location.isEmpty() || description.isEmpty() || selectedPhoto == null) {
            toast("请完整填写故障信息并拍摄或选择照片");
            return;
        }
        button.setEnabled(false);
        async.run(() -> {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (!selectedPhoto.compress(Bitmap.CompressFormat.JPEG, 90, output)) {
                throw new IOException("无法编码故障照片");
            }
            JSONObject upload = http.upload("/files?businessType=WORKFLOW_FORM_DRAFT", "repair.jpg",
                    "image/jpeg", output.toByteArray());
            String fileId = upload.getJSONObject("data").getString("id");
            JSONObject body = new JSONObject()
                    .put("organizationId", organizationId)
                    .put("title", title)
                    .put("category", category)
                    .put("description", description)
                    .put("location", location)
                    .put("urgency", urgency)
                    .put("contactName", contact)
                    .put("contactPhone", phone)
                    .put("dispatchMode", "AUTO")
                    .put("reportFileIds", new JSONArray().put(fileId));
            return http.post("/portal/facility/repair-orders", body, true);
        }, ignored -> {
            if (!button.isAttachedToWindow()) return;
            toast("报修提交成功");
            back.run();
        }, error -> {
            button.setEnabled(true);
            if (button.isAttachedToWindow()) toast(ErrorMessages.display(error, "报修提交失败"));
        });
    }

    private Spinner spinner(String... labels) {
        Spinner spinner = new Spinner(activity);
        spinner.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, labels));
        return spinner;
    }

    private static String text(EditText field) {
        return field.getText().toString().trim();
    }

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }
}

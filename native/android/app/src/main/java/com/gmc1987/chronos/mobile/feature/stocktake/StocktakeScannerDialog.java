package com.gmc1987.chronos.mobile.feature.stocktake;

import android.app.Activity;
import android.app.Dialog;
import android.hardware.Camera;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import com.gmc1987.chronos.mobile.core.common.AsyncRunner;
import com.gmc1987.chronos.mobile.core.common.ErrorMessages;
import com.gmc1987.chronos.mobile.core.common.UiKit;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.json.JSONObject;

@SuppressWarnings("deprecation")
final class StocktakeScannerDialog implements SurfaceHolder.Callback {
    private static final String[] RESULTS = {"IN_USE", "DAMAGED", "OTHER"};
    private final Activity activity;
    private final UiKit ui;
    private final AsyncRunner async;
    private final StocktakeApi api;
    private final String groupId;
    private final Runnable finish;
    private Dialog dialog;
    private SurfaceView preview;
    private Camera camera;
    private TextView status;
    private LinearLayout resultForm;
    private Spinner result;
    private EditText note;
    private Button save;
    private String token;
    private String previousToken;
    private boolean busy;

    StocktakeScannerDialog(Activity activity, UiKit ui, AsyncRunner async, StocktakeApi api, String groupId, Runnable finish) {
        this.activity = activity;
        this.ui = ui;
        this.async = async;
        this.api = api;
        this.groupId = groupId;
        this.finish = finish;
    }

    void show() {
        dialog = new Dialog(activity);
        LinearLayout layout = ui.page("连续扫码盘点");
        Button close = ui.navigationButton("结束扫码");
        close.setOnClickListener(v -> dialog.dismiss());
        layout.addView(close);
        preview = new SurfaceView(activity);
        preview.getHolder().addCallback(this);
        layout.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(260)));
        status = ui.label("请对准资产二维码", 16, UiKit.TEXT, false);
        layout.addView(status);
        resultForm = ui.vertical();
        resultForm.setVisibility(View.GONE);
        result = new Spinner(activity);
        result.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, new String[]{"在用", "损坏", "其他"}));
        resultForm.addView(result);
        note = ui.input("备注（损坏或其他时必填）", false);
        resultForm.addView(note);
        save = ui.primaryButton("保存并继续扫码");
        save.setOnClickListener(v -> save());
        resultForm.addView(save);
        layout.addView(resultForm);
        dialog.setContentView(ui.scroll(layout));
        dialog.setOnDismissListener(d -> { release(); finish.run(); });
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        try {
            int index = backCamera();
            if (index < 0) throw new IllegalStateException("没有可用的后置摄像头");
            camera = Camera.open(index);
            Camera.CameraInfo info = new Camera.CameraInfo();
            Camera.getCameraInfo(index, info);
            int rotation = activity.getWindowManager().getDefaultDisplay().getRotation();
            int screenDegrees = rotation == Surface.ROTATION_90 ? 90 : rotation == Surface.ROTATION_180 ? 180 : rotation == Surface.ROTATION_270 ? 270 : 0;
            camera.setDisplayOrientation((info.orientation - screenDegrees + 360) % 360);
            Camera.Parameters parameters = camera.getParameters();
            if (parameters.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                camera.setParameters(parameters);
            }
            camera.setPreviewDisplay(holder);
            camera.startPreview();
            requestFrame();
        } catch (Exception error) {
            release();
            status.setText("无法启动相机：" + ErrorMessages.display(error, "请检查摄像头权限"));
        }
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { }
    @Override public void surfaceDestroyed(SurfaceHolder holder) { release(); }

    private void requestFrame() {
        if (camera == null || token != null || busy) return;
        camera.setOneShotPreviewCallback((pixels, activeCamera) -> {
            if (camera != activeCamera || busy || token != null) return;
            Camera.Size size = activeCamera.getParameters().getPreviewSize();
            async.run(() -> decode(pixels, size.width, size.height), found -> {
                if (!dialog.isShowing() || camera != activeCamera) return;
                if (found == null) previousToken = null;
                if (found != null && !found.equals(previousToken)) {
                    previousToken = found;
                    identify(found);
                } else preview.postDelayed(this::requestFrame, 130);
            }, error -> preview.postDelayed(this::requestFrame, 200));
        });
    }

    private String decode(byte[] pixels, int width, int height) {
        PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(pixels, width, height, 0, 0, width, height, false);
        try { return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText(); }
        catch (ReaderException ignored) { return null; }
    }

    private void identify(String code) {
        busy = true;
        status.setText("正在核验二维码…");
        async.run(() -> api.action(groupId, "scan", new JSONObject().put("qrToken", code)).getJSONObject("data"), asset -> {
            if (!dialog.isShowing()) return;
            busy = false;
            token = code;
            status.setText(asset.optString("asset_code") + " · " + asset.optString("asset_name"));
            result.setSelection(0);
            note.setText("");
            resultForm.setVisibility(View.VISIBLE);
        }, error -> {
            if (!dialog.isShowing()) return;
            busy = false;
            status.setText(ErrorMessages.display(error, "二维码识别失败"));
            requestFrame();
        });
    }

    private void save() {
        if (token == null || busy) return;
        String value = RESULTS[result.getSelectedItemPosition()];
        String remark = note.getText().toString().trim();
        if (!value.equals("IN_USE") && remark.isEmpty()) { note.setError("请填写异常备注"); return; }
        String scanned = token;
        busy = true;
        save.setEnabled(false);
        async.run(() -> api.action(groupId, "observations", new JSONObject().put("qrToken", scanned)
                .put("result", value).put("remark", remark)), ok -> {
            if (!dialog.isShowing()) return;
            busy = false;
            save.setEnabled(true);
            token = null;
            resultForm.setVisibility(View.GONE);
            status.setText("已保存，请扫描下一件资产");
            requestFrame();
        }, error -> {
            if (!dialog.isShowing()) return;
            busy = false;
            save.setEnabled(true);
            note.setError(ErrorMessages.display(error, "保存失败"));
        });
    }

    private int backCamera() {
        Camera.CameraInfo info = new Camera.CameraInfo();
        for (int index = 0; index < Camera.getNumberOfCameras(); index++) {
            Camera.getCameraInfo(index, info);
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) return index;
        }
        return -1;
    }

    private void release() {
        if (camera == null) return;
        camera.setPreviewCallback(null);
        camera.release();
        camera = null;
    }
}

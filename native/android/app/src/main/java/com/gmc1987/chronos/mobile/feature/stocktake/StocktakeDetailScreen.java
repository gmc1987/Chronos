package com.gmc1987.chronos.mobile.feature.stocktake;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Button;
import android.widget.Switch;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import com.gmc1987.chronos.mobile.MainActivity;
import com.gmc1987.chronos.mobile.core.common.AsyncRunner;
import com.gmc1987.chronos.mobile.core.common.ErrorMessages;
import com.gmc1987.chronos.mobile.core.common.ScreenHost;
import com.gmc1987.chronos.mobile.core.common.UiKit;
import org.json.JSONArray;
import org.json.JSONObject;

final class StocktakeDetailScreen {
    private final Activity activity;
    private final UiKit ui;
    private final AsyncRunner async;
    private final ScreenHost host;
    private final StocktakeApi api;
    private final String id;
    private final Runnable back;
    private LinearLayout body;
    private String keyword = "";
    private boolean pending;
    private int page;
    private long request;

    StocktakeDetailScreen(Activity activity, UiKit ui, AsyncRunner async, ScreenHost host, StocktakeApi api, String id, Runnable back) {
        this.activity = activity;
        this.ui = ui;
        this.async = async;
        this.host = host;
        this.api = api;
        this.id = id;
        this.back = back;
    }

    void show() {
        LinearLayout content = ui.vertical();
        body = ui.vertical();
        content.addView(body);
        ui.showNavigationScreen(host, "盘点详情", () -> { request++; back.run(); }, null, content);
        load();
    }

    private void load() {
        long version = ++request;
        int currentPage = page;
        boolean currentPending = pending;
        String currentKeyword = keyword;
        body.removeAllViews();
        body.addView(ui.centered("正在加载…", true));
        async.run(() -> new JSONObject().put("group", api.group(id))
                .put("items", api.items(id, currentPage, currentKeyword, currentPending)), data -> {
            if (request == version) render(data.optJSONObject("group"), data.optJSONObject("items"));
        }, error -> {
            if (request != version) return;
            body.removeAllViews();
            body.addView(ui.error(ErrorMessages.display(error, "盘点明细加载失败"), this::load));
        });
    }

    private void render(JSONObject group, JSONObject data) {
        body.removeAllViews();
        String status = group.optString("status");
        boolean editable = status.equals("COUNTING") || status.equals("RECOUNT");
        int counted = group.optInt("counted"), itemCount = group.optInt("item_count");
        LinearLayout summary = ui.insetGroup();
        summary.addView(ui.label(group.optString("title"), 18, UiKit.TEXT, true));
        summary.addView(ui.label(StocktakeApi.status(status) + " · 第 " + group.optInt("attempt")
                + " 轮 · " + counted + "/" + itemCount, 15, UiKit.BRAND, false));
        if (!group.isNull("last_opinion")) {
            summary.addView(ui.label("上轮复核意见：" + group.optString("last_opinion"), 14, UiKit.MUTED, false));
        }
        if (status.equals("OPEN")) {
            Button claim = ui.primaryButton("领取任务");
            claim.setOnClickListener(v -> action(claim, "claim", new JSONObject()));
            summary.addView(claim);
        }
        if (editable) {
            Button scan = ui.primaryButton("开始连续扫码");
            scan.setOnClickListener(v -> ((MainActivity) activity).withCameraPermission(
                    () -> new StocktakeScannerDialog(activity, ui, async, api, id, this::load).show()));
            summary.addView(scan);
            Button submit = ui.secondaryButton("提交复核");
            submit.setEnabled(counted == itemCount);
            submit.setOnClickListener(v -> new AlertDialog.Builder(activity).setTitle("提交盘点复核")
                    .setMessage("提交后本轮结果会锁定。").setNegativeButton("取消", null)
                    .setPositiveButton("提交", (dialog, which) -> action(submit, "submit", new JSONObject())).show());
            summary.addView(submit);
        }
        body.addView(summary);
        body.addView(ui.space(8));
        body.addView(ui.label("盘点清单", 14, UiKit.MUTED, true));
        LinearLayout checklist = ui.insetGroup();
        body.addView(checklist);
        EditText filter = ui.input("搜索资产编号或名称", false);
        filter.setText(keyword);
        filter.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        checklist.addView(filter);
        Switch uncounted = new Switch(activity);
        uncounted.setText("只看未盘点");
        uncounted.setMinHeight(ui.dp(44));
        uncounted.setChecked(pending);
        checklist.addView(uncounted);
        Runnable applyFilters = () -> {
            keyword = filter.getText().toString().trim();
            pending = uncounted.isChecked();
            page = 0;
            load();
        };
        filter.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            applyFilters.run();
            return true;
        });
        uncounted.setOnCheckedChangeListener((button, checked) -> applyFilters.run());
        JSONArray items = data.optJSONArray("content");
        if (items == null || items.length() == 0) checklist.addView(ui.empty("没有符合条件的资产"));
        for (int index = 0; items != null && index < items.length(); index++) {
            JSONObject item = items.optJSONObject(index);
            if (item == null) continue;
            checklist.addView(ui.divider());
            LinearLayout card = ui.vertical();
            card.addView(ui.label(item.optString("asset_code") + " · " + item.optString("asset_name"), 15, UiKit.TEXT, true));
            card.addView(ui.label(StocktakeApi.status(item.optString("result", "")), 14, UiKit.BRAND, false));
            if (!item.isNull("remark")) card.addView(ui.label(item.optString("remark"), 14, UiKit.MUTED, false));
            if (editable && item.isNull("result")) {
                Button missing = ui.textAction("登记未找到");
                missing.setOnClickListener(v -> recordMissing(missing, item.optString("asset_id")));
                card.addView(missing);
            }
            checklist.addView(card);
        }
        int pages = data.optInt("totalPages");
        if (pages > 1) {
            LinearLayout nav = ui.horizontal();
            Button prev = ui.secondaryButton("上一页");
            Button next = ui.secondaryButton("下一页");
            prev.setEnabled(page > 0);
            next.setEnabled(page + 1 < pages);
            prev.setOnClickListener(v -> { page--; load(); });
            next.setOnClickListener(v -> { page++; load(); });
            nav.addView(prev, new LinearLayout.LayoutParams(0, -2, 1));
            nav.addView(ui.label((page + 1) + "/" + pages, 14, UiKit.TEXT, false));
            nav.addView(next, new LinearLayout.LayoutParams(0, -2, 1));
            checklist.addView(nav);
        }
    }

    private void recordMissing(Button button, String asset) {
        EditText input = ui.input("请输入未找到的原因", false);
        new AlertDialog.Builder(activity).setTitle("登记未找到").setView(input).setNegativeButton("取消", null)
                .setPositiveButton("保存", (dialog, which) -> {
                    String remark = input.getText().toString().trim();
                    if (remark.isEmpty()) { toast("请填写原因"); return; }
                    try {
                        action(button, "observations", new JSONObject().put("assetId", asset).put("result", "MISSING").put("remark", remark));
                    } catch (org.json.JSONException error) { toast("无法登记未找到"); }
                }).show();
    }

    private void action(Button button, String action, JSONObject payload) {
        button.setEnabled(false);
        long version = request;
        async.run(() -> api.action(id, action, payload), ok -> {
            if (request != version) return;
            if (action.equals("submit")) toast("已提交复核");
            load();
        }, error -> {
            button.setEnabled(true);
            toast(ErrorMessages.display(error, "操作失败"));
        });
    }

    private void toast(String message) { Toast.makeText(activity, message, Toast.LENGTH_LONG).show(); }
}

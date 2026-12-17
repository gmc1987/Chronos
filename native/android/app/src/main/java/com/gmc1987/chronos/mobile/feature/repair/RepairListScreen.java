package com.gmc1987.chronos.mobile.feature.repair;

import android.app.Activity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.View;
import com.gmc1987.chronos.mobile.core.common.AsyncRunner;
import com.gmc1987.chronos.mobile.core.common.ErrorMessages;
import com.gmc1987.chronos.mobile.core.common.ScreenHost;
import com.gmc1987.chronos.mobile.core.common.UiKit;
import com.gmc1987.chronos.mobile.core.network.HttpClient;
import org.json.JSONArray;
import org.json.JSONObject;

/** Native repair list for reporters and maintenance technicians. */
public final class RepairListScreen {
    private final Activity activity; private final UiKit ui; private final AsyncRunner async;
    private final ScreenHost host; private final HttpClient http; private final Runnable back;
    private boolean assigned; private LinearLayout body;

    public RepairListScreen(Activity activity, UiKit ui, AsyncRunner async, ScreenHost host,
            HttpClient http, Runnable back) {
        this.activity=activity;this.ui=ui;this.async=async;this.host=host;this.http=http;this.back=back;
    }

    private long request;

    public void show() {
        LinearLayout page = ui.vertical();
        Button create = ui.textAction("＋ 报修");
        create.setOnClickListener(v -> {
            request++;
            new RepairFormScreen(activity, ui, async, host, http, this::show).show();
        });
        LinearLayout tabs = ui.horizontal();
        tabs.setBackground(ui.surface(10, UiKit.BRAND_SOFT, UiKit.BORDER, 1));
        Button mine = ui.textAction("我的报修");
        Button work = ui.textAction("维修工单");
        tabs.addView(mine, new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        tabs.addView(work, new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        mine.setOnClickListener(v -> selectScope(false, mine, work, create));
        work.setOnClickListener(v -> selectScope(true, mine, work, create));
        page.addView(tabs);
        page.addView(ui.space(8));
        body = ui.insetGroup();
        page.addView(body);
        ui.showNavigationScreen(host, "故障报修", () -> {
            request++;
            back.run();
        }, create, page);
        selectScope(assigned, mine, work, create);
    }

    private void selectScope(boolean scope, Button mine, Button work, Button create) {
        assigned = scope;
        styleScope(mine, !scope);
        styleScope(work, scope);
        create.setVisibility(scope ? View.INVISIBLE : View.VISIBLE);
        load();
    }

    private void styleScope(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? UiKit.BRAND : UiKit.TEXT);
        button.setBackground(ui.surface(9, selected ? UiKit.SURFACE : android.graphics.Color.TRANSPARENT,
                selected ? UiKit.BORDER : android.graphics.Color.TRANSPARENT, 1));
    }

    private void load() {
        long version = ++request;
        boolean workOrders = assigned;
        body.removeAllViews();
        body.addView(ui.centered("正在加载报修单…", true));
        String path = workOrders ? "/portal/facility/assigned-repair-orders?page=0&size=50"
                : "/portal/facility/repair-orders?page=0&size=50";
        async.run(() -> http.get(path), data -> {
            if (request == version) render(data, workOrders);
        }, error -> {
            if (request != version) return;
            body.removeAllViews();
            body.addView(ui.error(ErrorMessages.display(error, "报修单加载失败"), this::load));
        });
    }

    private void render(JSONObject envelope, boolean workOrders) {
        body.removeAllViews();
        JSONObject data = envelope.optJSONObject("data");
        JSONArray rows = data == null ? null : data.optJSONArray("content");
        if (rows == null || rows.length() == 0) {
            body.addView(ui.empty("暂无报修记录"));
            return;
        }
        for (int index = 0; index < rows.length(); index++) {
            JSONObject order = rows.optJSONObject(index);
            if (order == null) continue;
            if (body.getChildCount() > 0) body.addView(ui.divider());
            LinearLayout row = ui.vertical();
            row.setPadding(0, ui.dp(6), 0, ui.dp(6));
            LinearLayout heading = ui.horizontal();
            TextView title = ui.label(order.optString("title", "故障报修"), 16, UiKit.TEXT, true);
            heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            heading.addView(ui.label(status(order.optString("status")), 13, UiKit.BRAND, false));
            row.addView(heading);
            row.addView(ui.label(order.optString("orderNo") + " · " + category(order.optString("category")),
                    13, UiKit.MUTED, false));
            row.addView(ui.label(order.optString("location", "-"), 14, UiKit.TEXT, false));
            row.setOnClickListener(v -> new RepairDetailScreen(activity, ui, async, host, http,
                    order.optString("id"), workOrders, this::show).show());
            body.addView(row);
        }
    }

    static String category(String code) {
        switch (code) {
            case "ELECTRICAL": return "电气";
            case "WATER": return "给排水";
            case "NETWORK": return "网络";
            case "HVAC": return "空调";
            case "FURNITURE": return "家具";
            case "SECURITY": return "安防";
            case "OTHER": return "其他";
            default: return code;
        }
    }

    static String status(String value){switch(value){case"PENDING_DISPATCH":return"待派单";case"DISPATCHED":return"已派单";case"ACCEPTED":return"已接单";case"IN_PROGRESS":return"维修中";case"WAITING_MATERIAL":return"待物料";case"COMPLETED":return"已完工待确认";case"CLOSED":return"已关闭";case"CANCELLED":return"已取消";default:return value;}}
}

package com.gmc1987.chronos.mobile.feature.stocktake;

import android.app.Activity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import com.gmc1987.chronos.mobile.core.common.AsyncRunner;
import com.gmc1987.chronos.mobile.core.common.ErrorMessages;
import com.gmc1987.chronos.mobile.core.common.ScreenHost;
import com.gmc1987.chronos.mobile.core.common.UiKit;
import com.gmc1987.chronos.mobile.core.network.HttpClient;
import org.json.JSONArray;
import org.json.JSONObject;

public final class StocktakeListScreen {
    private static final String[] STATES = {"", "OPEN", "COUNTING", "REVIEW", "RECOUNT", "APPROVED"};
    private final Activity activity;
    private final UiKit ui;
    private final AsyncRunner async;
    private final ScreenHost host;
    private final StocktakeApi api;
    private final Runnable back;
    private LinearLayout list;
    private EditText keywordInput;
    private Spinner statusInput;
    private int page;
    private String keyword = "";
    private String state = "";
    private long request;

    public StocktakeListScreen(Activity activity, UiKit ui, AsyncRunner async, ScreenHost host, HttpClient http, Runnable back) {
        this.activity = activity;
        this.ui = ui;
        this.async = async;
        this.host = host;
        this.api = new StocktakeApi(http);
        this.back = back;
    }

    public void show() {
        LinearLayout content = ui.page("资产盘点");
        Button backButton = ui.navigationButton("‹ 返回");
        backButton.setOnClickListener(v -> back.run());
        content.addView(backButton);
        keywordInput = ui.input("搜索任务、部门或场地", false);
        keywordInput.setText(keyword);
        content.addView(keywordInput);
        statusInput = new Spinner(activity);
        String[] labels = {"全部状态", "待领取", "盘点中", "待复核", "待重盘", "已通过"};
        statusInput.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, labels));
        for (int index = 0; index < STATES.length; index++) {
            if (STATES[index].equals(state)) statusInput.setSelection(index);
        }
        content.addView(statusInput);
        Button search = ui.secondaryButton("查询");
        search.setOnClickListener(v -> {
            keyword = keywordInput.getText().toString().trim();
            state = STATES[statusInput.getSelectedItemPosition()];
            page = 0;
            load();
        });
        content.addView(search);
        list = ui.vertical();
        content.addView(list);
        host.show(ui.scroll(content));
        load();
    }

    private void load() {
        long version = ++request;
        int currentPage = page;
        String currentKeyword = keyword, currentState = state;
        list.removeAllViews();
        list.addView(ui.centered("正在加载…", true));
        async.run(() -> api.groups(currentPage, currentKeyword, currentState), data -> {
            if (request == version) render(data);
        }, error -> {
            if (request != version) return;
            list.removeAllViews();
            list.addView(ui.error(ErrorMessages.display(error, "盘点任务加载失败"), this::load));
        });
    }

    private void render(JSONObject data) {
        list.removeAllViews();
        JSONArray rows = data.optJSONArray("content");
        if (rows == null || rows.length() == 0) list.addView(ui.empty("暂无盘点任务"));
        for (int index = 0; rows != null && index < rows.length(); index++) {
            JSONObject row = rows.optJSONObject(index);
            if (row == null) continue;
            LinearLayout card = ui.card();
            card.addView(ui.label(row.optString("title"), 17, UiKit.TEXT, true));
            card.addView(ui.label(row.optString("location", "地点待确认"), 14, UiKit.MUTED, false));
            card.addView(ui.label(StocktakeApi.status(row.optString("status")) + " · "
                    + row.optInt("counted") + "/" + row.optInt("item_count"), 14, UiKit.BRAND, false));
            card.setOnClickListener(v -> new StocktakeDetailScreen(activity, ui, async, host, api,
                    row.optString("id"), this::show).show());
            list.addView(card);
        }
        int totalPages = data.optInt("totalPages");
        if (totalPages > 1) {
            LinearLayout nav = ui.horizontal();
            Button prev = ui.secondaryButton("上一页");
            prev.setEnabled(page > 0);
            prev.setOnClickListener(v -> { page--; load(); });
            Button next = ui.secondaryButton("下一页");
            next.setEnabled(page + 1 < totalPages);
            next.setOnClickListener(v -> { page++; load(); });
            nav.addView(prev);
            nav.addView(ui.label((page + 1) + "/" + totalPages, 14, UiKit.TEXT, false));
            nav.addView(next);
            list.addView(nav);
        }
    }
}

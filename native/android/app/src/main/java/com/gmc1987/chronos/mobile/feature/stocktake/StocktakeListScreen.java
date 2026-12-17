package com.gmc1987.chronos.mobile.feature.stocktake;

import android.app.Activity;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.view.View;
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
        LinearLayout content = ui.vertical();
        LinearLayout filters = ui.insetGroup();
        keywordInput = ui.input("搜索任务、部门或场地", false);
        keywordInput.setText(keyword);
        keywordInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        keywordInput.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            applyFilters(state);
            return true;
        });
        filters.addView(keywordInput);
        LinearLayout statusRow = ui.horizontal();
        statusRow.addView(ui.label("状态", 14, UiKit.TEXT, false));
        statusInput = new Spinner(activity);
        String[] labels = {"全部", "待领取", "盘点中", "待复核", "待重盘", "已通过"};
        statusInput.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, labels));
        for (int index = 0; index < STATES.length; index++) {
            if (STATES[index].equals(state)) statusInput.setSelection(index);
        }
        statusInput.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int index, long id) {
                if (!STATES[index].equals(state)) applyFilters(STATES[index]);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        statusRow.addView(statusInput, new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        filters.addView(statusRow);
        content.addView(filters);
        content.addView(ui.space(8));
        list = ui.insetGroup();
        content.addView(list);
        ui.showNavigationScreen(host, "资产盘点", () -> { request++; back.run(); }, null, content);
        load();
    }

    private void applyFilters(String status) {
        keyword = keywordInput.getText().toString().trim();
        state = status;
        page = 0;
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
            if (list.getChildCount() > 0) list.addView(ui.divider());
            LinearLayout card = ui.vertical();
            card.setPadding(0, ui.dp(4), 0, ui.dp(4));
            card.addView(ui.label(row.optString("title"), 17, UiKit.TEXT, true));
            card.addView(ui.label(row.optString("department_name", "未分配部门") + " · "
                    + row.optString("location", "地点待确认"), 14, UiKit.MUTED, false));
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
            nav.addView(prev, new LinearLayout.LayoutParams(0, -2, 1));
            nav.addView(ui.label((page + 1) + "/" + totalPages, 14, UiKit.TEXT, false));
            nav.addView(next, new LinearLayout.LayoutParams(0, -2, 1));
            list.addView(nav);
        }
    }
}

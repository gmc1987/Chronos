package com.gmc1987.chronos.mobile.feature.repair;

import android.app.Activity;
import android.widget.Button;
import android.widget.LinearLayout;
import com.gmc1987.chronos.mobile.core.common.AsyncRunner;
import com.gmc1987.chronos.mobile.core.common.ErrorMessages;
import com.gmc1987.chronos.mobile.core.common.ScreenHost;
import com.gmc1987.chronos.mobile.core.common.UiKit;
import com.gmc1987.chronos.mobile.core.network.HttpClient;
import org.json.JSONArray;
import org.json.JSONObject;

/** Native repair detail and lifecycle actions. */
public final class RepairDetailScreen {
    private final Activity activity;private final UiKit ui;private final AsyncRunner async;private final ScreenHost host;private final HttpClient http;private final String id;private final boolean assigned;private final Runnable back;
    public RepairDetailScreen(Activity activity,UiKit ui,AsyncRunner async,ScreenHost host,HttpClient http,String id,boolean assigned,Runnable back){this.activity=activity;this.ui=ui;this.async=async;this.host=host;this.http=http;this.id=id;this.assigned=assigned;this.back=back;}
    private long request;
    private LinearLayout page;

    public void show() {
        page = ui.vertical();
        ui.showNavigationScreen(host, "报修详情", () -> { request++; back.run(); }, null, page);
        load();
    }

    private void load() {
        long version = ++request;
        page.removeAllViews();
        page.addView(ui.centered("正在加载报修详情…", true));
        async.run(() -> http.get("/portal/facility/repair-orders/" + id), response -> {
            if (version != request) return;
            JSONObject order = response.optJSONObject("data");
            if (order == null) {
                showError("未找到报修单");
                return;
            }
            render(order);
        }, error -> {
            if (version == request) showError(ErrorMessages.display(error, "详情加载失败"));
        });
    }

    private void showError(String message) {
        page.removeAllViews();
        page.addView(ui.error(message, this::load));
    }

    private void render(JSONObject order) {
        page.removeAllViews();
        LinearLayout details = ui.insetGroup();
        details.addView(ui.label("故障信息", 15, UiKit.TEXT, true));
        row(details, "报修单号", order.optString("orderNo"));
        row(details, "状态", RepairListScreen.status(order.optString("status")));
        row(details, "分类", RepairListScreen.category(order.optString("category")));
        row(details, "位置", order.optString("location"));
        row(details, "故障描述", order.optString("description"));
        row(details, "维修人员", order.optString("technicianName", "等待派单"));
        row(details, "维修结果", order.optString("completionNote", "-"));
        page.addView(details);
        page.addView(ui.space(8));
        LinearLayout history = ui.insetGroup();
        history.addView(ui.label("处理记录", 15, UiKit.TEXT, true));
        JSONArray events = order.optJSONArray("events");
        if (events == null || events.length() == 0) {
            history.addView(ui.label("暂无处理记录", 14, UiKit.MUTED, false));
        } else {
            for (int index = 0; index < events.length(); index++) {
                JSONObject event = events.optJSONObject(index);
                if (event == null) continue;
                history.addView(ui.divider());
                history.addView(ui.label(event.optString("remark", event.optString("eventType")), 14, UiKit.TEXT, false));
                history.addView(ui.label(event.optString("createTime").replace('T', ' '), 12, UiKit.MUTED, false));
            }
        }
        page.addView(history);
        String status=order.optString("status");
        if(assigned&&"DISPATCHED".equals(status))page.addView(action("接单","/portal/facility/assigned-repair-orders/"+id+"/accept",new JSONObject()));
        if(assigned&&("ACCEPTED".equals(status)||"WAITING_MATERIAL".equals(status)))page.addView(action("开始维修","/portal/facility/assigned-repair-orders/"+id+"/start",new JSONObject()));
        if(assigned&&(status.equals("ACCEPTED")||status.equals("IN_PROGRESS")||status.equals("WAITING_MATERIAL"))){Button material=ui.secondaryButton("申请维修物料");material.setOnClickListener(v->new RepairMaterialRequestScreen(activity,ui,async,host,http,id,this::show).show());page.addView(material);}
        if(assigned&&(status.equals("IN_PROGRESS")||status.equals("WAITING_MATERIAL"))){Button complete=ui.primaryButton("维修完成");complete.setOnClickListener(v->new RepairCompleteScreen(activity,ui,async,host,http,id,this::show).show());page.addView(complete);}
        if(!assigned&&"COMPLETED".equals(status))page.addView(action("确认维修并关闭","/portal/facility/repair-orders/"+id+"/close",closeBody()));
    }
    private void row(LinearLayout group, String label, String value) {
        LinearLayout row = ui.horizontal();
        row.setGravity(android.view.Gravity.TOP);
        row.addView(ui.label(label, 14, UiKit.MUTED, false), new LinearLayout.LayoutParams(ui.dp(82), -2));
        row.addView(ui.label(value, 14, UiKit.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
        group.addView(row);
    }
    private Button action(String title,String path,JSONObject body){Button button=ui.primaryButton(title);button.setOnClickListener(v->{button.setEnabled(false);long version=request;async.run(()->http.post(path,body,true),ignored->{if(version!=request)return;android.widget.Toast.makeText(activity,"操作成功",android.widget.Toast.LENGTH_SHORT).show();load();},e->{button.setEnabled(true);android.widget.Toast.makeText(activity,ErrorMessages.display(e,"操作失败"),android.widget.Toast.LENGTH_LONG).show();});});return button;}
    private JSONObject closeBody(){try{return new JSONObject().put("rating",5).put("comment","Android端确认维修完成");}catch(Exception ignored){return new JSONObject();}}
}

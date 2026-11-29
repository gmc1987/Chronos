package com.gmc1987.chronos.mobile.feature.stocktake;

import com.gmc1987.chronos.mobile.core.network.HttpClient;
import android.net.Uri;
import org.json.JSONObject;

final class StocktakeApi {
    private static final String GROUPS = "/portal/facility/asset-stocktakes/groups";

    private final HttpClient http;

    StocktakeApi(HttpClient http) { this.http = http; }

    JSONObject groups(int page, String keyword, String state) throws Exception {
        return http.get(GROUPS + query(page, keyword, state)).getJSONObject("data");
    }

    JSONObject group(String id) throws Exception {
        return http.get(GROUPS + "/" + id).getJSONObject("data");
    }

    JSONObject items(String id, int page, String keyword, boolean onlyUncounted) throws Exception {
        return http.get(GROUPS + "/" + id + "/items" + query(page, keyword, onlyUncounted ? "PENDING" : ""))
                .getJSONObject("data");
    }

    JSONObject action(String id, String action, JSONObject body) throws Exception {
        return http.post(GROUPS + "/" + id + "/" + action, body, true);
    }

    static String status(String value) {
        switch (value) {
            case "OPEN": return "待领取";
            case "COUNTING": return "盘点中";
            case "REVIEW": return "待复核";
            case "RECOUNT": return "待重盘";
            case "APPROVED": return "已通过";
            case "IN_USE": return "在用";
            case "DAMAGED": return "损坏";
            case "OTHER": return "其他";
            case "MISSING": return "未找到";
            default: return "未盘点";
        }
    }

    private String query(int page, String keyword, String state) {
        return "?size=10&page=" + page + "&keyword=" + Uri.encode(keyword)
                + "&status=" + state;
    }
}

package com.ease2k.service;

public final class ReportCache {

    public static final String TURNOVER = "report:turnover";
    public static final String USERS = "report:users";
    public static final String ORDERS = "report:orders";
    public static final String SALES_TOP_10 = "report:sales-top10";

    // 起止日期都参与缓存键，例如 2026-12-01:2026-12-05。
    public static final String DATE_RANGE_KEY = "#p0.toString() + ':' + #p1.toString()";

    private ReportCache() {
    }
}

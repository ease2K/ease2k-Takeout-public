package com.ease2k.service;

import com.ease2k.vo.OrderReportVO;
import com.ease2k.vo.SalesTop10ReportVO;
import com.ease2k.vo.TurnoverReportVO;
import com.ease2k.vo.UserReportVO;

import java.io.IOException;
import java.time.LocalDate;

public interface ReportService {

    /**
     * 营业额统计
     * @param begin
     * @param end
     * @return
     */
    TurnoverReportVO getTurnoverReport(LocalDate begin, LocalDate end);

    /**
     * 用户统计
     * @param begin
     * @param end
     * @return
     */
    UserReportVO getUserReport(LocalDate begin, LocalDate end);

    /**
     * 按下单日期统计订单，无订单的日期计为零。
     *
     * @param begin 开始日期（含）
     * @param end 结束日期（含），须大于或等于开始日期
     * @return 每日订单总数和有效订单数，以及区间汇总与完成率
     */
    OrderReportVO getOrderReport(LocalDate begin, LocalDate end);

    /**
     * 统计已完成订单中套餐与单品的合并销量排行。
     * @param begin 开始日期（含）
     * @param end 结束日期（含）
     * @return 最多十项商品的名称、销量和带类型的展示名称
     */
    SalesTop10ReportVO getSalesTop10(LocalDate begin, LocalDate end);

    /**
     * 导出报表为 Excel 文件，包含运营汇总、每日明细和销量前十三个工作表。
     * @param begin
     * @param end
     * @return
     * @throws IOException
     */
    byte[] exportReport(LocalDate begin, LocalDate end) throws IOException;
}

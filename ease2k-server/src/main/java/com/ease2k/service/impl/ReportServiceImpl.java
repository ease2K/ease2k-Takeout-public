package com.ease2k.service.impl;

import com.ease2k.dto.GoodsSalesDTO;
import com.ease2k.entity.Orders;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.mapper.UserMapper;
import com.ease2k.service.ReportCache;
import com.ease2k.service.ReportService;
import com.ease2k.vo.OrderReportVO;
import com.ease2k.vo.SalesTop10ReportVO;
import com.ease2k.vo.TurnoverReportVO;
import com.ease2k.vo.UserReportVO;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class ReportServiceImpl implements ReportService {

    private final TransactionTemplate orderReportTransaction;

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private OrderDetailMapper orderDetailMapper;

    public ReportServiceImpl(PlatformTransactionManager transactionManager) {
        orderReportTransaction = new TransactionTemplate(transactionManager);
        orderReportTransaction.setReadOnly(true);
        orderReportTransaction.setIsolationLevel(Isolation.REPEATABLE_READ.value());
    }

    /**
     * 营业额统计
     * @param begin
     * @param end
     * @return
     */
    @Override
    @Cacheable(cacheNames = ReportCache.TURNOVER, key = ReportCache.DATE_RANGE_KEY)
    public TurnoverReportVO getTurnoverReport(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        List<Double> turnoverList = new ArrayList<>();
        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            LocalDateTime beginTime = date.atStartOfDay();
            LocalDateTime endTime = date.plusDays(1).atStartOfDay();
            log.info("营业额时间范围, begin: {}, end: {}", beginTime, endTime);
            Map<String, Object> map = new HashMap<>();
            map.put("beginTime", beginTime);
            map.put("endTime", endTime);
            map.put("status", Orders.COMPLETED);
            dateList.add(date);
            turnoverList.add(orderMapper.sumbyDay(map));
        }

        return TurnoverReportVO.builder()
                .dateList(StringUtils.join(dateList, ","))
                .turnoverList(StringUtils.join(turnoverList, ","))
                .build();
    }

    /**
     * 用户统计
     * @param begin
     * @param end
     * @return
     */
    @Override
    @Cacheable(cacheNames = ReportCache.USERS, key = ReportCache.DATE_RANGE_KEY)
    public UserReportVO getUserReport(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        List<Integer> totalUserList = new ArrayList<>();
        List<Integer> newUserList = new ArrayList<>();
        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            LocalDateTime beginTime = date.atStartOfDay();
            LocalDateTime endTime = date.plusDays(1).atStartOfDay();
            log.info("用户统计时间范围, begin: {}, end: {}", beginTime, endTime);
            dateList.add(date);
            Map<String, Object> map = new HashMap<>();
            map.put("end", endTime);
            totalUserList.add(userMapper.countByMap(map));
            map.put("begin", beginTime);
            newUserList.add(userMapper.countByMap(map));
        }

        return UserReportVO.builder()
                .dateList(StringUtils.join(dateList, ","))
                .totalUserList(StringUtils.join(totalUserList, ","))
                .newUserList(StringUtils.join(newUserList, ","))
                .build();
    }

    /**
     * 按下单日期统计订单，无订单的日期计为零。
     * 整份报表使用同一个数据库快照，避免多次计数期间的订单变动影响结果。
     * @param begin 开始日期（含）
     * @param end 结束日期（含），须大于或等于开始日期
     * @return 每日订单数、区间汇总及完成率
     */
    @Override
    @Cacheable(cacheNames = ReportCache.ORDERS, key = ReportCache.DATE_RANGE_KEY)
    public OrderReportVO getOrderReport(LocalDate begin, LocalDate end) {
        // 只有缓存未命中时才开启数据库事务。
        return orderReportTransaction.execute(status -> calculateOrderReport(begin, end));
    }

    private OrderReportVO calculateOrderReport(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        List<Integer> orderCountList = new ArrayList<>();
        List<Integer> validOrderCountList = new ArrayList<>();
        int totalOrderCount = 0;
        int validOrderCount = 0;
        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            // 统计当天零点起到次日零点前下单的订单。
            LocalDateTime dayStart = date.atStartOfDay();
            LocalDateTime nextDayStart = date.plusDays(1).atStartOfDay();
            int orderCount = orderMapper.countOrders(dayStart, nextDayStart, null);
            int dailyValidOrderCount = orderMapper.countOrders(dayStart, nextDayStart, Orders.COMPLETED);
            dateList.add(date);
            orderCountList.add(orderCount);
            validOrderCountList.add(dailyValidOrderCount);
            totalOrderCount += orderCount;
            validOrderCount += dailyValidOrderCount;
        }

        // 区间完成率为已完成订单数除以总订单数，取值为 0 到 1。没有订单时返回 0。
        double orderCompletionRate = totalOrderCount == 0 ? 0.0 : (double) validOrderCount / totalOrderCount;

        return OrderReportVO.builder()
                .dateList(StringUtils.join(dateList, ","))
                .orderCountList(StringUtils.join(orderCountList, ","))
                .validOrderCountList(StringUtils.join(validOrderCountList, ","))
                .totalOrderCount(totalOrderCount)
                .validOrderCount(validOrderCount)
                .orderCompletionRate(orderCompletionRate)
                .build();
    }

    @Override
    @Cacheable(cacheNames = ReportCache.SALES_TOP_10, key = ReportCache.DATE_RANGE_KEY)
    public SalesTop10ReportVO getSalesTop10(LocalDate begin, LocalDate end) {
        // 查询至结束日期次日零点前，以涵盖结束当天的全部订单。
        List<GoodsSalesDTO> sales = orderDetailMapper.listSalesTop10(
                begin.atStartOfDay(), end.plusDays(1).atStartOfDay(), Orders.COMPLETED);
        List<String> names = new ArrayList<>(sales.size());
        List<Long> numbers = new ArrayList<>(sales.size());
        List<String> itemLabels = new ArrayList<>(sales.size());
        for (GoodsSalesDTO item : sales) {
            names.add(item.getName());
            numbers.add(item.getNumber());
            itemLabels.add((item.isSetmeal() ? "【套餐】" : "【单品】") + item.getName());
        }

        return SalesTop10ReportVO.builder()
                .nameList(StringUtils.join(names, ","))
                .numberList(StringUtils.join(numbers, ","))
                .itemLabels(itemLabels)
                .build();
    }

    /**
     * 导出报表为 Excel 文件，包含运营汇总、每日明细和销量前十三个工作表。
     * @param begin
     * @param end
     * @return
     * @throws IOException
     */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public byte[] exportReport(LocalDate begin, LocalDate end) throws IOException {
        // 直接计算四项统计，让整份导出使用同一个数据库快照。
        TurnoverReportVO turnover = getTurnoverReport(begin, end);
        UserReportVO users = getUserReport(begin, end);
        OrderReportVO orders = calculateOrderReport(begin, end);
        SalesTop10ReportVO sales = getSalesTop10(begin, end);
        List<ReportDay> days = toReportDays(turnover, users, orders);

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            CellStyle header = workbook.createCellStyle();
            header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font font = workbook.createFont();
            font.setBold(true);
            font.setColor(IndexedColors.WHITE.getIndex());
            header.setFont(font);

            CellStyle currency = workbook.createCellStyle();
            currency.setDataFormat(workbook.createDataFormat().getFormat("#,##0.00"));
            CellStyle percentage = workbook.createCellStyle();
            percentage.setDataFormat(workbook.createDataFormat().getFormat("0.00%"));

            Sheet summary = createReportSheet(workbook, header, "运营汇总", "指标", "数值");
            double revenue = days.stream().mapToDouble(ReportDay::turnover).sum();
            int validOrders = orders.getValidOrderCount();
            addSummaryCell(summary, 1, "开始日期").setCellValue(begin.toString());
            addSummaryCell(summary, 2, "结束日期").setCellValue(end.toString());
            setNumber(addSummaryCell(summary, 3, "营业额（元）"), revenue, currency);
            addSummaryCell(summary, 4, "订单总数").setCellValue(orders.getTotalOrderCount());
            addSummaryCell(summary, 5, "有效订单").setCellValue(validOrders);
            setNumber(addSummaryCell(summary, 6, "完成率"), orders.getOrderCompletionRate(), percentage);
            setNumber(addSummaryCell(summary, 7, "平均客单价（元）"), validOrders == 0 ? 0.0 : revenue / validOrders, currency);
            addSummaryCell(summary, 8, "新增用户").setCellValue(days.stream().mapToInt(ReportDay::newUsers).sum());
            addSummaryCell(summary, 9, "期末累计用户").setCellValue(days.getLast().totalUsers());

            Sheet daily = createReportSheet(workbook, header, "每日明细",
                    "日期", "营业额（元）", "累计用户", "新增用户", "全部订单", "有效订单", "完成率");
            int rowIndex = 1;
            for (ReportDay day : days) {
                Row row = daily.createRow(rowIndex++);
                row.createCell(0).setCellValue(day.date());
                setNumber(row.createCell(1), day.turnover(), currency);
                row.createCell(2).setCellValue(day.totalUsers());
                row.createCell(3).setCellValue(day.newUsers());
                row.createCell(4).setCellValue(day.totalOrders());
                row.createCell(5).setCellValue(day.validOrders());
                setNumber(row.createCell(6), day.totalOrders() == 0 ? 0.0 : (double) day.validOrders() / day.totalOrders(),
                        percentage);
            }

            Sheet ranking = createReportSheet(workbook, header, "销量前十", "排名", "商品", "销量");
            ranking.setColumnWidth(1, 44 * 256);
            String[] quantities = sales.getNumberList().split(",");
            List<String> labels = sales.getItemLabels();
            for (int i = 0; i < labels.size(); i++) {
                Row row = ranking.createRow(i + 1);
                row.createCell(0).setCellValue(i + 1);
                row.createCell(1).setCellValue(labels.get(i));
                row.createCell(2).setCellValue(Long.parseLong(quantities[i]));
            }

            workbook.write(output);
            return output.toByteArray();
        }
    }

    private List<ReportDay> toReportDays(TurnoverReportVO turnover, UserReportVO users, OrderReportVO orders) {
        String[] dates = orders.getDateList().split(",");
        String[] revenues = turnover.getTurnoverList().split(",");
        String[] totalUsers = users.getTotalUserList().split(",");
        String[] newUsers = users.getNewUserList().split(",");
        String[] totalOrders = orders.getOrderCountList().split(",");
        String[] validOrders = orders.getValidOrderCountList().split(",");

        List<ReportDay> days = new ArrayList<>(dates.length);
        for (int i = 0; i < dates.length; i++) {
            days.add(new ReportDay(dates[i], Double.parseDouble(revenues[i]), Integer.parseInt(totalUsers[i]),
                    Integer.parseInt(newUsers[i]), Integer.parseInt(totalOrders[i]), Integer.parseInt(validOrders[i])));
        }
        return days;
    }

    private Sheet createReportSheet(Workbook workbook, CellStyle headerStyle, String name, String... headings) {
        Sheet sheet = workbook.createSheet(name);
        Row header = sheet.createRow(0);
        for (int i = 0; i < headings.length; i++) {
            Cell cell = header.createCell(i);
            cell.setCellValue(headings[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, 19 * 256);
        }
        sheet.createFreezePane(0, 1);
        return sheet;
    }

    private Cell addSummaryCell(Sheet sheet, int rowIndex, String label) {
        Row row = sheet.createRow(rowIndex);
        row.createCell(0).setCellValue(label);
        return row.createCell(1);
    }

    private void setNumber(Cell cell, double value, CellStyle style) {
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private record ReportDay(String date, double turnover, int totalUsers, int newUsers, int totalOrders,
                             int validOrders) {
    }
}

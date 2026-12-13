package com.ease2k.controller.admin;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.authorization.RequiresAdminPermission;
import com.ease2k.result.Result;
import com.ease2k.service.ReportService;
import com.ease2k.vo.OrderReportVO;
import com.ease2k.vo.SalesTop10ReportVO;
import com.ease2k.vo.TurnoverReportVO;
import com.ease2k.vo.UserReportVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

@RestController
@RequestMapping("/admin/report")
@RequiresAdminPermission(AdminPermission.REPORTS)
@Tag(name = "数据统计相关接口", description = "数据统计相关接口")
@Slf4j
@RequiredArgsConstructor
public class ReportController {

    private static final int MAX_REPORT_DAYS = 366;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final MediaType EXCEL_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    // 必需依赖由构造器统一注入。
    private final ReportService reportService;

    /**
     * 营业额统计
     * @param begin
     * @param end
     * @return
     */
    @GetMapping("/turnoverStatistics")
    @Operation(summary = "营业额统计", description = "营业额统计，含起止日期最多 366 个自然日")
    public Result<TurnoverReportVO> turnoverStatistics(
            @RequestParam("begin") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate begin,
            @RequestParam("end") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        String error = rangeError(begin, end);
        if (error != null) {
            return Result.error(error);
        }
        // 高频操作仅在调试时记录。
        log.debug("营业额日期统计, begin: {}, end: {}", begin, end);
        return Result.success(reportService.getTurnoverReport(begin, end));
    }

    /**
     * 用户统计
     * @param begin
     * @param end
     * @return
     */
    @GetMapping("/userStatistics")
    @Operation(summary = "用户统计", description = "用户统计，含起止日期最多 366 个自然日")
    public Result<UserReportVO> userStatistics(
            @RequestParam("begin") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate begin,
            @RequestParam("end") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        String error = rangeError(begin, end);
        if (error != null) {
            return Result.error(error);
        }
        log.debug("用户统计, begin: {}, end: {}", begin, end);
        return Result.success(reportService.getUserReport(begin, end));
    }

    /**
     * 查询管理端订单报表，开始日期晚于结束日期时返回参数错误。
     *
     * @param begin 开始日期（含），格式为 yyyy-MM-dd
     * @param end 结束日期（含），格式为 yyyy-MM-dd
     * @return 每日订单数及区间汇总，或日期校验错误
     */
    @GetMapping("/ordersStatistics")
    @Operation(summary = "订单统计", description = "订单统计，含起止日期最多 366 个自然日")
    public Result<OrderReportVO> orderStatistics(
            @RequestParam("begin") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate begin,
            @RequestParam("end") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        String error = rangeError(begin, end);
        if (error != null) {
            return Result.error(error);
        }
        log.debug("订单统计, begin: {}, end: {}", begin, end);
        return Result.success(reportService.getOrderReport(begin, end));
    }

    /**
     * 查询已完成订单中的商品销量前十。
     * @param begin 开始日期（含），格式为 yyyy-MM-dd
     * @param end 结束日期（含），格式为 yyyy-MM-dd
     * @return 销量排行或日期校验错误
     */
    @GetMapping("/top10")
    @Operation(summary = "销量前十统计", description = "套餐和单品按购买数量合并排名，含起止日期最多 366 个自然日")
    public Result<SalesTop10ReportVO> top10(
            @RequestParam("begin") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate begin,
            @RequestParam("end") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end
    ) {
        String error = rangeError(begin, end);
        if (error != null) {
            return Result.error(error);
        }
        log.debug("销量前十统计, begin: {}, end: {}", begin, end);
        return Result.success(reportService.getSalesTop10(begin, end));
    }

    /**
     * 导出报表为 Excel 文件，生成运营汇总、每日明细和销量前十工作表。
     * @param begin
     * @param end
     * @return
     * @throws IOException
     */
    @GetMapping("/export")
    @Operation(summary = "导出 Excel 运营报表", description = "默认导出北京时间最近 30 个完整自然日，含起止日期最多 366 个自然日")
    public ResponseEntity<?> export(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate begin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end
    ) throws IOException {
        if (begin == null && end == null) {
            LocalDate today = LocalDate.now(BUSINESS_ZONE);
            begin = today.minusDays(30);
            end = today.minusDays(1);
        }
        String error = rangeError(begin, end);
        if (error != null) {
            return ResponseEntity.badRequest().body(Result.error(error));
        }

        byte[] report = reportService.exportReport(begin, end);
        String filename = "运营数据报表_" + begin + "_" + end + ".xlsx";
        return ResponseEntity.ok()
                .contentType(EXCEL_MEDIA_TYPE)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(report);
    }

    /** 日期差不含首日，差值为 365 时正好覆盖 366 个自然日。 */
    private String rangeError(LocalDate begin, LocalDate end) {
        if (begin == null || end == null) {
            return "请同时提供开始日期和结束日期";
        }
        if (begin.isAfter(end)) {
            return "开始日期不能晚于结束日期";
        }
        if (ChronoUnit.DAYS.between(begin, end) >= MAX_REPORT_DAYS) {
            return "查询范围最多为 " + MAX_REPORT_DAYS + " 个自然日（含起止日期）";
        }
        return null;
    }
}

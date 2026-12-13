package com.ease2k.controller.admin;

import com.ease2k.service.ReportService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ReportRangeTest {
    private final LocalDate begin = LocalDate.of(2024, 1, 1);
    @Mock private ReportService reports;
    @InjectMocks private ReportController controller;

    /** 闰年整年刚好 366 天，起止两天均计入。 */
    @Test
    void acceptsFullLeapYear() throws IOException {
        LocalDate end = begin.plusDays(365);
        assertThat(controller.turnoverStatistics(begin, end).getCode()).isEqualTo(1);
        assertThat(controller.export(begin, end).getStatusCode().value()).isEqualTo(200);
        verify(reports).getTurnoverReport(begin, end);
        verify(reports).exportReport(begin, end);
    }

    /** 五个入口都应在查库前拦截超过上限的日期范围。 */
    @Test
    void rejectsDay367BeforeQuerying() throws IOException {
        LocalDate end = begin.plusDays(366);
        assertThat(controller.turnoverStatistics(begin, end).getMsg()).contains("366");
        assertThat(controller.userStatistics(begin, end).getMsg()).contains("366");
        assertThat(controller.orderStatistics(begin, end).getMsg()).contains("366");
        assertThat(controller.top10(begin, end).getMsg()).contains("366");
        assertThat(controller.export(begin, end).getStatusCode().value()).isEqualTo(400);
        verifyNoInteractions(reports);
    }

    /** 单边缺失和逆序范围均非法。 */
    @Test
    void rejectsMissingOrReversedDates() throws IOException {
        assertThat(controller.userStatistics(null, begin).getCode()).isZero();
        assertThat(controller.orderStatistics(begin, begin.minusDays(1)).getCode()).isZero();
        assertThat(controller.export(begin, null).getStatusCode().value()).isEqualTo(400);
        verifyNoInteractions(reports);
    }

    /** 导出不传参数时排除北京时间当天。 */
    @Test
    void defaultsToPreviousThirtyCompleteDays() throws IOException {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        controller.export(null, null);
        verify(reports).exportReport(today.minusDays(30), today.minusDays(1));
    }
}

package com.ease2k.service.impl;

import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.mapper.UserMapper;
import com.ease2k.service.WorkspaceService;
import com.ease2k.vo.BusinessDataVO;
import com.ease2k.vo.DishOverViewVO;
import com.ease2k.vo.OrderOverViewVO;
import com.ease2k.vo.SetmealOverViewVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WorkspaceServiceImpl implements WorkspaceService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final OrderMapper orderMapper;
    private final UserMapper userMapper;
    private final DishMapper dishMapper;
    private final SetmealMapper setmealMapper;

    /**
     * 查询今日运营数据
     * @return
     */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BusinessDataVO getBusinessData() {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime nextDayStart = today.plusDays(1).atStartOfDay();

        var summary = orderMapper.businessSummary(dayStart, nextDayStart);
        int totalOrderCount = summary.total();
        int validOrderCount = summary.completed();
        // 先用十进制金额计算客单价，组装原接口时再转换为 Double。
        double unitPrice = validOrderCount == 0 ? 0.0 : summary.turnover()
                .divide(BigDecimal.valueOf(validOrderCount), 2, RoundingMode.HALF_UP).doubleValue();
        int newUsers = userMapper.countByMap(Map.of("begin", dayStart, "end", nextDayStart));

        return BusinessDataVO.builder()
                .turnover(summary.turnover().doubleValue())
                .validOrderCount(validOrderCount)
                .orderCompletionRate(totalOrderCount == 0 ? 0.0 : (double) validOrderCount / totalOrderCount)
                .unitPrice(unitPrice)
                .newUsers(newUsers)
                .build();
    }

    /**
     * 查询订单总览
     * @return
     */
    @Override
    public OrderOverViewVO getOrdersOverview() {
        return orderMapper.countOrderOverview();
    }

    /**
     * 查询菜品总览
     * @return
     */
    @Override
    public DishOverViewVO getDishesOverview() {
        return dishMapper.countDishOverview();
    }

    /**
     * 查询套餐总览
     * @return
     */
    @Override
    public SetmealOverViewVO getSetmealsOverview() {
        return setmealMapper.countSetmealOverview();
    }
}

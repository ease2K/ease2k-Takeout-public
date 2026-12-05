package com.ease2k.service;

import com.ease2k.dto.GoodsSalesDTO;
import com.ease2k.entity.Orders;
import com.ease2k.mapper.OrderDetailMapper;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class MenuSalesService {

    public static final String CACHE_NAME = "menu:sales";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final OrderDetailMapper orderDetailMapper;

    public MenuSalesService(OrderDetailMapper orderDetailMapper) {
        this.orderDetailMapper = orderDetailMapper;
    }

    /** 汇总截至今天的最近 30 个自然日，供所有商品分类共用。 */
    @Cacheable(cacheNames = CACHE_NAME, key = "'last-30-days'")
    public Sales getLast30Days() {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        List<GoodsSalesDTO> rows = orderDetailMapper.listMenuSales(
                today.minusDays(29).atStartOfDay(), today.plusDays(1).atStartOfDay(), Orders.COMPLETED);

        Map<Long, Long> dishes = new HashMap<>();
        Map<Long, Long> setmeals = new HashMap<>();
        for (GoodsSalesDTO row : rows) {
            Map<Long, Long> salesById = row.isSetmeal() ? setmeals : dishes;
            salesById.put(row.getItemId(), row.getNumber());
        }
        return new Sales(dishes, setmeals);
    }

    public record Sales(Map<Long, Long> dishes, Map<Long, Long> setmeals) {
    }
}

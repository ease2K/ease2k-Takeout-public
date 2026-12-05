package com.ease2k.service;

import com.ease2k.exception.BaseException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ShopStatusService {

    private static final String SHOP_STATUS_KEY = "shop:status";

    private final StringRedisTemplate stringRedisTemplate;
    private final OrderService orderService;

    /**
     * 获取商店状态
     * @return 0 表示打烊中，1 表示营业中
     */
    public int getStatus() {
        String status = stringRedisTemplate.opsForValue().get(SHOP_STATUS_KEY);
        return status == null ? 0 : Integer.parseInt(status);
    }

    /**
     * 设置商店状态
     * @param status 0 表示打烊中，1 表示营业中
     */
    public void setStatus(int status) {
        if (status != 0 && status != 1) {
            throw new BaseException("营业状态只能为 0 或 1");
        }

        stringRedisTemplate.opsForValue().set(SHOP_STATUS_KEY, Integer.toString(status));
        if (status == 0) {
            orderService.completeOverdueDeliveryOrders();
        }
    }
}

package com.ease2k.service;

import lombok.extern.slf4j.Slf4j;
import com.ease2k.constant.ShopStatusMessageConstant;
import com.ease2k.exception.ShopStatusException;
import org.springframework.dao.DataAccessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 读取和设置门店营业状态，禁止使用缓存降级结果放行下单。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShopStatusService {

    private static final String SHOP_STATUS_KEY = "shop:status";

    private final StringRedisTemplate stringRedisTemplate;
    private final OrderService orderService;

    /**
     * 获取商店状态
     * @return 0 表示打烊中，1 表示营业中
     * @throws ShopStatusException 无法读取或识别营业状态
     */
    public int getStatus() {
        // 状态是下单依据，连接故障时不能复用旧值或假设营业。
        try {
            String status = stringRedisTemplate.opsForValue().get(SHOP_STATUS_KEY);
            if (status == null || "0".equals(status)) {
                return 0;
            }
            if ("1".equals(status)) {
                return 1;
            }
        } catch (DataAccessException failure) {
            log.warn("无法读取营业状态，异常={}", failure.getClass().getSimpleName());
        }
        throw new ShopStatusException(ShopStatusMessageConstant.UNAVAILABLE);
    }

    /**
     * 设置商店状态
     * @param status 0 表示打烊中，1 表示营业中
     * @throws ShopStatusException 非法的门店状态
     */
    public void setStatus(int status) {
        // 营业状态校验通过后才写入新状态。
        if (status != 0 && status != 1) {
            throw new ShopStatusException(ShopStatusMessageConstant.INVALID);
        }

        stringRedisTemplate.opsForValue().set(SHOP_STATUS_KEY, Integer.toString(status));
        if (status == 0) {
            orderService.completeOverdueDeliveryOrders();
        }
    }
}

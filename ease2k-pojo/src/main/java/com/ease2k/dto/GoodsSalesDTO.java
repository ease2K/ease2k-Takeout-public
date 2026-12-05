package com.ease2k.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class GoodsSalesDTO implements Serializable {
    // 菜品或套餐 ID，供顾客菜单匹配销量
    private Long itemId;

    //商品名称
    private String name;

    // 订单明细中购买数量的合计
    private Long number;

    // 是否为套餐
    private boolean setmeal;
}

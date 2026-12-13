package com.ease2k.dto;

/** 本机购物袋的一项选择，数量为目标总数，价格由服务端计算。 */
public record CartImportDTO(Long dishId, Long setmealId, String dishFlavor, Integer quantity) {}

package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.exception.BaseException;

/** 管理端列表统一在启动分页前校验参数。 */
final class PageQuerySupport {
    private static final int MAX_PAGE_SIZE = 100;

    private PageQuerySupport() {
    }

    /** 缺失的基本类型参数为 0，和越界值一起拒绝。 */
    static void validate(int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BaseException(MessageConstant.PAGINATION_INVALID.formatted(MAX_PAGE_SIZE));
        }
    }
}

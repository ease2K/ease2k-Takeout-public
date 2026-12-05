package com.ease2k.service;

import com.ease2k.result.PageResult;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificationService {

    /**
     * 记录一条通知
     * @param type 通知类型
     * @param orderId 订单id
     * @param content 通知内容
     * @param createTime 创建时间
     */
    void record(int type, Long orderId, String content, LocalDateTime createTime);

    /**
     * 分页查询当前员工的已读或未读通知
     * @param pageNum
     * @param pageSize
     * @param status
     * @return
     */
    PageResult page(int pageNum, int pageSize, int status);

    /**
     * 查询当前员工的未读通知数
     * @return
     */
    long countUnread();

    /**
     * 将一条通知标记为已读
     * @param ids
     */
    void markRead(List<Long> ids);
}

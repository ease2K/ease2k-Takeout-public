package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.entity.Notification;
import com.ease2k.exception.BaseException;
import com.ease2k.mapper.NotificationMapper;
import com.ease2k.result.PageResult;
import com.ease2k.service.NotificationService;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    private static final int UNREAD = 1;
    private static final int READ = 2;
    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationMapper notificationMapper;

    /**
     * 记录一条通知
     * @param type 通知类型
     * @param orderId 订单id
     * @param content 通知内容
     * @param createTime 创建时间
     */
    @Override
    public void record(int type, Long orderId, String content, LocalDateTime createTime) {
        Notification notification = new Notification();
        notification.setType(type);
        notification.setOrderId(orderId);
        notification.setContent(content);
        notification.setCreateTime(createTime);
        notificationMapper.insert(notification);
    }

    /**
     * 分页查询当前员工的已读或未读通知
     * @param pageNum 页码
     * @param pageSize 每页条数
     * @param status 状态
     * @return
     */
    @Override
    public PageResult page(int pageNum, int pageSize, int status) {
        // 页码从 1 开始，限制单页大小后再查询通知。
        if (pageNum < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BaseException(MessageConstant.NOTIFICATION_PAGINATION_INVALID);
        }
        if (status != UNREAD && status != READ) {
            throw new BaseException(MessageConstant.NOTIFICATION_STATUS_INVALID);
        }
        // 通知按当前员工隔离。
        Long employeeId = BaseContext.requireCurrentId(MessageConstant.EMPLOYEE_NOT_LOGIN);
        try (Page<Notification> page = PageHelper.startPage(pageNum, pageSize)) {
            notificationMapper.page(employeeId, status == READ);
            return new PageResult(page.getTotal(), page.getResult());
        }
    }

    /**
     * 查询当前员工的未读通知数
     * @return
     */
    @Override
    public long countUnread() {
        return notificationMapper.countUnread(BaseContext.requireCurrentId(MessageConstant.EMPLOYEE_NOT_LOGIN));
    }

    /**
     * 将一条通知标记为已读
     * @param ids
     */
    @Override
    public void markRead(List<Long> ids) {
        Long employeeId = BaseContext.requireCurrentId(MessageConstant.EMPLOYEE_NOT_LOGIN);
        if (ids == null || ids.isEmpty() || ids.size() > MAX_PAGE_SIZE
                || ids.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new BaseException(MessageConstant.NOTIFICATION_IDS_INVALID);
        }
        notificationMapper.markRead(employeeId, ids);
    }
}

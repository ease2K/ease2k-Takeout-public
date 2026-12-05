package com.ease2k.mapper;

import com.ease2k.entity.Notification;
import com.github.pagehelper.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface NotificationMapper {

    /**
     * 插入一条通知
     * @param notification
     */
    void insert(Notification notification);

    /**
     * 分页查询当前员工的已读或未读通知
     * @param employeeId
     * @param read
     * @return
     */
    Page<Notification> page(@Param("employeeId") Long employeeId, @Param("read") boolean read);

    /**
     * 查询当前员工的未读通知数
     * @param employeeId
     * @return
     */
    long countUnread(@Param("employeeId") Long employeeId);

    /**
     * 将一条通知标记为已读
     * @param employeeId
     * @param ids
     */
    void markRead(@Param("employeeId") Long employeeId, @Param("ids") List<Long> ids);
}

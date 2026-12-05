package com.ease2k.controller.admin;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.authorization.RequiresAdminPermission;
import com.ease2k.config.OpenApiConfiguration;
import com.ease2k.result.PageResult;
import com.ease2k.result.Result;
import com.ease2k.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/admin/messages")
@RequiresAdminPermission(AdminPermission.ORDERS)
@RequiredArgsConstructor
@Tag(name = "通知中心")
@SecurityRequirement(name = OpenApiConfiguration.ADMIN_TOKEN_SCHEME)
public class NotificationController {

    private final NotificationService notificationService;

    /**
     * 分页查询当前员工的已读或未读通知
     * @param pageNum
     * @param pageSize
     * @param status
     * @return
     */
    @GetMapping("/page")
    @Operation(summary = "分页查询当前员工的已读或未读通知")
    public Result<PageResult> page(@RequestParam(defaultValue = "1") int pageNum,
                                   @RequestParam(defaultValue = "10") int pageSize,
                                   @RequestParam(defaultValue = "1") int status) {
        return Result.success(notificationService.page(pageNum, pageSize, status));
    }

    /**
     * 查询当前员工的未读通知数
     * @return
     */
    @GetMapping("/countUnread")
    @Operation(summary = "查询当前员工的未读通知数")
    public Result<Long> countUnread() {
        return Result.success(notificationService.countUnread());
    }

    /**
     * 将一条通知标记为已读
     * @param id
     * @return
     */
    @PutMapping("/{id}")
    @Operation(summary = "将一条通知标记为已读")
    public Result<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(List.of(id));
        return Result.success();
    }

    /**
     * 批量将通知标记为已读
     * @param ids
     * @return
     */
    @PutMapping("/batch")
    @Operation(summary = "批量将通知标记为已读")
    public Result<Void> markBatchRead(@RequestBody List<Long> ids) {
        notificationService.markRead(ids);
        return Result.success();
    }
}

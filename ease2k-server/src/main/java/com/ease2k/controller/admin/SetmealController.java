package com.ease2k.controller.admin;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.authorization.RequiresAdminPermission;
import com.ease2k.dto.SetmealDTO;
import com.ease2k.dto.SetmealPageQueryDTO;
import com.ease2k.result.PageResult;
import com.ease2k.result.Result;
import com.ease2k.service.SetmealService;
import com.ease2k.vo.SetmealVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 套餐管理
 */
@RestController("adminSetmealController")
@RequestMapping("/admin/setmeal")
@RequiresAdminPermission(AdminPermission.CATALOG)
@Tag(name = "套餐管理", description = "管理端套餐相关操作")
@Slf4j
@RequiredArgsConstructor
public class SetmealController {

    // 必需依赖由构造器统一注入。
    private final SetmealService setmealService;

    @PostMapping
    @Operation(summary = "新增套餐")
    public Result<Void> save(@RequestBody SetmealDTO setmealDTO) {
        log.info("新增套餐: {}", setmealDTO.getName());
        setmealService.saveWithDish(setmealDTO);
        return Result.success();
    }

    @GetMapping("/page")
    @Operation(summary = "套餐分页查询")
    public Result<PageResult> page(SetmealPageQueryDTO setmealPageQueryDTO) {
        return Result.success(setmealService.pageQuery(setmealPageQueryDTO));
    }

    @GetMapping("/{id}")
    @Operation(summary = "根据id查询套餐和包含的菜品")
    public Result<SetmealVO> getById(@PathVariable("id") Long id) {
        return Result.success(setmealService.getByIdWithDish(id));
    }

    @PutMapping
    @Operation(summary = "修改套餐")
    public Result<Void> update(@RequestBody SetmealDTO setmealDTO) {
        log.info("修改套餐: id={}", setmealDTO.getId());
        setmealService.update(setmealDTO);
        return Result.success();
    }

    @PostMapping("/status/{status}")
    @Operation(summary = "套餐起售、停售")
    public Result<Void> startOrStop(@PathVariable("status") Integer status, @RequestParam("id") Long id) {
        log.info("修改套餐售卖状态: id={}, status={}", id, status);
        setmealService.startOrStop(status, id);
        return Result.success();
    }

    @DeleteMapping
    @Operation(summary = "批量删除套餐")
    public Result<Void> delete(@RequestParam("ids") List<Long> ids) {
        log.info("批量删除套餐: {}", ids);
        setmealService.deleteBatch(ids);
        return Result.success();
    }
}

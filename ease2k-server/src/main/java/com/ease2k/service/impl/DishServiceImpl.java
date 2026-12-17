package com.ease2k.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.dto.DishDTO;
import com.ease2k.dto.DishPageQueryDTO;
import com.ease2k.entity.Dish;
import com.ease2k.entity.DishFlavor;
import com.ease2k.entity.Setmeal;
import com.ease2k.exception.BaseException;
import com.ease2k.exception.DeletionNotAllowedException;
import com.ease2k.mapper.CategoryMapper;
import com.ease2k.mapper.DishFlavorMapper;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.SetmealDishMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.result.PageResult;
import com.ease2k.service.DishCache;
import com.ease2k.service.DishService;
import com.ease2k.service.SetmealCache;
import com.ease2k.vo.DishVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class DishServiceImpl implements DishService {

    // 必需依赖由构造器统一注入。
    private final CategoryMapper categoryMapper;

    private final DishMapper dishMapper;

    private final DishFlavorMapper dishFlavorMapper;

    private final SetmealDishMapper setmealDishMapper;

    private final SetmealDrinkMapper setmealDrinkMapper;

    private final SetmealMapper setmealMapper;

    private final DishCache dishCache;

    private final SetmealCache setmealCache;

    /**
     * 新增菜品和口味数据
     * @param dishDTO
     */
    @Override
    @Transactional
    public void saveWithFlavor(DishDTO dishDTO) {
        // 锁住目标分类直到新增事务提交，防止分类被并发删除。
        if (dishDTO.getCategoryId() == null || categoryMapper.findIdForShare(dishDTO.getCategoryId()) == null) {
            throw new BaseException(MessageConstant.CATEGORY_NOT_FOUND);
        }

        //向菜品表插入一条数据
        Dish dish = new Dish();
        BeanUtils.copyProperties(dishDTO, dish);
        dishMapper.insert(dish);

        Long dishId = dish.getId(); //菜品id

        //向菜品口味表插入多条数据
        List<DishFlavor> flavors = dishDTO.getFlavors();
        if (flavors != null && flavors.size() > 0) {
            flavors.forEach(dishFlavor -> dishFlavor.setDishId(dishId));
            dishFlavorMapper.insertBatch(flavors);
        }
        dishCache.evictList(dish.getCategoryId());
        dishCache.evictDetail(dishId);
        dishCache.evictAdminPage();
    }
    /**
     * 菜品分页查询
     * @param dishPageQueryDTO 分页及筛选条件
     * @return 分页查询结果
     */
    @Override
    @Cacheable(sync = true, cacheNames = DishCache.ADMIN_PAGE, key = "'default'",
            condition = "#p0 != null && #p0.page == 1 && #p0.pageSize == 10"
                    + " && (#p0.name == null || #p0.name == '') && #p0.categoryId == null && #p0.status == null")
    public PageResult pageQuery(DishPageQueryDTO dishPageQueryDTO) {
        PageQuerySupport.validate(dishPageQueryDTO.getPage(), dishPageQueryDTO.getPageSize());
        PageHelper.startPage(dishPageQueryDTO.getPage(), dishPageQueryDTO.getPageSize());
        Page<DishVO> page = dishMapper.pageQuery(dishPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    /**
     * 批量删除菜品
     * @param ids
     */
    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        // 批量删除要求至少选择一项，且列表中不能有空 ID。
        if (ids == null || ids.isEmpty() || ids.stream().anyMatch(Objects::isNull)) {
            throw new BaseException(MessageConstant.DISH_DELETE_SELECTION_REQUIRED);
        }
        // 整批锁定并校验，避免部分删除或为每个 ID 单独查库。
        List<Long> uniqueIds = ids.stream().distinct().sorted().toList();
        List<Dish> dishes = dishMapper.listForUpdate(uniqueIds);
        if (dishes.size() != uniqueIds.size()) {
            throw new BaseException(MessageConstant.DISH_NOT_FOUND);
        }
        if (dishes.stream().anyMatch(dish -> StatusConstant.ENABLE.equals(dish.getStatus()))) {
            throw new DeletionNotAllowedException(MessageConstant.DISH_ON_SALE);
        }
        if (!setmealDishMapper.getSetmealIdsByDishIds(uniqueIds).isEmpty()) {
            throw new DeletionNotAllowedException(MessageConstant.DISH_BE_RELATED_BY_SETMEAL);
        }
        if (setmealDrinkMapper.referencesDishes(uniqueIds)) {
            throw new DeletionNotAllowedException(MessageConstant.DISH_USED_AS_DRINK);
        }

        dishFlavorMapper.deleteByDishIds(uniqueIds);
        dishMapper.deleteByIds(uniqueIds);
        uniqueIds.forEach(dishCache::evictDetail);
        dishes.stream().map(Dish::getCategoryId).distinct().forEach(dishCache::evictList);
        dishCache.evictAdminPage();
    }

    /**
     * 根据id查询菜品和对应的口味
     * @param id 菜品编号
     * @return 含口味的菜品详情
     */
    @Override
    @Cacheable(sync = true, cacheNames = DishCache.DETAIL, key = "#p0", condition = "#p0 != null")
    public DishVO getByIdWithFlavor(Long id) {
        //根据id查询菜品
        Dish dish = getRequiredDish(dishMapper.getById(id));
        //根据菜品id查询对应的口味数据
        List<DishFlavor> flavors = dishFlavorMapper.getByDishId(id);
        //封装数据
        DishVO dishVO = new DishVO();
        BeanUtils.copyProperties(dish, dishVO);
        dishVO.setFlavors(flavors);
        // 高频操作仅在调试时记录。
        log.debug("来源=数据库 缓存={} 键={}", DishCache.DETAIL, id);
        return dishVO;
    }

    /**
     * 修改菜品和对应的口味数据
     * @param dishDTO
     * @return 修改前的菜品分类 ID
     */
    @Override
    @Retryable(includes = PessimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 25)
    @Transactional
    public Long updateWithFlavor(DishDTO dishDTO) {
        // 部分更新未传分类时保留原分类。
        if (dishDTO.getCategoryId() != null && categoryMapper.findIdForShare(dishDTO.getCategoryId()) == null) {
            throw new BaseException(MessageConstant.CATEGORY_NOT_FOUND);
        }
        Long dishId = dishDTO.getId();
        Dish currentDish = getDishForUpdate(dishId);

        //更新菜品表数据
        Dish dish = new Dish();
        BeanUtils.copyProperties(dishDTO, dish);
        if (dish.getStatus() != null) {
            validateStatus(dish.getStatus());
        }
        updateDish(dish, currentDish);

        //更新菜品口味表数据
        List<DishFlavor> flavors = dishDTO.getFlavors();
        if (flavors != null) {
            dishFlavorMapper.deleteByDishId(dishId);
            if (!flavors.isEmpty()) {
                flavors.forEach(dishFlavor -> dishFlavor.setDishId(dishId));
                dishFlavorMapper.insertBatch(flavors);
            }
        }
        Long oldCategoryId = currentDish.getCategoryId();
        Long newCategoryId = dish.getCategoryId();
        dishCache.evictDetail(dishId);
        dishCache.evictList(oldCategoryId);
        if (newCategoryId != null && !Objects.equals(newCategoryId, oldCategoryId)) {
            dishCache.evictList(newCategoryId);
        }
        dishCache.evictAdminPage();
        return oldCategoryId;
    }

    @Override
    @Retryable(includes = PessimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 25)
    @Transactional
    public Long startOrStop(Integer status, Long id) {
        validateStatus(status);
        Dish currentDish = getDishForUpdate(id);
        updateDish(Dish.builder().id(id).status(status).build(), currentDish);
        Long categoryId = currentDish.getCategoryId();
        dishCache.evictDetail(id);
        dishCache.evictList(categoryId);
        dishCache.evictAdminPage();
        return categoryId;
    }

    private void updateDish(Dish dish, Dish currentDish) {
        dishMapper.update(dish);

        //停售时标记原本在售的套餐，起售时只恢复菜品已全部在售的联动停售套餐
        int changedSetmeals = 0;
        if (StatusConstant.DISABLE.equals(dish.getStatus())) {
            changedSetmeals = setmealMapper.suspendByDishId(dish.getId(), StatusConstant.ENABLE,
                    StatusConstant.DISABLE, dish.getUpdateTime(), dish.getUpdateUser());
        } else if (StatusConstant.ENABLE.equals(dish.getStatus())) {
            changedSetmeals = setmealMapper.resumeByDishId(dish.getId(), StatusConstant.ENABLE,
                    StatusConstant.DISABLE, dish.getUpdateTime(), dish.getUpdateUser());
        }

        //套餐详情会联查菜品的名称、图片和描述，更新这些字段时清理详情缓存
        boolean updateSetmealLists = changedSetmeals > 0;
        boolean updateDetailFields = dish.getName() != null || dish.getImage() != null || dish.getDescription() != null;
        if (updateSetmealLists || updateDetailFields) {
            List<Setmeal> setmeals = setmealMapper.listByDishId(dish.getId());
            if (updateSetmealLists) {
                setmealCache.evictAdminPage();
                setmeals.stream()
                        .map(Setmeal::getCategoryId)
                        .distinct()
                        .forEach(setmealCache::evictList);
            }
            if (updateDetailFields) {
                setmeals.forEach(setmeal -> setmealCache.evictDetail(setmeal.getId()));
            }
        }

        if (dish.getStatus() != null && !Objects.equals(dish.getStatus(), currentDish.getStatus())) {
            setmealDrinkMapper.listCategoryIdsByDishIds(List.of(dish.getId()))
                    .forEach(setmealCache::evictDrinkOptions);
        }
    }

    private void validateStatus(Integer status) {
        if (!StatusConstant.ENABLE.equals(status) && !StatusConstant.DISABLE.equals(status)) {
            throw new BaseException(MessageConstant.DISH_STATUS_INVALID);
        }
    }

    private Dish getDishForUpdate(Long id) {
        return getRequiredDish(id == null ? null : dishMapper.getByIdForUpdate(id));
    }

    private Dish getRequiredDish(Dish dish) {
        if (dish == null) {
            throw new BaseException(MessageConstant.DISH_NOT_FOUND);
        }
        return dish;
    }

    @Override
    public List<Dish> list(Long categoryId) {
        Dish dish = Dish.builder().categoryId(categoryId).status(StatusConstant.ENABLE).build();
        return dishMapper.list(dish);
    }

    /**
     * 根据分类id查询菜品和口味
     * @param dish 在售菜品查询条件
     * @return 含口味的菜品列表
     */
    @Override
    @Cacheable(sync = true, cacheNames = DishCache.LIST, key = "#p0.categoryId",
            condition = "#p0 != null && #p0.categoryId != null"
                    + " && #p0.status == T(com.ease2k.constant.StatusConstant).ENABLE")
    public List<DishVO> listWithFlavor(Dish dish) {
        log.debug("来源=数据库 缓存={} 键={}", DishCache.LIST, dish == null ? null : dish.getCategoryId());
        return withFlavors(dishMapper.list(dish));
    }

    /**
     * 缓存整份菜单的在售菜品及批量加载的口味。
     * @return 含口味的在售菜品列表
     */
    @Override
    @Cacheable(sync = true, cacheNames = DishCache.LIST, key = "'all'")
    public List<DishVO> listMenuWithFlavor() {
        return withFlavors(dishMapper.listMenu());
    }

    /** 按菜品编号分组回填口味。 */
    private List<DishVO> withFlavors(List<Dish> dishList) {
        // 空分类跳过 IN 查询，没有口味的菜品仍返回空列表。
        Map<Long, List<DishFlavor>> flavors = dishList.isEmpty() ? Map.of()
                : dishFlavorMapper.listByDishIds(dishList.stream().map(Dish::getId).toList()).stream()
                        .collect(Collectors.groupingBy(DishFlavor::getDishId));
        List<DishVO> dishVOList = new ArrayList<>(dishList.size());
        for(Dish d : dishList) {
            DishVO dishVO = new DishVO();
            BeanUtils.copyProperties(d, dishVO);
            dishVO.setFlavors(flavors.getOrDefault(d.getId(), List.of()));
            dishVOList.add(dishVO);
        }
        return dishVOList;
    }
}

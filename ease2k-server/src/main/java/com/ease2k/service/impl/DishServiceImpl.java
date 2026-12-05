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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@Slf4j
public class DishServiceImpl implements DishService {

    @Autowired
    private DishMapper dishMapper;

    @Autowired
    private DishFlavorMapper dishFlavorMapper;

    @Autowired
    private SetmealDishMapper setmealDishMapper;

    @Autowired
    private SetmealDrinkMapper setmealDrinkMapper;

    @Autowired
    private SetmealMapper setmealMapper;

    @Autowired
    private DishCache dishCache;

    @Autowired
    private SetmealCache setmealCache;

    /**
     * 新增菜品和口味数据
     * @param dishDTO
     */
    @Override
    @Transactional
    public void saveWithFlavor(DishDTO dishDTO) {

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
     * @param dishPageQueryDTO
     * @return
     */
    @Override
    @Cacheable(cacheNames = DishCache.ADMIN_PAGE, key = "'default'",
            condition = "#p0 != null && #p0.page == 1 && #p0.pageSize == 10"
                    + " && (#p0.name == null || #p0.name == '') && #p0.categoryId == null && #p0.status == null")
    public PageResult pageQuery(DishPageQueryDTO dishPageQueryDTO) {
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
        //查询菜品状态，确定是否在售
        Set<Long> categoryIds = new HashSet<>();
        for (Long id : ids) {
            Dish dish = getRequiredDish(dishMapper.getByIdForUpdate(id));
            if (dish.getStatus() == StatusConstant.ENABLE) {
                throw new DeletionNotAllowedException(MessageConstant.DISH_ON_SALE);
            }
            categoryIds.add(dish.getCategoryId());
        }

        //查询菜品状态，确认是否在套餐中
        List<Long> setmealIds = setmealDishMapper.getSetmealIdsByDishIds(ids);
        if (setmealIds != null && !setmealIds.isEmpty()) {
            throw new DeletionNotAllowedException(MessageConstant.DISH_BE_RELATED_BY_SETMEAL);
        }

        List<Long> drinkCategoryIds = setmealDrinkMapper.listCategoryIdsByDishIds(ids);
        //删除菜品数据
        for (Long id : ids) {
            dishMapper.deleteById(id);
            //删除菜品关联的口味数据
            dishFlavorMapper.deleteByDishId(id);
            dishCache.evictDetail(id);
        }
        categoryIds.forEach(dishCache::evictList);
        drinkCategoryIds.forEach(setmealCache::evictDrinkOptions);
        dishCache.evictAdminPage();
    }

    /**
     * 根据id查询菜品和对应的口味
     * @param id
     * @return
     */
    @Override
    @Cacheable(cacheNames = DishCache.DETAIL, key = "#p0", condition = "#p0 != null")
    public DishVO getByIdWithFlavor(Long id) {
        //根据id查询菜品
        Dish dish = getRequiredDish(dishMapper.getById(id));
        //根据菜品id查询对应的口味数据
        List<DishFlavor> flavors = dishFlavorMapper.getByDishId(id);
        //封装数据
        DishVO dishVO = new DishVO();
        BeanUtils.copyProperties(dish, dishVO);
        dishVO.setFlavors(flavors);
        log.info("来源=数据库 缓存={} 键={}", DishCache.DETAIL, id);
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
            throw new BaseException("菜品状态不正确");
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
     * @param dish
     * @return
     */
    @Override
    @Cacheable(cacheNames = DishCache.LIST, key = "#p0.categoryId",
            condition = "#p0 != null && #p0.categoryId != null"
                    + " && #p0.status == T(com.ease2k.constant.StatusConstant).ENABLE")
    public List<DishVO> listWithFlavor(Dish dish) {
        List<Dish> dishList = dishMapper.list(dish);
        List<DishVO> dishVOList = new ArrayList<>();
        for(Dish d : dishList) {
            DishVO dishVO = new DishVO();
            BeanUtils.copyProperties(d, dishVO);
            List<DishFlavor> flavors = dishFlavorMapper.getByDishId(d.getId());
            dishVO.setFlavors(flavors);
            dishVOList.add(dishVO);
        }
        log.info("来源=数据库 缓存={} 键={}", DishCache.LIST, dish == null ? null : dish.getCategoryId());
        return dishVOList;
    }
}

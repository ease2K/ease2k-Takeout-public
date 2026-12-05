package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.dto.SetmealDTO;
import com.ease2k.dto.SetmealPageQueryDTO;
import com.ease2k.entity.Setmeal;
import com.ease2k.entity.SetmealDish;
import com.ease2k.exception.BaseException;
import com.ease2k.exception.DeletionNotAllowedException;
import com.ease2k.exception.SetmealEnableFailedException;
import com.ease2k.mapper.SetmealDishMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.result.PageResult;
import com.ease2k.service.SetmealCache;
import com.ease2k.service.SetmealService;
import com.ease2k.vo.DishItemVO;
import com.ease2k.vo.SetmealVO;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
@Slf4j
public class SetmealServiceImpl implements SetmealService {

    @Autowired
    private SetmealMapper setmealMapper;

    @Autowired
    private SetmealDishMapper setmealDishMapper;

    @Autowired
    private SetmealDrinkMapper setmealDrinkMapper;

    @Autowired
    private SetmealCache setmealCache;

    /**
     * 新增套餐和菜品关联数据
     * @param setmealDTO
     */
    @Override
    @Retryable(includes = PessimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 25)
    @Transactional
    public void saveWithDish(SetmealDTO setmealDTO) {
        Setmeal setmeal = new Setmeal();
        BeanUtils.copyProperties(setmealDTO, setmeal, "id");
        if (setmeal.getStatus() == null) {
            setmeal.setStatus(StatusConstant.DISABLE);
        }
        validateStatus(setmeal.getStatus());

        setmealMapper.insert(setmeal);
        Long setmealId = setmeal.getId();
        insertSetmealDishes(setmealId, setmealDTO.getSetmealDishes());
        checkCanEnable(setmealId, setmeal.getStatus());

        //分类列表和新套餐 ID 对应的详情可能已经缓存了空结果
        setmealCache.evictList(setmeal.getCategoryId());
        setmealCache.evictDetail(setmealId);
        setmealCache.evictAdminPage();
    }

    /**
     * 分页查询
     * @param setmealPageQueryDTO
     * @return
     */
    @Override
    @Cacheable(cacheNames = SetmealCache.ADMIN_PAGE, key = "'default'",
            condition = "#p0 != null && #p0.page == 1 && #p0.pageSize == 10"
                    + " && (#p0.name == null || #p0.name == '') && #p0.categoryId == null && #p0.status == null")
    public PageResult pageQuery(SetmealPageQueryDTO setmealPageQueryDTO) {
        PageHelper.startPage(setmealPageQueryDTO.getPage(), setmealPageQueryDTO.getPageSize());
        Page<SetmealVO> page = setmealMapper.pageQuery(setmealPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    /**
     * 根据id查询套餐和菜品关联数据
     * @param id
     * @return
     */
    @Override
    @Transactional(readOnly = true)
    public SetmealVO getByIdWithDish(Long id) {
        SetmealVO setmealVO = setmealMapper.getById(id);
        if (setmealVO == null) {
            throw new BaseException(MessageConstant.SETMEAL_NOT_FOUND);
        }
        setmealVO.setSetmealDishes(setmealDishMapper.getBySetmealId(id));
        return setmealVO;
    }

    /**
     * 修改套餐和菜品关联数据
     * @param setmealDTO
     */
    @Override
    @Retryable(includes = PessimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 25)
    @Transactional
    public void update(SetmealDTO setmealDTO) {
        Long setmealId = setmealDTO.getId();
        Setmeal currentSetmeal = getRequiredSetmealForUpdate(setmealId);
        Setmeal setmeal = new Setmeal();
        BeanUtils.copyProperties(setmealDTO, setmeal);
        Integer requestedStatus = setmeal.getStatus();
        if (requestedStatus != null) {
            validateStatus(requestedStatus);
            //编辑表单可能提交原状态，只有状态实际变化时才覆盖联动标记
            if (!Objects.equals(requestedStatus, currentSetmeal.getStatus())) {
                setmeal.setAutoResume(false);
            }
        }

        List<SetmealDish> setmealDishes = setmealDTO.getSetmealDishes();
        if (setmealDishes != null) {
            setmealDishMapper.deleteBySetmealId(setmealId);
            insertSetmealDishes(setmealId, setmealDishes);
        }

        Integer status = requestedStatus == null ? currentSetmeal.getStatus() : requestedStatus;
        checkCanEnable(setmealId, status);
        if (setmealDishes != null && setmeal.getAutoResume() == null
                && Boolean.TRUE.equals(currentSetmeal.getAutoResume())) {
            //修改套餐组成后，如果全部菜品已在售，也可以结束联动停售
            List<Integer> dishStatuses = setmealDishMapper.getDishStatusesForShare(setmealId);
            if (!dishStatuses.isEmpty() && dishStatuses.stream().allMatch(StatusConstant.ENABLE::equals)) {
                setmeal.setStatus(StatusConstant.ENABLE);
                setmeal.setAutoResume(false);
            }
        }
        setmealMapper.update(setmeal);

        //套餐换分类时，原分类移出套餐，新分类加入套餐，两份列表都需要更新
        setmealCache.evictList(currentSetmeal.getCategoryId());
        Long newCategoryId = setmeal.getCategoryId();
        if (newCategoryId != null && !newCategoryId.equals(currentSetmeal.getCategoryId())) {
            setmealCache.evictList(newCategoryId);
        }
        setmealCache.evictDetail(setmealId);
        setmealCache.evictAdminPage();
    }

    /**
     * 套餐启用、禁用
     * @param status
     * @param id
     */
    @Override
    @Retryable(includes = PessimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 25)
    @Transactional
    public void startOrStop(Integer status, Long id) {
        validateStatus(status);
        Setmeal currentSetmeal = getRequiredSetmealForUpdate(id);
        checkCanEnable(id, status);
        Setmeal setmeal = Setmeal.builder().id(id).status(status).autoResume(false).build();
        setmealMapper.update(setmeal);
        setmealCache.evictList(currentSetmeal.getCategoryId());
        setmealCache.evictAdminPage();
    }

    /**
     * 批量删除已停售的套餐及其菜品关联
     * @param ids 套餐id
     */
    @Override
    @Retryable(includes = PessimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 25)
    @Transactional
    public void deleteBatch(List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.stream().anyMatch(Objects::isNull)) {
            throw new BaseException("请选择要删除的套餐");
        }

        //按id顺序加锁，先校验整批套餐，再删除套餐和菜品关联
        List<Setmeal> setmeals = ids.stream().distinct().sorted().map(this::getRequiredSetmealForUpdate).toList();
        for (Setmeal setmeal : setmeals) {
            if (StatusConstant.ENABLE.equals(setmeal.getStatus())) {
                throw new DeletionNotAllowedException(MessageConstant.SETMEAL_ON_SALE);
            }
        }

        for (Setmeal setmeal : setmeals) {
            setmealDishMapper.deleteBySetmealId(setmeal.getId());
            setmealMapper.deleteById(setmeal.getId());
            setmealCache.evictDetail(setmeal.getId());
        }
        setmeals.stream().map(Setmeal::getCategoryId).distinct().forEach(setmealCache::evictList);
        setmealCache.evictAdminPage();
    }

    /**
     * 按条件查询套餐，仅缓存按分类 ID 查询的在售套餐列表
     * @param setmeal 查询条件
     * @return 套餐列表
     */
    @Override
    @Cacheable(cacheNames = SetmealCache.LIST, key = "#p0.categoryId",
            condition = "#p0 != null && #p0.categoryId != null"
                    + " && #p0.status == T(com.ease2k.constant.StatusConstant).ENABLE")
    public List<Setmeal> list(Setmeal setmeal) {
        List<Setmeal> setmeals = setmealMapper.list(setmeal);
        log.info("来源=数据库 缓存={} 键={}", SetmealCache.LIST, setmeal == null ? null : setmeal.getCategoryId());
        return setmeals;
    }

    /** 查询菜单展示用的饮品选项，按套餐分类批量加载。 */
    @Override
    @Cacheable(cacheNames = SetmealCache.DRINK_OPTIONS, key = SetmealCache.DRINK_OPTIONS_KEY)
    public List<DrinkOption> listMenuDrinkOptions(Long categoryId) {
        return setmealDrinkMapper.listByCategoryId(categoryId);
    }

    /**
     * 根据套餐 ID 查询包含的菜品列表，缓存键使用套餐 ID
     * @param id 套餐 ID
     * @return 套餐包含的菜品列表
     */
    @Override
    @Cacheable(cacheNames = SetmealCache.DETAIL, key = "#p0", condition = "#p0 != null")
    public List<DishItemVO> getDishItemById(Long id) {
        List<DishItemVO> dishes = setmealDishMapper.getDishItemBySetmealId(id);
        log.info("来源=数据库 缓存={} 键={}", SetmealCache.DETAIL, id);
        return dishes;
    }

    /**
     * 插入套餐和菜品关联数据
     * @param setmealId
     * @param setmealDishes
     */
    private void insertSetmealDishes(Long setmealId, List<SetmealDish> setmealDishes) {
        if (setmealDishes != null && !setmealDishes.isEmpty()) {
            setmealDishes.forEach(setmealDish -> setmealDish.setSetmealId(setmealId));
            setmealDishMapper.insertBatch(setmealDishes);
        }
    }

    /**
     * 根据id查询套餐，若不存在则抛出异常
     * @param id
     * @return
     */
    private Setmeal getRequiredSetmealForUpdate(Long id) {
        Setmeal setmeal = id == null ? null : setmealMapper.getByIdForUpdate(id);
        if (setmeal == null) {
            throw new BaseException(MessageConstant.SETMEAL_NOT_FOUND);
        }
        return setmeal;
    }

    /**
     * 验证套餐状态是否合法
     * @param status
     */
    private void validateStatus(Integer status) {
        if (!StatusConstant.ENABLE.equals(status) && !StatusConstant.DISABLE.equals(status)) {
            throw new BaseException("套餐状态不正确");
        }
    }

    /**
     * 检查套餐是否可以启用
     * @param setmealId
     * @param status
     */
    private void checkCanEnable(Long setmealId, Integer status) {
        if (StatusConstant.ENABLE.equals(status)
                && setmealDishMapper.getDishStatusesForShare(setmealId).stream()
                .anyMatch(dishStatus -> !StatusConstant.ENABLE.equals(dishStatus))) {
            throw new SetmealEnableFailedException(MessageConstant.SETMEAL_ENABLE_FAILED);
        }
    }
}

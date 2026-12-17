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
import com.ease2k.mapper.CategoryMapper;
import com.ease2k.mapper.SetmealDishMapper;
import com.ease2k.mapper.SetmealDishMapper.DishState;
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
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@Slf4j
@RequiredArgsConstructor
public class SetmealServiceImpl implements SetmealService {

    // 必需依赖由构造器统一注入。
    private final CategoryMapper categoryMapper;

    private final SetmealMapper setmealMapper;

    private final SetmealDishMapper setmealDishMapper;

    private final SetmealDrinkMapper setmealDrinkMapper;

    private final SetmealCache setmealCache;

    /**
     * 新增套餐和菜品关联数据
     * @param setmealDTO
     */
    @Override
    @Retryable(includes = PessimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 25)
    @Transactional
    public void saveWithDish(SetmealDTO setmealDTO) {
        // 锁住目标分类直到新增事务提交，防止分类被并发删除。
        if (setmealDTO.getCategoryId() == null || categoryMapper.findIdForShare(setmealDTO.getCategoryId()) == null) {
            throw new BaseException(MessageConstant.CATEGORY_NOT_FOUND);
        }
        Setmeal setmeal = new Setmeal();
        BeanUtils.copyProperties(setmealDTO, setmeal, "id");
        if (setmeal.getStatus() == null) {
            setmeal.setStatus(StatusConstant.DISABLE);
        }
        validateStatus(setmeal.getStatus());

        setmealMapper.insert(setmeal);
        Long setmealId = setmeal.getId();
        insertSetmealDishes(setmealId, setmealDTO.getSetmealDishes());
        validateComposition(setmealId, setmeal.getStatus());

        //分类列表和新套餐 ID 对应的详情可能已经缓存了空结果
        setmealCache.evictList(setmeal.getCategoryId());
        setmealCache.evictDetail(setmealId);
        setmealCache.evictAdminPage();
    }

    /**
     * 分页查询
     * @param setmealPageQueryDTO 分页及筛选条件
     * @return 分页查询结果
     */
    @Override
    @Cacheable(sync = true, cacheNames = SetmealCache.ADMIN_PAGE, key = "'default'",
            condition = "#p0 != null && #p0.page == 1 && #p0.pageSize == 10"
                    + " && (#p0.name == null || #p0.name == '') && #p0.categoryId == null && #p0.status == null")
    public PageResult pageQuery(SetmealPageQueryDTO setmealPageQueryDTO) {
        PageQuerySupport.validate(setmealPageQueryDTO.getPage(), setmealPageQueryDTO.getPageSize());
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
        // 部分更新未传分类时保留原分类。
        if (setmealDTO.getCategoryId() != null && categoryMapper.findIdForShare(setmealDTO.getCategoryId()) == null) {
            throw new BaseException(MessageConstant.CATEGORY_NOT_FOUND);
        }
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
        // 草稿允许空套餐或停售菜品，自动恢复仍需整份套餐均可售。
        if (setmealDishes != null || StatusConstant.ENABLE.equals(status)) {
            boolean ready = validateComposition(setmealId, status);
            if (ready && setmealDishes != null && setmeal.getAutoResume() == null
                    && Boolean.TRUE.equals(currentSetmeal.getAutoResume())) {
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
        if (StatusConstant.ENABLE.equals(status)) {
            validateComposition(id, status);
        }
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
        // 批量删除要求至少选择一项，且列表中不能有空 ID。
        if (ids == null || ids.isEmpty() || ids.stream().anyMatch(Objects::isNull)) {
            throw new BaseException(MessageConstant.SETMEAL_DELETE_SELECTION_REQUIRED);
        }

        // 去重后按主键顺序批量锁定，全部通过后才删除关联和主记录。
        List<Long> uniqueIds = ids.stream().distinct().sorted().toList();
        List<Setmeal> setmeals = setmealMapper.listForUpdate(uniqueIds);
        if (setmeals.size() != uniqueIds.size()) {
            throw new BaseException(MessageConstant.SETMEAL_NOT_FOUND);
        }
        if (setmeals.stream().anyMatch(item -> StatusConstant.ENABLE.equals(item.getStatus()))) {
            throw new DeletionNotAllowedException(MessageConstant.SETMEAL_ON_SALE);
        }
        setmealDishMapper.deleteBySetmealIds(uniqueIds);
        setmealMapper.deleteByIds(uniqueIds);
        uniqueIds.forEach(setmealCache::evictDetail);
        setmeals.stream().map(Setmeal::getCategoryId).distinct().forEach(setmealCache::evictList);
        setmealCache.evictAdminPage();
    }

    /**
     * 按条件查询套餐，仅缓存在售套餐，完整列表与各分类分别存储
     * @param setmeal 查询条件
     * @return 套餐列表
     */
    @Override
    @Cacheable(sync = true, cacheNames = SetmealCache.LIST, key = "#p0.categoryId == null ? 'all' : #p0.categoryId",
            condition = "#p0 != null"
                    + " && #p0.status == T(com.ease2k.constant.StatusConstant).ENABLE")
    public List<Setmeal> list(Setmeal setmeal) {
        List<Setmeal> setmeals = setmealMapper.list(setmeal);
        // 高频操作仅在调试时记录。
        log.debug("来源=数据库 缓存={} 键={}", SetmealCache.LIST, setmeal == null ? null : setmeal.getCategoryId());
        return setmeals;
    }

    /**
     * 查询菜单展示用的饮品选项，按套餐分类批量加载。
     * @param categoryId 套餐分类编号，空值表示全部分类
     * @return 可选饮品列表
     */
    @Override
    @Cacheable(sync = true, cacheNames = SetmealCache.DRINK_OPTIONS, key = SetmealCache.DRINK_OPTIONS_KEY)
    public List<DrinkOption> listMenuDrinkOptions(Long categoryId) {
        return setmealDrinkMapper.listByCategoryId(categoryId);
    }

    /**
     * 根据套餐 ID 查询包含的菜品列表，缓存键使用套餐 ID
     * @param id 套餐 ID
     * @return 套餐包含的菜品列表
     */
    @Override
    @Cacheable(sync = true, cacheNames = SetmealCache.DETAIL, key = "#p0", condition = "#p0 != null")
    public List<DishItemVO> getDishItemById(Long id) {
        List<DishItemVO> dishes = setmealDishMapper.getDishItemBySetmealId(id);
        log.debug("来源=数据库 缓存={} 键={}", SetmealCache.DETAIL, id);
        return dishes;
    }

    /**
     * 插入套餐和菜品关联数据
     * @param setmealId
     * @param setmealDishes
     */
    private void insertSetmealDishes(Long setmealId, List<SetmealDish> setmealDishes) {
        if (setmealDishes == null || setmealDishes.isEmpty()) {
            return;
        }
        // 写入前检查请求，防止无效数据先触发数据库约束错误。
        Set<Long> ids = new HashSet<>();
        for (SetmealDish dish : setmealDishes) {
            if (dish == null) {
                throw new BaseException(MessageConstant.SETMEAL_INVALID_DISH);
            }
            validateDish(dish.getDishId(), dish.getCopies(), ids);
            dish.setSetmealId(setmealId);
        }
        setmealDishMapper.insertBatch(setmealDishes);
    }

    /** 同一套餐内的菜品只能出现一次，数量通过份数表示。 */
    private void validateDish(Long dishId, Integer copies, Set<Long> ids) {
        if (dishId == null || copies == null || copies <= 0) {
            throw new BaseException(MessageConstant.SETMEAL_INVALID_DISH);
        }
        if (!ids.add(dishId)) {
            throw new BaseException(MessageConstant.SETMEAL_DUPLICATE_DISH);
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
            throw new BaseException(MessageConstant.SETMEAL_STATUS_INVALID);
        }
    }

    /**
     * 校验当前关联，返回套餐是否具备启售条件。
     * 修改关联后也检查草稿，防止引用并发删除的菜品。
     */
    private boolean validateComposition(Long setmealId, Integer status) {
        List<DishState> states = setmealDishMapper.listStatesForShare(setmealId);
        boolean ready = !states.isEmpty();
        Set<Long> ids = new HashSet<>();
        for (DishState state : states) {
            validateDish(state.dishId(), state.copies(), ids);
            if (state.status() == null) {
                throw new BaseException(MessageConstant.DISH_NOT_FOUND);
            }
            ready &= StatusConstant.ENABLE.equals(state.status());
        }
        if (StatusConstant.ENABLE.equals(status) && !ready) {
            throw new SetmealEnableFailedException(states.isEmpty()
                    ? MessageConstant.SETMEAL_EMPTY : MessageConstant.SETMEAL_ENABLE_FAILED);
        }
        return ready;
    }
}

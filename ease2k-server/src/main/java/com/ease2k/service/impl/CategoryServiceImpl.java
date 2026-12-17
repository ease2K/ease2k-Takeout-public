package com.ease2k.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.CategoryDTO;
import com.ease2k.dto.CategoryPageQueryDTO;
import com.ease2k.entity.Category;
import com.ease2k.exception.DeletionNotAllowedException;
import com.ease2k.mapper.CategoryMapper;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.result.PageResult;
import com.ease2k.service.CategoryCache;
import com.ease2k.service.CategoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 分类业务层
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

    // 必需依赖由构造器统一注入。
    private final CategoryMapper categoryMapper;
    private final DishMapper dishMapper;
    private final SetmealMapper setmealMapper;
    private final CategoryCache categoryCache;

    /**
     * 新增分类
     * @param categoryDTO 分类资料，变更与失效任务同事务提交
     */
    @Override
    @Transactional
    public void save(CategoryDTO categoryDTO) {
        Category category = new Category();
        //属性拷贝
        BeanUtils.copyProperties(categoryDTO, category);

        //分类状态默认为禁用状态0
        category.setStatus(StatusConstant.DISABLE);

        //设置创建时间、修改时间、创建人、修改人
        /*category.setCreateTime(LocalDateTime.now());
        category.setUpdateTime(LocalDateTime.now());
        category.setCreateUser(BaseContext.getCurrentId());
        category.setUpdateUser(BaseContext.getCurrentId());*/

        categoryMapper.insert(category);
        categoryCache.evictLists();
    }

    /**
     * 分页查询
     * @param categoryPageQueryDTO 分页及筛选条件
     * @return 分页查询结果
     */
    @Override
    @Cacheable(sync = true, cacheNames = CategoryCache.ADMIN_PAGE, key = "'default'",
            condition = "#p0 != null && #p0.page == 1 && #p0.pageSize == 10"
                    + " && (#p0.name == null || #p0.name == '') && #p0.type == null")
    public PageResult pageQuery(CategoryPageQueryDTO categoryPageQueryDTO) {
        PageQuerySupport.validate(categoryPageQueryDTO.getPage(), categoryPageQueryDTO.getPageSize());
        PageHelper.startPage(categoryPageQueryDTO.getPage(),categoryPageQueryDTO.getPageSize());
        //下一条sql进行分页，自动加入limit关键字分页
        Page<Category> page = categoryMapper.pageQuery(categoryPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    /**
     * 根据id删除分类
     * @param id
     */
    @Override
    @Transactional
    public void deleteById(Long id) {
        // 先取得独占锁，再读取关联，避免两次检查之间有商品移入。
        if (categoryMapper.findIdForUpdate(id) == null) {
            throw new DeletionNotAllowedException(MessageConstant.CATEGORY_NOT_FOUND);
        }
        if (dishMapper.existsByCategoryId(id)) {
            throw new DeletionNotAllowedException(MessageConstant.CATEGORY_BE_RELATED_BY_DISH);
        }
        if (setmealMapper.existsByCategoryId(id)) {
            throw new DeletionNotAllowedException(MessageConstant.CATEGORY_BE_RELATED_BY_SETMEAL);
        }

        categoryMapper.deleteById(id);
        categoryCache.evictLists();
    }

    /**
     * 修改分类
     * @param categoryDTO 分类资料，变更与失效任务同事务提交
     */
    @Override
    @Transactional
    public void update(CategoryDTO categoryDTO) {
        Category category = new Category();
        BeanUtils.copyProperties(categoryDTO,category);


        //设置修改时间、修改人
        /*
        category.setUpdateTime(LocalDateTime.now());
        category.setUpdateUser(BaseContext.getCurrentId());*/

        categoryMapper.update(category);
        categoryCache.evictLists();
        if (category.getName() != null) {
            categoryCache.evictProductPages();
        }
    }

    /**
     * 启用、禁用分类
     * @param status 目标状态
     * @param id 分类编号
     */
    @Override
    @Transactional
    public void startOrStop(Integer status, Long id) {
        Category category = Category.builder()
                .id(id)
                .status(status)
                .updateTime(LocalDateTime.now())
                .updateUser(BaseContext.getCurrentId())
                .build();
        categoryMapper.update(category);
        categoryCache.evictLists();
    }

    /**
     * 根据类型查询分类
     * @param type 分类类型，空值表示全部
     * @return 分类列表
     */
    @Override
    @Cacheable(sync = true, cacheNames = CategoryCache.LIST, key = "#p0 == null ? 'all' : #p0.toString()",
            condition = "#p0 == null || #p0 == 1 || #p0 == 2")
    public List<Category> list(Integer type) {
        return categoryMapper.list(type);
    }
}

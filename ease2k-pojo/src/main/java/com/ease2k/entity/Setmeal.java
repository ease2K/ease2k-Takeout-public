package com.ease2k.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ease2k.vo.SetmealDrinkOptionVO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 套餐
 */
@Data
// 本地菜单缓存复制可变对象，嵌套集合由缓存层单独处理。
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Setmeal implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    //分类id
    private Long categoryId;

    //套餐名称
    private String name;

    //套餐价格
    private BigDecimal price;

    //状态 0:停用 1:启用
    private Integer status;

    //是否因菜品停售而等待自动起售
    @JsonIgnore
    private Boolean autoResume;

    //描述信息
    private String description;

    //图片
    private String image;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private Long createUser;

    private Long updateUser;

    //每份套餐可选饮品的杯数
    private Integer drinkCount;

    private List<SetmealDrinkOptionVO> drinkOptions;
}

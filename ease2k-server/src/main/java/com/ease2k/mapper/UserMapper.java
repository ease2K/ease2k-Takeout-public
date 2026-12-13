package com.ease2k.mapper;

import com.ease2k.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface UserMapper {

    /** 按自然日聚合，缺失日期由业务层补零。 */
    record DailyUser(LocalDate day, int added) {
    }

    /** 按左闭右开的时间区间批量统计，避免逐日查询。 */
    List<DailyUser> dailyUsers(@Param("begin") LocalDateTime begin, @Param("end") LocalDateTime end);

    /**
     * 根据openid查询用户
     * @param openid
     * @return
     */
    @Select("SELECT * FROM user WHERE openid = #{openid}")
    User getByOpenid(String openid);

    /**
     * 新增用户
     * @param user
     */
    void insert(User user);

    /**
     * 根据动态条件查询用户数量
     *
     * @param map
     * @return
     */
    Integer countByMap(Map map);
}

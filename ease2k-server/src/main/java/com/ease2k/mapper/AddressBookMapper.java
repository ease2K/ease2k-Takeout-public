package com.ease2k.mapper;

import com.ease2k.entity.AddressBook;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface AddressBookMapper {

    /**
     * 条件查询
     * @param addressBook
     * @return
     */
    List<AddressBook> list(AddressBook addressBook);

    /**
     * 新增
     * @param addressBook
     */
    @Insert("insert into address_book" +
            "        (user_id, consignee, phone, sex, province_code, province_name, city_code, city_name, district_code," +
            "         district_name, detail, label, is_default)" +
            "        values (#{userId}, #{consignee}, #{phone}, #{sex}, #{provinceCode}, #{provinceName}, #{cityCode}, #{cityName}," +
            "                #{districtCode}, #{districtName}, #{detail}, #{label}, #{isDefault})")
    void insert(AddressBook addressBook);

    /**
     * 查询当前用户的指定地址
     */
    @Select("select * from address_book where id = #{id} and user_id = #{userId}")
    AddressBook getById(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * 根据id修改
     * @param addressBook
     */
    int update(AddressBook addressBook);

    /**
     * 清除当前用户的默认地址
     */
    @Update("update address_book set is_default = 0 where user_id = #{userId}")
    void clearDefaultByUserId(@Param("userId") Long userId);

    /**
     * 设置当前用户的默认地址
     */
    @Update("update address_book set is_default = 1 where id = #{id} and user_id = #{userId}")
    int setDefaultById(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * 删除当前用户的指定地址
     */
    @Delete("delete from address_book where id = #{id} and user_id = #{userId}")
    int deleteById(@Param("id") Long id, @Param("userId") Long userId);

}

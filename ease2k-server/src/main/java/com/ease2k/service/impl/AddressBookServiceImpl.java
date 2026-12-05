package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.entity.AddressBook;
import com.ease2k.exception.AddressBookBusinessException;
import com.ease2k.exception.UserNotLoginException;
import com.ease2k.mapper.AddressBookMapper;
import com.ease2k.service.AddressBookService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@Slf4j
public class AddressBookServiceImpl implements AddressBookService {
    private static final String ADDRESS_NOT_FOUND = "地址不存在";

    @Autowired
    private AddressBookMapper addressBookMapper;

    /**
     * 条件查询
     *
     * @param addressBook
     * @return
     */
    @Override
    public List<AddressBook> list(AddressBook addressBook) {
        addressBook.setUserId(getCurrentUserId());
        return addressBookMapper.list(addressBook);
    }

    /**
     * 新增地址
     *
     * @param addressBook
     */
    @Override
    public void save(AddressBook addressBook) {
        addressBook.setUserId(getCurrentUserId());
        addressBook.setIsDefault(0);
        addressBookMapper.insert(addressBook);
    }

    /**
     * 根据id查询
     *
     * @param id
     * @return
     */
    @Override
    public AddressBook getById(Long id) {
        validateAddressId(id);
        AddressBook addressBook = addressBookMapper.getById(id, getCurrentUserId());
        if (addressBook == null) {
            throw new AddressBookBusinessException(ADDRESS_NOT_FOUND);
        }
        return addressBook;
    }

    /**
     * 根据id修改地址
     *
     * @param addressBook
     */
    @Override
    public void update(AddressBook addressBook) {
        Long id = addressBook.getId();
        validateAddressId(id);
        if (!hasAddressChanges(addressBook)) {
            throw new AddressBookBusinessException("请填写需要修改的地址信息");
        }
        Long userId = getCurrentUserId();
        addressBook.setUserId(userId);
        // 部分 JDBC 配置只统计实际变化的行，原样保存时需确认地址仍然存在。
        if (addressBookMapper.update(addressBook) == 0 && addressBookMapper.getById(id, userId) == null) {
            throw new AddressBookBusinessException(ADDRESS_NOT_FOUND);
        }
    }

    /**
     * 设置默认地址
     *
     * @param addressBook
     */
    @Transactional
    @Override
    public void setDefault(AddressBook addressBook) {
        Long id = addressBook.getId();
        validateAddressId(id);
        Long userId = getCurrentUserId();
        // 先更新该用户的所有地址，使同一用户的并发切换在这里串行。
        addressBookMapper.clearDefaultByUserId(userId);
        if (addressBookMapper.setDefaultById(id, userId) == 0) {
            throw new AddressBookBusinessException(ADDRESS_NOT_FOUND);
        }
    }

    /**
     * 根据id删除地址
     *
     * @param id
     */
    @Override
    public void deleteById(Long id) {
        validateAddressId(id);
        if (addressBookMapper.deleteById(id, getCurrentUserId()) == 0) {
            throw new AddressBookBusinessException(ADDRESS_NOT_FOUND);
        }
    }

    private Long getCurrentUserId() {
        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            throw new UserNotLoginException(MessageConstant.USER_NOT_LOGIN);
        }
        return userId;
    }

    private void validateAddressId(Long id) {
        if (id == null || id <= 0) {
            throw new AddressBookBusinessException("地址 ID 无效");
        }
    }

    private boolean hasAddressChanges(AddressBook addressBook) {
        return addressBook.getConsignee() != null || addressBook.getSex() != null || addressBook.getPhone() != null
                || addressBook.getProvinceCode() != null || addressBook.getProvinceName() != null
                || addressBook.getCityCode() != null || addressBook.getCityName() != null
                || addressBook.getDistrictCode() != null || addressBook.getDistrictName() != null
                || addressBook.getDetail() != null || addressBook.getLabel() != null;
    }

}

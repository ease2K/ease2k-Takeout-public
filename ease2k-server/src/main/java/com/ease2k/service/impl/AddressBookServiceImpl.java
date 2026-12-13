package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.AddressBookUpdateDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.exception.AddressBookBusinessException;
import com.ease2k.mapper.AddressBookMapper;
import com.ease2k.service.AddressBookService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class AddressBookServiceImpl implements AddressBookService {
    private static final String ADDRESS_NOT_FOUND = "地址不存在";

    // 必需依赖由构造器统一注入。
    private final AddressBookMapper addressBookMapper;

    /**
     * 条件查询
     *
     * @param addressBook
     * @return
     */
    @Override
    public List<AddressBook> list(AddressBook addressBook) {
        addressBook.setUserId(BaseContext.requireCurrentId());
        return addressBookMapper.list(addressBook);
    }

    /**
     * 新增地址
     *
     * @param addressBook
     */
    @Override
    public void save(AddressBook addressBook) {
        addressBook.setUserId(BaseContext.requireCurrentId());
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
        AddressBook addressBook = addressBookMapper.getById(id, BaseContext.requireCurrentId());
        if (addressBook == null) {
            throw new AddressBookBusinessException(ADDRESS_NOT_FOUND);
        }
        return addressBook;
    }

    /**
     * 根据id修改地址
     *
     * @param request 地址 ID 和要修改的字段
     */
    @Override
    public void update(AddressBookUpdateDTO request) {
        Long id = request.getId();
        validateAddressId(id);
        // 局部更新至少需要提供一个要修改的地址字段。
        if (!request.hasChanges()) {
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_UPDATE_REQUIRED);
        }
        Long userId = BaseContext.requireCurrentId();
        // 只复制允许编辑的字段，数据归属始终取自登录上下文。
        AddressBook addressBook = new AddressBook();
        BeanUtils.copyProperties(request, addressBook);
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
        Long userId = BaseContext.requireCurrentId();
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
        if (addressBookMapper.deleteById(id, BaseContext.requireCurrentId()) == 0) {
            throw new AddressBookBusinessException(ADDRESS_NOT_FOUND);
        }
    }

    private void validateAddressId(Long id) {
        if (id == null || id <= 0) {
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_ID_INVALID);
        }
    }
}

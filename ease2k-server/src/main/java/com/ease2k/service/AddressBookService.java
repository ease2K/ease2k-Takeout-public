package com.ease2k.service;

import com.ease2k.dto.AddressBookUpdateDTO;
import com.ease2k.entity.AddressBook;
import java.util.List;

public interface AddressBookService {

    List<AddressBook> list(AddressBook addressBook);

    void save(AddressBook addressBook);

    AddressBook getById(Long id);

    /** 按当前用户和地址 ID 更新非空字段。 */
    void update(AddressBookUpdateDTO request);

    void setDefault(AddressBook addressBook);

    void deleteById(Long id);

}

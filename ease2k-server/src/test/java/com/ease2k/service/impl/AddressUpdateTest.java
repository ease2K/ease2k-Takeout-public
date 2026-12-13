package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.AddressBookUpdateDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.exception.AddressBookBusinessException;
import com.ease2k.exception.UserNotLoginException;
import com.ease2k.mapper.AddressBookMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AddressUpdateTest {
    @Mock private AddressBookMapper mapper;
    @InjectMocks private AddressBookServiceImpl addresses;

    @AfterEach
    void clearContext() {
        BaseContext.removeCurrentId();
    }

    /** 两端必须保留各自的未登录提示。 */
    @Test
    void preservesLoginMessages() {
        assertThatThrownBy(BaseContext::requireCurrentId)
                .isInstanceOf(UserNotLoginException.class).hasMessage(MessageConstant.USER_NOT_LOGIN);
        assertThatThrownBy(() -> BaseContext.requireCurrentId(MessageConstant.EMPLOYEE_NOT_LOGIN))
                .isInstanceOf(UserNotLoginException.class).hasMessage(MessageConstant.EMPLOYEE_NOT_LOGIN);
    }

    /** 空字符串可清除标签，未传字段保留且归属取自登录上下文。 */
    @Test
    void clearsOnlyLabelForCurrentUser() {
        BaseContext.setCurrentId(7L);
        AddressBookUpdateDTO update = new AddressBookUpdateDTO();
        update.setId(3L);
        update.setLabel("");
        when(mapper.update(any())).thenReturn(1);
        addresses.update(update);
        verify(mapper).update(argThat(row -> row.getUserId() == 7L && row.getId() == 3L
                && "".equals(row.getLabel()) && row.getPhone() == null && row.getIsDefault() == null));
    }

    /** 只传 ID 时不能执行空的 SET 子句。 */
    @Test
    void rejectsEmptyChangeSet() {
        BaseContext.setCurrentId(7L);
        AddressBookUpdateDTO update = new AddressBookUpdateDTO();
        update.setId(3L);
        assertThatThrownBy(() -> addresses.update(update)).isInstanceOf(AddressBookBusinessException.class)
                .hasMessage(MessageConstant.ADDRESS_UPDATE_REQUIRED);
        verifyNoInteractions(mapper);
    }

    /** 影响行数为零时仍需区分原样保存和地址不可见。 */
    @Test
    void checksOwnershipForUnchangedRows() {
        BaseContext.setCurrentId(7L);
        AddressBookUpdateDTO update = new AddressBookUpdateDTO();
        update.setId(3L);
        update.setDetail("原地址");
        when(mapper.getById(3L, 7L)).thenReturn(new AddressBook(), null);
        addresses.update(update);
        assertThatThrownBy(() -> addresses.update(update)).isInstanceOf(AddressBookBusinessException.class);
    }
}

package com.ease2k.service;

import com.ease2k.dto.UserLoginDTO;
import com.ease2k.entity.User;

public interface UserService {

    /**
     * 微信登录
     * @param userLoginDTO
     * @return
     */
   User wxLogin(UserLoginDTO userLoginDTO);
}

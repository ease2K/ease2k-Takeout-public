package com.ease2k.service.impl;

import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.JSONObject;
import com.ease2k.constant.MessageConstant;
import com.ease2k.dto.UserLoginDTO;
import com.ease2k.entity.User;
import com.ease2k.exception.LoginFailedException;
import com.ease2k.mapper.UserMapper;
import com.ease2k.properties.WeChatProperties;
import com.ease2k.service.UserService;
import com.ease2k.utils.HttpClientUtil;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    //微信服务接口地址
    public static final String WECHAT_LOGIN = "https://api.weixin.qq.com/sns/jscode2session";

    // 必需依赖由构造器统一注入。
    private final WeChatProperties weChatProperties;

    private final UserMapper userMapper;

    /**
     * 微信登录
     *
     * @param userLoginDTO
     * @return
     */
    @Override
    public User wxLogin(UserLoginDTO userLoginDTO) {
        String code = userLoginDTO == null ? null : userLoginDTO.getCode();
        if (code == null || code.isBlank()) {
            throw new LoginFailedException(MessageConstant.LOGIN_FAILED);
        }
        String openid = getOpenid(code);

        //判断openid是否为空
        if (openid == null || openid.isBlank()) {
            throw new LoginFailedException(MessageConstant.LOGIN_FAILED);
        }

        //判断当前用户是否为新用户
        User user = userMapper.getByOpenid(openid);

        //如果是新用户自动完成注册
        if (user == null) {
            user = User.builder()
                    .openid(openid)
                    .createTime(LocalDateTime.now())
                    .build();
            userMapper.insert(user);
        }
        //返回用户对象
        return user;
    }

    /**
     * 调用微信接口服务，获取openid
     * @param code
     * @return
     */
    private String getOpenid(String code) {
        Map<String, String> map = new HashMap<>();
        map.put("appid", weChatProperties.getAppid());
        map.put("secret", weChatProperties.getSecret());
        map.put("js_code", code);
        map.put("grant_type", "authorization_code");
        try {
            String json = HttpClientUtil.doGet(WECHAT_LOGIN, map);
            JSONObject jsonObject = JSONObject.parseObject(json);
            return jsonObject == null ? null : jsonObject.getString("openid");
        } catch (IOException | JSONException ex) {
            log.warn("微信登录请求失败 ({})", ex.getClass().getSimpleName());
            throw new LoginFailedException(MessageConstant.LOGIN_FAILED);
        }
    }
}

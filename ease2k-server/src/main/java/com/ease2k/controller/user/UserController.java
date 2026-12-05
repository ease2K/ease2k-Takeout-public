package com.ease2k.controller.user;

import com.ease2k.constant.JwtClaimsConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.UserLoginDTO;
import com.ease2k.entity.User;
import com.ease2k.properties.JwtProperties;
import com.ease2k.result.Result;
import com.ease2k.service.H5SessionService;
import com.ease2k.service.UserService;
import com.ease2k.utils.JwtUtil;
import com.ease2k.vo.UserLoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/user/user")
@Tag(name = "C端用户接口", description = "C端用户接口")
public class UserController {

    private static final String GUEST_COOKIE = "ease2k_h5_guest";
    private static final String GUEST_PATH = "/user/user/h5/guest";
    private static final Duration GUEST_COOKIE_LIFETIME = Duration.ofDays(90);

    @Autowired
    private UserService userService;

    @Autowired
    private JwtProperties jwtProperties;

    @Autowired
    private H5SessionService h5SessionService;

    /**
     * 微信登录
     * @param userLoginDTO
     * @return
     */
    @PostMapping("/login")
    @Operation(summary = "微信登录", description = "微信登录")
    public Result<UserLoginVO> login(@RequestBody UserLoginDTO userLoginDTO) {
        User user = userService.wxLogin(userLoginDTO);
        return Result.success(UserLoginVO.builder()
                .id(user.getId())
                .openid(user.getOpenid())
                .token(issueToken(user.getId()))
                .build());
    }

    @PostMapping("/logout")
    @Operation(summary = "用户退出登录", description = "校验用户令牌，客户端随后清除当前登录会话")
    public Result<Void> logout(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return Result.success();
    }

    @PostMapping("/h5/guest")
    @Operation(summary = "创建或恢复 H5 访客会话")
    public Result<H5GuestLogin> guestH5Session(@CookieValue(value = GUEST_COOKIE, required = false) String credential,
                                               @RequestBody H5GuestRequest body,
                                               HttpServletRequest request, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        H5SessionService.GuestSession session = h5SessionService.guest(credential, body.create(), request.getRemoteAddr());
        if (session == null) {
            return Result.success();
        }
        String token = issueToken(session.userId());
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(GUEST_COOKIE, session.credential())
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path(GUEST_PATH)
                .maxAge(GUEST_COOKIE_LIFETIME)
                .build().toString());
        return Result.success(new H5GuestLogin(session.userId(), token, session.created()));
    }

    @PostMapping("/h5/start")
    @Operation(summary = "生成网页登录配对码")
    public Result<H5SessionService.Challenge> startH5Session(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return Result.success(h5SessionService.start(request.getRemoteAddr()));
    }

    @PostMapping("/h5/approve")
    @Operation(summary = "小程序确认网页登录")
    public Result<Void> approveH5Session(@RequestBody H5PairingRequest body) {
        h5SessionService.approve(body.code(), BaseContext.getCurrentId());
        return Result.success();
    }

    @PostMapping("/h5/redeem")
    @Operation(summary = "网页兑换已确认的登录会话")
    public Result<H5Login> redeemH5Session(@RequestBody H5PairingRequest body, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Long userId = h5SessionService.redeem(body.code(), body.proof());
        return Result.success(userId == null ? null : new H5Login(userId, issueToken(userId)));
    }

    private String issueToken(Long userId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.USER_ID, userId);
        return JwtUtil.createJWT(jwtProperties.getUserSecretKey(), jwtProperties.getUserTtl(), claims);
    }

    public record H5PairingRequest(String code, String proof) {
    }

    public record H5GuestRequest(boolean create) {
    }

    public record H5GuestLogin(Long id, String token, boolean created) {
    }

    public record H5Login(Long id, String token) {
    }
}

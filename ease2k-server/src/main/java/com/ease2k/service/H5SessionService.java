package com.ease2k.service;

import com.ease2k.entity.User;
import com.ease2k.exception.BaseException;
import com.ease2k.mapper.UserMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

@Service
public class H5SessionService {

    private static final Duration LIFETIME = Duration.ofMinutes(5);
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final String SESSION_PREFIX = "user:h5:pair:";
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final DefaultRedisScript<Long> APPROVE = new DefaultRedisScript<>("""
            local current = redis.call('GET', KEYS[1])
            if not current or string.find(current, ':', 1, true) then return 0 end
            local ttl = redis.call('PTTL', KEYS[1])
            if ttl <= 0 then return 0 end
            redis.call('PSETEX', KEYS[1], ttl, current .. ':' .. ARGV[1])
            return 1
            """, Long.class);

    private static final DefaultRedisScript<String> REDEEM = new DefaultRedisScript<>("""
            local current = redis.call('GET', KEYS[1])
            if current == ARGV[1] then return 'pending' end
            local prefix = ARGV[1] .. ':'
            if not current or string.sub(current, 1, #prefix) ~= prefix then return 'expired' end
            redis.call('DEL', KEYS[1])
            return string.sub(current, #prefix + 1)
            """, String.class);

    private static final DefaultRedisScript<Long> ATTEMPT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final UserMapper userMapper;

    public H5SessionService(StringRedisTemplate redis, UserMapper userMapper) {
        this.redis = redis;
        this.userMapper = userMapper;
    }

    public GuestSession guest(String credential, boolean create, String remoteAddress) {
        if (isCredential(credential)) {
            User existing = userMapper.getByOpenid(guestOpenid(credential));
            if (existing != null) {
                return new GuestSession(existing.getId(), credential, false);
            }
        }
        if (!create) {
            return null;
        }
        limit("guest:" + remoteAddress, 120);
        String issued = newCredential();
        User guest = User.builder().openid(guestOpenid(issued)).createTime(LocalDateTime.now()).build();
        userMapper.insert(guest);
        return new GuestSession(guest.getId(), issued, true);
    }

    private String guestOpenid(String credential) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(credential.getBytes(StandardCharsets.US_ASCII));
            // Keep the identifier within 31 characters and in a separate namespace from WeChat OpenIDs.
            return "h5:" + Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(hash, 21));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public Challenge start(String remoteAddress) {
        limit("start:" + remoteAddress, 120);
        String proof = newCredential();
        for (int attempt = 0; attempt < 3; attempt++) {
            StringBuilder code = new StringBuilder(8);
            for (int i = 0; i < 8; i++) {
                code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            String value = code.toString();
            if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(SESSION_PREFIX + value, proof, LIFETIME))) {
                return new Challenge(value, proof, LIFETIME.toSeconds());
            }
        }
        throw new BaseException("暂时无法生成配对码，请稍后重试");
    }

    public void approve(String input, Long userId) {
        if (userId == null) {
            throw new BaseException("请先登录小程序");
        }
        limit("approve:" + userId, 10);
        Long approved = redis.execute(APPROVE, List.of(SESSION_PREFIX + normalizeCode(input)), userId.toString());
        if (!Long.valueOf(1).equals(approved)) {
            throw new BaseException("配对码已过期或已使用，请在网页重新生成");
        }
    }

    public Long redeem(String input, String proof) {
        String code = normalizeCode(input);
        if (!isCredential(proof)) {
            throw new BaseException("配对已失效，请重新生成配对码");
        }
        String value = redis.execute(REDEEM, List.of(SESSION_PREFIX + code), proof);
        if ("pending".equals(value)) {
            return null;
        }
        if (value == null || "expired".equals(value)) {
            throw new BaseException("配对已失效，请重新生成配对码");
        }
        return Long.valueOf(value);
    }

    private void limit(String key, long maximum) {
        Long count = redis.execute(ATTEMPT, List.of("user:h5:rate:" + key));
        if (count == null || count > maximum) {
            throw new BaseException("会话请求过于频繁，请一分钟后重试");
        }
    }

    private boolean isCredential(String value) {
        return value != null && value.matches("[A-Za-z0-9_-]{43}");
    }

    private String newCredential() {
        byte[] randomBytes = new byte[32];
        RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private String normalizeCode(String input) {
        String code = input == null ? "" : input.strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-HJ-NP-Z2-9]{8}")) {
            throw new BaseException("请输入网页显示的 8 位配对码");
        }
        return code;
    }

    public record Challenge(String code, String proof, long expiresIn) {
    }

    public record GuestSession(Long userId, String credential, boolean created) {
    }
}

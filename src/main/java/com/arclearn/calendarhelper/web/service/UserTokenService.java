package com.arclearn.calendarhelper.web.service;

import com.alibaba.fastjson.JSON;
import lombok.Data;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

// 自定义的token管理服务示例
@Service
public class UserTokenService {
    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    // 获取用户的有效access_token（自动刷新过期token）
    public String getValidAccessToken(String userId) throws Exception {
        // 从Redis获取保存的token（key为userId，value为包含access_token和refresh_token的JSON）
        String tokenJson = redisTemplate.opsForValue().get("feishu_token:" + userId);
        if (tokenJson == null) {
            throw new Exception("用户未授权，请先进行飞书授权");
        }
        TokenInfo tokenInfo = JSON.parseObject(tokenJson, TokenInfo.class);

        // 检查token是否过期（当前时间 > 过期时间）
        if (System.currentTimeMillis() > tokenInfo.getExpireTime()) {
            // 调用飞书接口刷新token
            String newAccessToken = refreshToken(tokenInfo.getRefreshToken());
            // 更新Redis中的token信息
            tokenInfo.setAccessToken(newAccessToken);
            tokenInfo.setExpireTime(System.currentTimeMillis() + 2 * 3600 * 1000); // 2小时后过期
            redisTemplate.opsForValue().set("feishu_token:" + userId, JSON.toJSONString(tokenInfo));
        }
        return tokenInfo.getAccessToken();
    }

    // 调用飞书刷新token接口
    private String refreshToken(String refreshToken) throws Exception {
        // 实现HTTP请求调用飞书的refresh_token接口，参考官方文档
        // ...
        return "";
    }

    // 内部类：保存token信息
    @Data
    static class TokenInfo {
        private String accessToken;
        private String refreshToken;
        private Long expireTime; // 过期时间戳（毫秒）
    }
}
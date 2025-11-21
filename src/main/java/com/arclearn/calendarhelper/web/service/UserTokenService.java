package com.arclearn.calendarhelper.web.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.arclearn.calendarhelper.common.enmu.RedisPrefixEnum;
import lombok.Data;
import org.apache.http.HttpEntity;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.util.EntityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

// 自定义的token管理服务示例
@Service
public class UserTokenService {
    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    @Value("${spring.feishu.client-id}")
    private String feishuClientId;
    @Value("${spring.feishu.client-secret}")
    private String feishuClientSecret;
    @Value("${spring.feishu.redirect-uri}")
    private String feishuRedirectUri;
    @Value("${spring.feishu.user-info-url}")
    private String feishuUserInfoUrl;
    @Value("${spring.feishu.token-url}")
    private String feishuTokenUrl;

    /**
     * 保存初始的访问令牌和刷新令牌到Redis中
     * @param userId 用户ID，用于标识不同的用户
     * @param accessToken 访问令牌，用于API认证
     * @param refreshToken 刷新令牌，用于获取新的访问令牌
     */
    public void saveInitialToken(String userId, String accessToken, String refreshToken, long expireTime) {

        String accessTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_USER_TOKEN.getPrefix(), userId);
        String refreshTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_REFRESH_TOKEN.getPrefix(), userId);
        // 创建TokenInfo对象并设置访问令牌和刷新令牌
        TokenInfo tokenInfo = new TokenInfo();
        tokenInfo.setAccessToken(accessToken);
        tokenInfo.setRefreshToken(refreshToken);
        tokenInfo.setExpireTime(expireTime);
        // 将TokenInfo对象序列化为JSON字符串并存储到Redis中，键为"feishu_token:" + userId
        redisTemplate.opsForValue().set(accessTokenKey, JSON.toJSONString(tokenInfo), expireTime, TimeUnit.SECONDS);
        long refreshExpireTime = expireTime + 30 * 24 * 3600; // 刷新令牌过期时间为访问令牌过期时间+30天
        redisTemplate.opsForValue().set(refreshTokenKey, refreshToken, refreshExpireTime, TimeUnit.SECONDS);
    }


    /**
     * 通过授权码交换访问令牌
     * @param authCode 授权码
     * @return TokenInfo 包含访问令牌、刷新令牌和过期时间的令牌信息对象
     * @throws Exception 当令牌交换失败时抛出异常，包含错误信息
     */
    public TokenInfo exchangeTokenByCode (String authCode) throws Exception {
    // 构建请求体JSON对象
        JSONObject requestBody = new JSONObject();
        requestBody.put("grant_type", "authorization_code");
        requestBody.put("client_id", feishuClientId);
        requestBody.put("client_secret", feishuClientSecret);
        requestBody.put("code", authCode);
        requestBody.put("redirect_uri", feishuRedirectUri);

    // 发送POST请求获取响应
        String response = doPost(feishuTokenUrl, requestBody.toString());
    // 将响应字符串解析为JSON对象
        JSONObject respJson = JSON.parseObject(response);

    // 检查响应中是否包含access_token
        if (respJson.containsKey("access_token")) {
        // 创建TokenInfo对象
            TokenInfo tokenInfo = new TokenInfo();
        // 设置访问令牌
            tokenInfo.setAccessToken(respJson.getString("access_token"));
        // 设置刷新令牌
            tokenInfo.setRefreshToken(respJson.getString("refresh_token"));
            tokenInfo.setExpireTime(System.currentTimeMillis() + 2 * 3600 * 1000); // 飞书 user_access_token 默认2小时过期
            return tokenInfo;
        } else {
            throw new Exception("授权码兑换 Token 失败：" + respJson.getString("err_msg") + "，code=" + respJson.getString("err_code"));
        }
    }

    // 获取用户的有效access_token（自动刷新过期token）
    public String getValidAccessToken(String userId) throws Exception {
        // 从Redis获取保存的token（key为userId，value为包含access_token和refresh_token的JSON）
        String tokenJson = redisTemplate.opsForValue().get(buildRedisKey(RedisPrefixEnum.FEISHU_USER_TOKEN.getPrefix(), userId));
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
        JSONObject requestBody = new JSONObject();
        requestBody.put("grant_type", "refresh_token");
        requestBody.put("client_id", feishuClientId);
        requestBody.put("client_secret", feishuClientSecret);
        requestBody.put("refresh_token", refreshToken);

        String response = doPost(feishuTokenUrl, requestBody.toString());
        JSONObject respJson = JSON.parseObject(response);

        if(respJson.containsKey("access_token")) {
            String newRefreshToken = respJson.getString("refresh_token");
            return respJson.getString("access_token");
        } else {
            throw new Exception("刷新 Token 失败：" + respJson.getString("err_msg") + "，code=" + respJson.getString("err_code"));
        }
    }

    public String getUserOpenId(String feishuAccessToken) throws Exception {
        // 构建请求头（携带飞书 Token）
        CloseableHttpClient httpClient = HttpClients.createDefault();
        HttpGet httpGet = new HttpGet(feishuUserInfoUrl);
        httpGet.setHeader("Authorization", "Bearer " + feishuAccessToken);
        httpGet.setHeader("Content-Type", "application/json");

        // 发送请求
        CloseableHttpResponse response = httpClient.execute(httpGet);
        HttpEntity entity = response.getEntity();
        String responseStr = EntityUtils.toString(entity, StandardCharsets.UTF_8);
        response.close();
        httpClient.close();

        // 解析响应
        JSONObject respJson = JSON.parseObject(responseStr);
        if (respJson.getInteger("code") != 0) {
            throw new Exception("获取飞书用户信息失败：" + respJson.getString("msg"));
        }

        return respJson.getJSONObject("data").getString("open_id");
    }

    /**
     * 构建 Redis token Key（格式：feishu_token:open_id）
     * refreshToken key : feishu_refresh_token:open_id
     */
    private String buildRedisKey(String prefix,String userId) {
        return prefix + userId;
    }

    // 内部类：保存飞书token信息
    @Data
    public static class TokenInfo {
        private String accessToken;
        private String refreshToken;
        private Long expireTime; // 过期时间戳（毫秒）
    }

    /**
     * 通用 HTTP POST 工具方法
     */
    private String doPost(String url, String requestBody) throws Exception {
        CloseableHttpClient httpClient = HttpClients.createDefault();
        HttpPost httpPost = new HttpPost(url);
        httpPost.setHeader("Content-Type", "application/json; charset=UTF-8");
        httpPost.setEntity(new StringEntity(requestBody, StandardCharsets.UTF_8));

        CloseableHttpResponse response = httpClient.execute(httpPost);
        HttpEntity entity = response.getEntity();
        String responseStr = EntityUtils.toString(entity, StandardCharsets.UTF_8);
        response.close();
        httpClient.close();
        return responseStr;
    }
}
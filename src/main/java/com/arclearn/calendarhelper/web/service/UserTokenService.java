package com.arclearn.calendarhelper.web.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.arclearn.calendarhelper.common.enmu.RedisPrefixEnum;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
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

    // accessToken 默认过期时间：2小时
    private static final long ACCESS_TOKEN_EXPIRE_SECONDS = 2 * 3600;
    // refreshToken 过期时间：30天
    private static final long REFRESH_TOKEN_EXPIRE_SECONDS = 30 * 24 * 3600;
    // 预留刷新时间（例如15分钟，即900秒）
    private static final long PRE_REFRESH_SECONDS = 15 * 60;

    /**
     * 保存初始的访问令牌和刷新令牌到Redis中
     * TODO 这里有bug redis的过期时间设置有问题
     * @param userId 用户ID，用于标识不同的用户
     * @param accessToken 访问令牌，用于API认证
     * @param refreshToken 刷新令牌，用于获取新的访问令牌
     */
    public void saveInitialToken(String userId, String accessToken, String refreshToken, long expireTime) {

        String accessTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_USER_TOKEN.getPrefix(), userId);
        String refreshTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_REFRESH_TOKEN.getPrefix(), userId);

        // 分别存access和refresh Token
        redisTemplate.opsForValue().set(accessTokenKey, accessToken, expireTime, TimeUnit.SECONDS);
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
            tokenInfo.setExpireTime(System.currentTimeMillis() + ACCESS_TOKEN_EXPIRE_SECONDS * 1000); // 飞书 user_access_token 默认2小时过期
            return tokenInfo;
        } else {
            throw new Exception("授权码兑换 Token 失败：" + respJson.getString("err_msg") + "，code=" + respJson.getString("err_code"));
        }
    }

    /**
     * 获取用户的有效access_token（自动刷新过期token）
     * 1. 尝试直接获取未过期的 accessToken
     * 2. accessToken 已过期或不存在，尝试获取 refreshToken
     * 3. refreshToken 也不存在，说明用户会话已失效，需要重新授权
     * 4. 如果存在使用 refreshToken 刷新 accessToken
     * 5. 将新的令牌对保存回 Redis
     * @param userId 飞书用户OpenId
     * @return String
     * @throws Exception 用户登录状态过期异常
     */
    public String getValidAccessToken(String userId) throws Exception {
        String accessTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_USER_TOKEN.getPrefix(), userId);
        String refreshTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_REFRESH_TOKEN.getPrefix(), userId);

        // 获取剩余过期时间（秒）
        Long expire = redisTemplate.getExpire(accessTokenKey, TimeUnit.SECONDS);
        // 尝试直接获取未过期的 accessToken
        String accessToken = redisTemplate.opsForValue().get(accessTokenKey);
        if (accessToken == null || expire == null || expire <= PRE_REFRESH_SECONDS) {
            log.info("用户 {} 的 Token 即将过期或已失效 (剩余 {} 秒)，触发预刷新...", userId, expire);
            String refreshToken = redisTemplate.opsForValue().get(refreshTokenKey);
            if (refreshToken == null) {
                throw new Exception("用户登录状态已过期，请重新进行飞书授权。");
            }
            try {
                // 执行刷新逻辑
                TokenInfo newTokenInfo = refreshToken(refreshToken);

                // 更新 Redis
                saveTokensToRedis(userId, newTokenInfo);
                return newTokenInfo.getAccessToken();
            } catch (Exception e) {
                // 如果刷新失败（比如 RefreshToken 也过期了），清除所有记录
                redisTemplate.delete(accessTokenKey);
                redisTemplate.delete(refreshTokenKey);
                throw e;
            }
        }
        return accessToken;
    }

    /**
     * 提取公共的保存逻辑，确保过期时间管理一致 TODO:这里在MVP阶段写死过期时间。短时间内飞书不会做更新，应该是通过参数传递获得而不是直接写死
     */
    private void saveTokensToRedis(String userId, TokenInfo info) {
        String accessTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_USER_TOKEN.getPrefix(), userId);
        String refreshTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_REFRESH_TOKEN.getPrefix(), userId);

        // AccessToken 存 2 小时
        redisTemplate.opsForValue().set(accessTokenKey, info.getAccessToken(), ACCESS_TOKEN_EXPIRE_SECONDS, TimeUnit.SECONDS);

        // RefreshToken 存 30 天。注意：不要在原有时间上累加，而是固定存 30 天
        redisTemplate.opsForValue().set(refreshTokenKey, info.getRefreshToken(), REFRESH_TOKEN_EXPIRE_SECONDS, TimeUnit.SECONDS);
    }

    // 调用飞书刷新token接口
    private TokenInfo refreshToken(String refreshToken) throws Exception {
        // 实现HTTP请求调用飞书的refresh_token接口，参考官方文档
        JSONObject requestBody = new JSONObject();
        requestBody.put("grant_type", "refresh_token");
        requestBody.put("client_id", feishuClientId);
        requestBody.put("client_secret", feishuClientSecret);
        requestBody.put("refresh_token", refreshToken);

        String response = doPost(feishuTokenUrl, requestBody.toString());
        JSONObject respJson = JSON.parseObject(response);

        if(respJson.containsKey("access_token")) {
            TokenInfo tokenInfo = new TokenInfo();
            tokenInfo.setAccessToken(respJson.getString("access_token"));
            // 飞书会返回一个新的refreshToken，每个refreshToken只能使用一次，所以需要保存新的refreshToken
            // 飞书文档中写明accessToken失效后会多留存一分钟，让应用端做更新
            tokenInfo.setRefreshToken(respJson.getString("refresh_token"));
            return tokenInfo;
        } else {
            // 刷新令牌也过期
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
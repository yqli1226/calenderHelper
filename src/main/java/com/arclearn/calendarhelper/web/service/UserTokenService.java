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
     * 将「授权码换票」得到的飞书 access_token、refresh_token 写入 Redis，并设置各自 TTL。
     * <p>主要逻辑：由 access 的过期时刻换算剩余秒数作为 access 的 TTL；若时刻已过期或异常则回退为
     * {@link #ACCESS_TOKEN_EXPIRE_SECONDS}。refresh 使用固定窗口 {@link #REFRESH_TOKEN_EXPIRE_SECONDS}，
     * 与 {@link #saveTokensToRedis(String, TokenInfo)} 行为一致。</p>
     *
     * @param userId 飞书用户 open_id，作为 Redis key 后缀
     * @param accessToken 飞书 user_access_token
     * @param refreshToken 飞书 refresh_token
     * @param accessExpiresAtMillis access_token 失效时刻（毫秒时间戳），与 {@link TokenInfo#getExpireTime()} 含义一致
     */
    public void saveInitialToken(String userId, String accessToken, String refreshToken, long accessExpiresAtMillis) {

        String accessTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_USER_TOKEN.getPrefix(), userId);
        String refreshTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_REFRESH_TOKEN.getPrefix(), userId);

        long now = System.currentTimeMillis();
        long accessTtlSeconds = accessExpiresAtMillis > now
                ? Math.max(1L, (accessExpiresAtMillis - now + 999) / 1000)
                : ACCESS_TOKEN_EXPIRE_SECONDS;

        redisTemplate.opsForValue().set(accessTokenKey, accessToken, accessTtlSeconds, TimeUnit.SECONDS);
        redisTemplate.opsForValue().set(refreshTokenKey, refreshToken, REFRESH_TOKEN_EXPIRE_SECONDS, TimeUnit.SECONDS);
    }


    /**
     * 通过授权码向飞书 token 端点换取 user_access_token、refresh_token，并填充本地计算的 access 过期时刻。
     *
     * @param authCode 授权回调得到的临时授权码
     * @return 令牌信息（含 accessToken、refreshToken、expireTime 毫秒时间戳）
     * @throws Exception 当响应不含 access_token 时，携带飞书 err_msg、err_code
     */
    public TokenInfo exchangeTokenByCode(String authCode) throws Exception {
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
     * 获取当前可用的飞书 user_access_token；若即将过期或已失效则尝试用 refresh_token 刷新并写回 Redis。
     * <p>主要逻辑：</p>
     * <ol>
     *   <li>读取 access 与其剩余 TTL；若 key 存在但未设置过期（TTL = -1），视为长期有效，不预刷新；</li>
     *   <li>若 access 为空、TTL 未知，或剩余 TTL ≤ {@link #PRE_REFRESH_SECONDS}，则用 Redis 中的 refresh 调飞书刷新；</li>
     *   <li>若无 refresh，抛出异常提示重新授权；刷新失败则删除两枚 key 并抛出原异常。</li>
     * </ol>
     *
     * @param userId 飞书用户 open_id
     * @return 可直接用于飞书 Open API 的 user_access_token
     * @throws Exception 当刷新接口返回错误或本地无 refresh、需用户重新完成飞书授权时
     */
    public String getValidAccessToken(String userId) throws Exception {
        String accessTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_USER_TOKEN.getPrefix(), userId);
        String refreshTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_REFRESH_TOKEN.getPrefix(), userId);

        // 剩余 TTL（秒）；-1 表示 key 存在但未设置过期，不应走「即将过期」预刷新
        Long expire = redisTemplate.getExpire(accessTokenKey, TimeUnit.SECONDS);
        String accessToken = redisTemplate.opsForValue().get(accessTokenKey);
        boolean needRefresh = accessToken == null
                || expire == null
                || (expire != -1 && expire <= PRE_REFRESH_SECONDS);
        if (needRefresh) {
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
     * 刷新成功后，将新的飞书令牌写回 Redis；access、refresh 的 TTL 分别固定为
     * {@link #ACCESS_TOKEN_EXPIRE_SECONDS}、{@link #REFRESH_TOKEN_EXPIRE_SECONDS}。
     * <p>TODO（MVP）：TTL 与飞书响应中的过期字段对齐，改为由 {@link TokenInfo} 或接口返回值传入。</p>
     *
     * @param userId 飞书用户 open_id
     * @param info 换票/刷新接口解析后的令牌信息（须含非空的 accessToken、refreshToken）
     */
    private void saveTokensToRedis(String userId, TokenInfo info) {
        String accessTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_USER_TOKEN.getPrefix(), userId);
        String refreshTokenKey = buildRedisKey(RedisPrefixEnum.FEISHU_REFRESH_TOKEN.getPrefix(), userId);

        // AccessToken 存 2 小时
        redisTemplate.opsForValue().set(accessTokenKey, info.getAccessToken(), ACCESS_TOKEN_EXPIRE_SECONDS, TimeUnit.SECONDS);

        // RefreshToken 存 30 天。注意：不要在原有时间上累加，而是固定存 30 天
        redisTemplate.opsForValue().set(refreshTokenKey, info.getRefreshToken(), REFRESH_TOKEN_EXPIRE_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * 调用飞书 OAuth token 接口，使用 refresh_token 换取新的 access_token（及新的 refresh_token）。
     *
     * @param refreshToken 当前 Redis 中保存的飞书 refresh_token
     * @return 解析后的 {@link TokenInfo}，含新的 access_token、refresh_token
     * @throws Exception 当响应中无 access_token（如 refresh 已失效）时，携带飞书 err_msg / err_code
     */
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

    /**
     * 使用飞书 user_access_token 调用用户信息接口，解析得到 open_id。
     *
     * @param feishuAccessToken 有效的飞书 user_access_token
     * @return 飞书用户 open_id
     * @throws Exception 当 HTTP 失败或 {@code code != 0} 时
     */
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
     * 拼接 Redis key：{@code 前缀 + userId}（如 {@code feishu_token:open_id}、{@code feishu_refresh_token:open_id}）。
     *
     * @param prefix {@link RedisPrefixEnum} 中的前缀字符串
     * @param userId 飞书 open_id
     * @return 完整 Redis key
     */
    private String buildRedisKey(String prefix, String userId) {
        return prefix + userId;
    }

    /**
     * 飞书换票/授权流程中的令牌载荷（与 JWT 无关）。
     */
    @Data
    public static class TokenInfo {
        /** 飞书 user_access_token */
        private String accessToken;
        /** 飞书 refresh_token */
        private String refreshToken;
        /** access_token 失效时刻，毫秒时间戳（Unix epoch） */
        private Long expireTime;
    }

    /**
     * 发送 JSON POST，返回响应体字符串；由调用方解析业务成功/失败。
     *
     * @param url 请求地址
     * @param requestBody JSON 字符串正文
     * @return 响应体原文
     * @throws Exception 当 HTTP 层执行失败时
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
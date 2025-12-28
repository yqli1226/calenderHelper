package com.arclearn.calendarhelper.web.controller;

import com.arclearn.calendarhelper.utils.jwt.JwtUtil;
import com.arclearn.calendarhelper.web.service.UserTokenService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * 飞书授权控制器：免登录授权引导 + 回调处理
 */
@RestController
@RequestMapping("/feishu/auth")
public class FeishuAuthController {

    @Autowired
    private UserTokenService userTokenService;
    @Autowired
    private JwtUtil jwtUtil;

    // 飞书配置
    @Value("${spring.feishu.client-id}")
    private String feishuClientId;
    @Value("${spring.feishu.redirect-uri}")
    private String feishuRedirectUri;
    @Value("${spring.feishu.auth-url}")
    private String feishuAuthUrl; // 免登页面
    @Value("${spring.feishu.scope}")
    private String scope;
    /**
     * 1. 引导用户跳转到飞书免登录授权页（内部应用自动授权，无需用户确认）
     */
    @GetMapping("/auto-auth")
    public void autoAuth(@RequestParam(value = "state" ,required = false) String state,
                         HttpServletResponse response) throws IOException {
        // 构建飞书授权链接（拼接必要参数）
        String authUrl = String.format(
                "%s?client_id=%s&response_type=code&redirect_uri=%s&scope=%s",
                feishuAuthUrl,
                feishuClientId,
                URLEncoder.encode(feishuRedirectUri, StandardCharsets.UTF_8),
                scope,
                state != null ? state : ""
        );
        // 重定向到飞书授权页
        response.sendRedirect(authUrl);
    }

    /**
     * 2. 飞书授权回调接口（飞书授权后触发）
     * 核心逻辑：兑换飞书 Token → 获取 open_id → 存储飞书 Token → 生成系统 JWT
     */
    @GetMapping("/callback")
    public ResponseEntity<Map<String, String>> authCallback(
            @RequestParam(value = "state", required = false) String state,
            @RequestParam("code") String authCode,
            HttpServletResponse response) throws Exception {

        // 步骤1：用授权码兑换飞书 Token
        UserTokenService.TokenInfo feishuTokenInfo = userTokenService.exchangeTokenByCode(authCode);

        // 步骤2：用飞书 Token 获取用户 open_id（飞书唯一标识，作为系统 userId）
        String userId = userTokenService.getUserOpenId(feishuTokenInfo.getAccessToken());

        // 步骤3：存储飞书 Token 到 Redis
        userTokenService.saveInitialToken(userId, feishuTokenInfo.getAccessToken(), feishuTokenInfo.getRefreshToken(), feishuTokenInfo.getExpireTime());

        // 步骤4：生成自研系统 JWT（供前端后续访问使用）
        String accessToken = jwtUtil.generateAccessToken(userId);
        String refreshToken = jwtUtil.generateRefreshToken(userId);

        // 步骤5：返回 JWT 给前端（前端存储后，后续请求携带）
        Map<String, String> result = new HashMap<>();
        result.put("accessToken", accessToken);
        result.put("refreshToken", refreshToken);
        result.put("tokenPrefix", "Bearer ");
        result.put("header", "Authorization");
        result.put("msg", "飞书授权成功");

        return ResponseEntity.ok(result);
    }

    /**
     * 3. 刷新系统 JWT（Access Token 过期时调用）
     */
    @GetMapping("/refresh-jwt")
    public ResponseEntity<Map<String, String>> refreshJwt(@RequestParam("refreshToken") String refreshToken) {
        Map<String, String> result = new HashMap<>();

        // 验证 Refresh Token 有效性
        if (!jwtUtil.validateToken(refreshToken)) {
            result.put("msg", "Refresh Token 无效");
            return ResponseEntity.status(401).body(result);
        }

        // 解析 userId，生成新的 Access Token
        String userId = jwtUtil.parseUserId(refreshToken);
        String newAccessToken = jwtUtil.generateAccessToken(userId);

        result.put("accessToken", newAccessToken);
        result.put("msg", "JWT 刷新成功");
        return ResponseEntity.ok(result);
    }
}
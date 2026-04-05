package com.arclearn.calendarhelper.web.controller;

import com.arclearn.calendarhelper.utils.jwt.JwtUtil;
import com.arclearn.calendarhelper.web.service.UserTokenService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 飞书 OAuth 授权控制器。
 * <p>
 * 主要逻辑：提供授权跳转、授权回调换票、JWT 刷新能力；在回调成功后不再直接回传 JSON，
 * 而是跳转到移动端友好的成功页，尽量引导用户回到飞书助手会话，降低授权后的页面困扰。
 * </p>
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
     * 跳转飞书授权页，发起 OAuth 授权流程。
     *
     * @param state 可选透传字段，用于识别来源会话或用户上下文
     * @param response HTTP 响应对象，用于执行 302 跳转
     * @throws IOException 当写出重定向响应失败时抛出
     */
    @GetMapping("/auto-auth")
    public void autoAuth(@RequestParam(value = "state" ,required = false) String state,
                         HttpServletResponse response) throws IOException {
        // 构建飞书授权链接（拼接必要参数）
        StringBuilder authUrlBuilder = new StringBuilder(String.format(
                "%s?client_id=%s&response_type=code&redirect_uri=%s&scope=%s",
                feishuAuthUrl,
                feishuClientId,
                URLEncoder.encode(feishuRedirectUri, StandardCharsets.UTF_8),
                scope
        ));
        if (state != null && !state.isBlank()) {
            authUrlBuilder.append("&state=")
                    .append(URLEncoder.encode(state, StandardCharsets.UTF_8));
        }
        // 重定向到飞书授权页
        response.sendRedirect(authUrlBuilder.toString());
    }

    /**
     * 处理飞书 OAuth 回调：换取并持久化飞书令牌，签发系统 JWT，然后跳转到授权成功页。
     *
     * @param state OAuth 回调透传字段（可为空），用于后续页面提示或上下文追踪
     * @param authCode 飞书回调返回的授权码
     * @param response HTTP 响应对象，用于执行 302 跳转
     * @throws Exception 当授权码换票、用户信息查询或令牌持久化失败时抛出
     */
    @GetMapping("/callback")
    public void authCallback(
            @RequestParam(value = "state", required = false) String state,
            @RequestParam("code") String authCode,
            HttpServletResponse response) throws Exception {

        // 步骤1：用授权码兑换飞书 Token
        UserTokenService.TokenInfo feishuTokenInfo = userTokenService.exchangeTokenByCode(authCode);

        // 步骤2：用飞书 Token 获取用户 open_id（飞书唯一标识，作为系统 userId）
        String userId = userTokenService.getUserOpenId(feishuTokenInfo.getAccessToken());

        // 步骤3：存储飞书 Token 到 Redis
        userTokenService.saveInitialToken(userId, feishuTokenInfo.getAccessToken(), feishuTokenInfo.getRefreshToken(), feishuTokenInfo.getExpireTime());

        // 步骤4：生成自研系统 JWT（保持现有鉴权链路一致）
        jwtUtil.generateAccessToken(userId);
        jwtUtil.generateRefreshToken(userId);

        // 步骤5：跳转到授权成功页，避免用户停留在原始 JSON 页面
        String successUrl = "/feishu/auth/success?status=ok&state="
                + URLEncoder.encode(state == null ? "" : state, StandardCharsets.UTF_8)
                + "&uid=" + URLEncoder.encode(userId, StandardCharsets.UTF_8);
        response.sendRedirect(successUrl);
    }

    /**
     * 刷新系统 JWT（Access Token 过期时调用）。
     *
     * @param refreshToken 客户端携带的系统刷新令牌
     * @return 返回新的系统 Access Token；refresh 无效时返回 401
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

    /**
     * 授权成功落地页（移动端优先）：展示成功提示并引导用户手动关闭当前页面返回飞书客户端。
     *
     * @param state OAuth 透传参数，仅用于页面提示（可为空）
     * @return HTML 页面字符串
     */
    @GetMapping(value = "/success", produces = MediaType.TEXT_HTML_VALUE)
    public String authSuccessPage(@RequestParam(value = "state", required = false) String state) {
        String safeState = state == null ? "" : state.replace("<", "").replace(">", "");
        return """
                <!doctype html>
                <html lang="zh-CN">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>授权成功</title>
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", sans-serif; background:#f7f8fa; margin:0; padding:24px; color:#1f2329; }
                    .box { max-width:520px; margin:0 auto; background:#fff; border-radius:12px; padding:24px; box-shadow:0 6px 24px rgba(31,35,41,.08); }
                    .ok { font-size:20px; font-weight:700; margin-bottom:12px; }
                    .desc { color:#4e5969; line-height:1.6; margin:10px 0; }
                    .btn { display:inline-block; margin-top:12px; background:#3370ff; color:#fff; text-decoration:none; padding:10px 16px; border-radius:8px; border:none; cursor:pointer; }
                    .tip { display:none; color:#86909c; margin-top:10px; font-size:14px; }
                  </style>
                </head>
                <body>
                  <div class="box">
                    <div class="ok">授权已完成</div>
                    <div class="desc">你现在可以返回飞书助手继续对话了。</div>
                    <div class="desc">请点击下方按钮关闭当前页面，返回飞书客户端继续与助手对话。</div>
                    <button class="btn" type="button" onclick="closeCurrentPage()">返回飞书</button>
                    <div id="close-tip" class="tip">若页面未自动关闭，请点击左上角返回，回到飞书会话。</div>
                    <div class="desc">会话标识：%s</div>
                  </div>
                  <script>
                    function closeCurrentPage() {
                      window.close();
                      setTimeout(function() {
                        var tip = document.getElementById("close-tip");
                        if (tip) {
                          tip.style.display = "block";
                        }
                      }, 300);
                    }
                  </script>
                </body>
                </html>
                """.formatted(safeState);
    }
}
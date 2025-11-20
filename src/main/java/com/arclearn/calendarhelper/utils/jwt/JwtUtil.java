package com.arclearn.calendarhelper.utils.jwt;

import com.arclearn.calendarhelper.common.config.JwtProperties;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Date;

/**
 * JWT 工具：生成、解析、验证 Token
 */
@Component
public class JwtUtil {

    @Autowired
    private JwtProperties jwtProperties;

    /**
     * 生成 Token（通用方法）
     */
    private String generateToken(String userId, Long expireTime) {
        Key key = Keys.hmacShaKeyFor(jwtProperties.getSecretKey().getBytes());
        return Jwts.builder()
                .setSubject(userId) // 存储飞书 open_id（系统唯一用户标识）
                .setIssuedAt(new Date()) // 签发时间
                .setExpiration(new Date(System.currentTimeMillis() + expireTime)) // 过期时间
                .signWith(key, SignatureAlgorithm.HS256) // 对称加密签名
                .compact();
    }

    /**
     * 生成 AccessToken（30分钟过期）
     */
    public String generateAccessToken(String userId) {
        return generateToken(userId, jwtProperties.getAccessTokenExpire());
    }

    /**
     * 生成 RefreshToken（7天过期）
     */
    public String generateRefreshToken(String userId) {
        return generateToken(userId, jwtProperties.getRefreshTokenExpire());
    }

    /**
     * 解析 Token 获取 userId（飞书 open_id）
     */
    public String parseUserId(String token) throws JwtException {
        Key key = Keys.hmacShaKeyFor(jwtProperties.getSecretKey().getBytes());
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();
        return claims.getSubject();
    }

    /**
     * 验证 Token 有效性（过期、签名、格式）
     */
    public boolean validateToken(String token) {
        try {
            parseUserId(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}
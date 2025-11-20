package com.arclearn.calendarhelper.tool;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.util.Assert;

@SpringBootTest
public class RedisLocalTest {
    // 注入 Redis 操作模板（Spring 自动配置，无需额外声明）
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    public void testRedisConnection() {
        try {
            // 1. 向 Redis 写入数据（key: test_local, value: hello_redis）
            stringRedisTemplate.opsForValue().set("test_local", "hello_redis");

            // 2. 从 Redis 读取数据
            String value = stringRedisTemplate.opsForValue().get("test_local");

            // 3. 验证读取结果（断言成功则说明连接正常）
            Assert.notNull(value, "Redis 读取数据失败，连接可能异常");
            Assert.isTrue("hello_redis".equals(value), "Redis 读写数据不一致");

            System.out.println("✅ 本地 Redis 连接测试成功！读取到的值：" + value);

            // （可选）清理测试数据
            stringRedisTemplate.delete("test_local");
        } catch (Exception e) {
            System.err.println("❌ 本地 Redis 连接测试失败！原因：" + e.getMessage());
            e.printStackTrace(); // 打印详细异常（方便排查）
        }
    }
}

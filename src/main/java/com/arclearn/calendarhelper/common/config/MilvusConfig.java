package com.arclearn.calendarhelper.common.config;


import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * @author 汪立然
 */
@Data
@Component
@Slf4j
@ConfigurationProperties(prefix = "milvus")
public class MilvusConfig {

    private MilvusClientV2 client;

    /** Milvus服务地址 */
    private String host;
    /** 默认向量维度 */
    private int defaultVectorDim = 1536;

    @PostConstruct
    public void initClient() {
        try {
            ConnectConfig connectConfig = ConnectConfig.builder()
                    .uri(this.host)
                    .build();
            client = new MilvusClientV2(connectConfig);
            log.info("Milvus客户端初始化成功");
        } catch (Throwable e) {
            log.error("Milvus客户端初始化失败", e);
            throw new RuntimeException("Milvus客户端初始化失败", e);
        }
    }
}

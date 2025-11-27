package com.arclearn.calendarhelper.common.config;


import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * @author 汪立然
 */
@Data
@Component
@ConfigurationProperties(prefix = "milvus")
public class MilvusProperties {

    /** Milvus服务地址 */
    private String host = "http://localhost:19530";
    /** 默认向量维度 */
    private int defaultVectorDim = 1536;
}

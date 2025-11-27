package com.arclearn.calendarhelper.utils.milvus;

import com.arclearn.calendarhelper.common.config.MilvusProperties;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import io.milvus.v2.service.collection.request.DropCollectionReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.vector.request.InsertReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.data.FloatVec;
import io.milvus.v2.service.vector.response.InsertResp;
import io.milvus.v2.service.vector.response.SearchResp;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class MilvusService {

    @Autowired
    private MilvusProperties milvusProperties;
    @Autowired
    private EmbeddingModel embeddingModel;

    private MilvusClientV2 client;
    private final Gson gson = new Gson();

    @PostConstruct
    public void initClient() {
        try {
            ConnectConfig connectConfig = ConnectConfig.builder()
                    .uri(milvusProperties.getHost())
                    .build();
            client = new MilvusClientV2(connectConfig);
            log.info("Milvus客户端初始化成功，地址：{}", milvusProperties.getHost());
        } catch (Throwable e) {
            log.error("Milvus客户端初始化失败", e);
            throw new RuntimeException("Milvus客户端初始化失败", e);
        }
    }

    /**
     * 创建集合
     *
     * @param collectionName 集合名
     * @param schema         集合Schema
     * @param indexParams    索引配置（可为null，使用默认配置）
     */
    public void createCollection(String collectionName, CreateCollectionReq.CollectionSchema schema, List<IndexParam> indexParams) {
        // 1. 校验参数
        Assert.hasText(collectionName, "集合名不能为空");
        Assert.notNull(schema, "集合Schema不能为空");
        Assert.notEmpty(indexParams, "索引配置列表不能为空");
        for (int i = 0; i < indexParams.size(); i++) {
            IndexParam param = indexParams.get(i);
            Assert.notNull(param, "第" + (i + 1) + "个索引配置不能为空");
            Assert.hasText(param.getFieldName(), "第" + (i + 1) + "个索引的字段名不能为空（需匹配Schema中的向量字段）");
        }

        // 2. 检查集合是否已存在
        if (hasCollection(collectionName)) {
            log.warn("集合{}已存在，无需重复创建", collectionName);
            return;
        }

        // 3. 创建集合
        try {
            CreateCollectionReq createReq = CreateCollectionReq.builder()
                    .collectionName(collectionName)
                    .collectionSchema(schema)
                    .indexParams(indexParams)
                    .build();
            client.createCollection(createReq);
            log.info("集合{}创建成功", collectionName);
        } catch (Throwable e) {
            log.error("创建集合{}失败", collectionName, e);
            throw new RuntimeException("创建集合失败：" + e.getMessage(), e);
        }
    }

    /**
     * 检查集合是否存在
     *
     * @param collectionName 集合名
     * @return true-存在，false-不存在
     */
    public boolean hasCollection(String collectionName) {
        Assert.hasText(collectionName, "集合名不能为空");
        try {
            HasCollectionReq req = HasCollectionReq.builder().collectionName(collectionName).build();
            return client.hasCollection(req);
        } catch (Throwable e) {
            log.error("检查集合{}是否存在失败", collectionName, e);
            throw new RuntimeException("检查集合存在性失败：" + e.getMessage(), e);
        }
    }

    /**
     * 删除集合
     *
     * @param collectionName 集合名
     */
    public void dropCollection(String collectionName) {
        Assert.hasText(collectionName, "集合名不能为空");
        if (!hasCollection(collectionName)) {
            log.warn("集合{}不存在，无需删除", collectionName);
            return;
        }
        try {
            DropCollectionReq dropReq = DropCollectionReq.builder()
                    .collectionName(collectionName)
                    .build();
            client.dropCollection(dropReq);
            log.info("集合{}删除成功", collectionName);
        } catch (Throwable e) {
            log.error("删除集合{}失败", collectionName, e);
            throw new RuntimeException("删除集合失败：" + e.getMessage(), e);
        }
    }

    /**
     * 单个数据插入
     *
     * @param collectionName 集合名
     * @param data           数据
     * @return 插入结果
     */
    public InsertResp insertVectorData(String collectionName, Map<String, Object> data) {
        // 单条数据封装成只有一个元素的List，调用批量方法
        List<Map<String, Object>> singleDataList = Collections.singletonList(data);
        return batchInsertVectorData(collectionName, singleDataList);
    }

    public InsertResp batchInsertVectorData(String collectionName, List<Map<String, Object>> dataList) {
        // 1. 校验参数
        Assert.hasText(collectionName, "集合名不能为空");
        Assert.notEmpty(dataList, "批量插入数据不能为空");
        if (!hasCollection(collectionName)) {
            throw new RuntimeException("集合" + collectionName + "不存在，无法插入数据");
        }

        // 2. 遍历每条数据，转换为Milvus要求的JsonObject
        List<JsonObject> jsonDataList = new ArrayList<>();
        for (Map<String, Object> singleData : dataList) {
            if (singleData.isEmpty()) {
                log.warn("跳过空数据");
                continue;
            }
            JsonObject jsonData = new JsonObject(); // 每次循环新建对象，避免覆盖
            singleData.forEach((fieldName, value) -> {
                if (value instanceof float[] floatArray) {
                    List<Float> vectorList = new ArrayList<>();
                    for (float f : floatArray) {
                        vectorList.add(f);
                    }
                    jsonData.add(fieldName, gson.toJsonTree(vectorList));
                } else {
                    // 普通字段转换
                    jsonData.addProperty(fieldName, value.toString());
                }
            });
            jsonDataList.add(jsonData);
        }

        // 3. 执行批量插入
        try {
            InsertReq insertReq = InsertReq.builder()
                    .collectionName(collectionName)
                    .data(jsonDataList)
                    .build();
            InsertResp resp = client.insert(insertReq);
            log.info("向集合{}批量插入数据成功，共插入{}条，ID列表：{}",
                    collectionName, jsonDataList.size(), resp.getInsertCnt());
            return resp;
        } catch (Throwable e) {
            log.error("向集合{}批量插入数据失败", collectionName, e);
            throw new RuntimeException("批量插入向量数据失败：" + e.getMessage(), e);
        }
    }

    /**
     * 向量检索（通用版，支持自定义topK、输出字段）
     *
     * @param collectionName 集合名
     * @param queryVector    检索向量（float[]）
     * @param topK           返回TopK数量
     * @param outputFields   输出字段（可为null，默认返回*）
     * @return 检索结果
     */
    public List<List<SearchResp.SearchResult>> searchVector(
            String collectionName,
            float[] queryVector,
            int topK,
            List<String> outputFields) {
        // 1. 校验参数
        Assert.hasText(collectionName, "集合名不能为空");
        Assert.notNull(queryVector, "检索向量不能为空");
        Assert.isTrue(topK > 0, "topK必须大于0");
        if (!hasCollection(collectionName)) {
            throw new RuntimeException("集合" + collectionName + "不存在，无法检索");
        }

        // 2. 补全默认输出字段
        List<String> finalOutputFields = outputFields == null ? Collections.singletonList("*") : outputFields;

        // 3. 执行检索
        try {
            SearchReq searchReq = SearchReq.builder()
                    .collectionName(collectionName)
                    .data(Collections.singletonList(new FloatVec(queryVector)))
                    .topK(topK)
                    .outputFields(finalOutputFields)
                    .build();
            SearchResp resp = client.search(searchReq);
            List<List<SearchResp.SearchResult>> results = resp.getSearchResults();

            // 4. 打印检索日志
            if (log.isInfoEnabled()) {
                for (List<SearchResp.SearchResult> resultList : results) {
                    for (SearchResp.SearchResult result : resultList) {
                        log.info("检索结果 - ID：{}，相似度：{}，数据：{}",
                                result.getId(), result.getScore(), result.getEntity());
                    }
                }
            }
            return results;
        } catch (Throwable e) {
            log.error("集合{}向量检索失败", collectionName, e);
            throw new RuntimeException("向量检索失败：" + e.getMessage(), e);
        }
    }

    /**
     * 文本向量化（封装Embedding模型调用，对外暴露）
     *
     * @param text 待向量化文本
     * @return 向量数组
     */
    public float[] embedText(String text) {
        Assert.hasText(text, "待向量化文本不能为空");
        try {
            return embeddingModel.embed(text);
        } catch (Throwable e) {
            log.error("文本向量化失败：{}", text, e);
            throw new RuntimeException("文本向量化失败：" + e.getMessage(), e);
        }
    }

}

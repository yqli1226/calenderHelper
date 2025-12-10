package com.arclearn.calendarhelper.memory.milvus.service;

import com.arclearn.calendarhelper.memory.milvus.dto.MilvusSearchParam;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import io.milvus.orm.iterator.SearchIterator;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import io.milvus.v2.service.collection.request.DropCollectionReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.partition.request.CreatePartitionReq;
import io.milvus.v2.service.partition.request.ListPartitionsReq;
import io.milvus.v2.service.vector.request.GetReq;
import io.milvus.v2.service.vector.request.HybridSearchReq;
import io.milvus.v2.service.vector.request.InsertReq;
import io.milvus.v2.service.vector.request.SearchIteratorReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.data.BaseVector;
import io.milvus.v2.service.vector.request.data.FloatVec;
import io.milvus.v2.service.vector.response.GetResp;
import io.milvus.v2.service.vector.response.InsertResp;
import io.milvus.v2.service.vector.response.QueryResp;
import io.milvus.v2.service.vector.response.SearchResp;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class MilvusService {

    @Autowired
    private EmbeddingModel embeddingModel;
    private MilvusClientV2 client;
    private final Gson gson = new Gson();

    /**
     * 创建集合
     *
     * @param collectionName 集合名
     * @param schema         集合Schema
     * @param indexParams    索引配置
     */
    public void createCollection(String collectionName, CreateCollectionReq.CollectionSchema schema, List<IndexParam> indexParams) {
        // 1. 校验参数
        Assert.hasText(collectionName, "集合名不能为空");
        Assert.notNull(schema, "集合Schema不能为空");
        Assert.notEmpty(indexParams, "索引配置列表不能为空");
        for (int i = 0; i < indexParams.size(); i++) {
            IndexParam param = indexParams.get(i);
            Assert.notNull(param, "第" + (i + 1) + "个索引配置不能为空");
            Assert.hasText(param.getFieldName(), "第" + (i + 1) + "个索引的字段名不能为空");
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
     * 创建单个 Milvus 集合分区（基础方法）
     *
     * @param collectionName 集合名称（不能为空）
     * @param partitionName  分区名称（不能为空，且不能与已有分区重名）
     * @return boolean 创建结果：true-创建成功/已存在，false-创建失败
     * @throws RuntimeException 核心异常（如集合不存在、参数非法等）
     */
    public boolean createPartition(String collectionName, String partitionName) {

        // 1. 严格参数校验
        Assert.hasText(collectionName, "集合名称（collectionName）不能为空");
        Assert.hasText(partitionName, "分区名称（partitionName）不能为空");

        // 2. 检查集合是否已存在
        if (!hasCollection(collectionName)) {
            log.warn("集合{}不存在", collectionName);
            return false;
        }

        try {
            // 2.1 检查分区是否已存在，避免重复创建
            if (isPartitionExists(collectionName, partitionName)) {
                log.warn("分区 {} 已存在于集合 {}，无需重复创建", partitionName, collectionName);
                return true; // 已存在视为“创建成功”（业务层面）
            }

            // 3. 构建创建分区请求
            CreatePartitionReq createPartitionReq = CreatePartitionReq.builder()
                    .collectionName(collectionName)
                    .partitionName(partitionName)
                    .build();

            // 4. 执行创建操作
            client.createPartition(createPartitionReq);
            log.info("成功为集合 {} 创建分区 {}", collectionName, partitionName);

            // 5. 二次校验（确保创建成功）
            if (isPartitionExists(collectionName, partitionName)) {
                return true;
            } else {
                log.error("创建分区 {} 后校验不存在，集合 {}", partitionName, collectionName);
                return false;
            }

        } catch (IllegalArgumentException e) {
            log.error("创建分区参数非法，集合 {}，分区 {}：{}", collectionName, partitionName, e.getMessage());
            throw new RuntimeException("创建分区参数非法：" + e.getMessage(), e);
        } catch (Throwable e) {
            log.error("创建分区失败，集合 {}，分区 {}：{}", collectionName, partitionName, e.getMessage(), e);
            throw new RuntimeException("创建 Milvus 分区失败：" + e.getMessage(), e);
        }
    }

    /**
     * 批量创建 Milvus 集合分区（带失败自动重试）
     *
     * @param collectionName 集合名称
     * @param partitionNames 分区名称列表（不能为空）
     * @param maxRetry       失败重试最大次数（≥0，0 表示不重试）
     * @return 最终失败的分区名称列表（为空则全部成功）
     */
    public List<String> batchCreatePartitions(String collectionName, List<String> partitionNames, int maxRetry) {
        // 1. 参数校验
        Assert.hasText(collectionName, "集合名称（collectionName）不能为空");
        Assert.notEmpty(partitionNames, "分区名称列表（partitionNames）不能为空");
        Assert.isTrue(maxRetry >= 0, "失败重试最大次数（maxRetry）不能为负数");

        // 2. 检查集合是否已存在
        if (!hasCollection(collectionName)) {
            log.warn("集合{}不存在", collectionName);
            throw new RuntimeException("集合不存在：" + collectionName);
        }

        // 21. 分区名称去重，避免重复创建
        List<String> distinctPartitionNames = partitionNames.stream().distinct().toList();
        if (distinctPartitionNames.size() != partitionNames.size()) {
            log.warn("分区名称列表包含重复项，已自动去重，原数量 {}，去重后 {}", partitionNames.size(), distinctPartitionNames.size());
        }

        // 3. 创建分区，收集首次失败的分区
        List<String> failedPartitions = new ArrayList<>();
        for (String partitionName : distinctPartitionNames) {
            try {
                boolean createSuccess = createPartition(collectionName, partitionName);
                if (!createSuccess) {
                    failedPartitions.add(partitionName);
                }
            } catch (Throwable e) {
                log.error("首次创建分区 {} 失败，集合 {}：{}", partitionName, collectionName, e.getMessage());
                failedPartitions.add(partitionName);
            }
        }

        // 4. 若无需重试或无失败分区，直接返回
        if (maxRetry == 0 || failedPartitions.isEmpty()) {
            createPartitionLogResult(collectionName, distinctPartitionNames.size(), failedPartitions);
            return failedPartitions;
        }

        // 5. 失败分区自动重试逻辑
        List<String> currentFailedPartitions = new ArrayList<>(failedPartitions);
        int retryCount = 0;

        while (retryCount < maxRetry && !currentFailedPartitions.isEmpty()) {
            retryCount++;
            log.info("开始第 {} 次重试，待重试分区数量：{}，分区列表：{}", retryCount, currentFailedPartitions.size(), currentFailedPartitions);

            // 临时存储本次重试失败的分区
            List<String> tempFailed = new ArrayList<>();

            // 对当前失败的分区再次串行创建
            for (String partitionName : currentFailedPartitions) {
                try {
                    boolean retrySuccess = createPartition(collectionName, partitionName);
                    if (!retrySuccess) {
                        tempFailed.add(partitionName);
                    } else {
                        log.info("第 {} 次重试创建分区 {} 成功，集合 {}", retryCount, partitionName, collectionName);
                    }
                } catch (Throwable e) {
                    log.error("第 {} 次重试创建分区 {} 失败，集合 {}：{}", retryCount, partitionName, collectionName, e.getMessage());
                    tempFailed.add(partitionName);
                }
            }
            // 更新失败分区列表
            currentFailedPartitions = tempFailed;
        }

        // 6. 最终结果日志
        createPartitionLogResult(collectionName, distinctPartitionNames.size(), currentFailedPartitions);
        return currentFailedPartitions;
    }

    /**
     * 重载方法：默认不重试（maxRetry = 0），兼容原有调用
     */
    public List<String> batchCreatePartitions(String collectionName, List<String> partitionNames) {
        return batchCreatePartitions(collectionName, partitionNames, 0);
    }

    /**
     * 批量创建分区结果日志
     */
    private void createPartitionLogResult(String collectionName, int totalCount, List<String> failedPartitions) {
        if (failedPartitions.isEmpty()) {
            log.info("批量创建分区完成，集合 {}，总数量 {}，全部成功创建/已存在", collectionName, totalCount);
        } else {
            log.error("批量创建分区完成，集合 {}，总数量 {}，最终失败数量 {}，失败分区：{}",
                    collectionName, totalCount, failedPartitions.size(), failedPartitions);
        }
    }

    /**
     * 检查指定分区是否存在于集合中
     */
    private boolean isPartitionExists(String collectionName, String partitionName) {
        try {
            ListPartitionsReq listPartitionsReq = ListPartitionsReq.builder()
                    .collectionName(collectionName)
                    .build();
            List<String> existingPartitions = client.listPartitions(listPartitionsReq);
            return existingPartitions.contains(partitionName);
        } catch (Throwable e) {
            log.error("查询集合 {} 的分区列表失败：{}", collectionName, e.getMessage(), e);
            throw new RuntimeException("查询分区列表失败：" + e.getMessage(), e);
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
            JsonObject jsonData = new JsonObject();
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

        // 3. 执行批量插入  todo “区分可重试异常 + 重试 + 计数校验 + 失败数据记录”，保证插入的可靠性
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
     * 单向量基础检索
     *
     * @param collectionName 集合名
     * @param queryText      检索向量（float[]）
     * @param topK           返回TopK数量
     * @param outputFields   输出字段（可为null，默认返回*）
     * @return 检索结果
     */
    public List<List<SearchResp.SearchResult>> searchBySingleVector(
            String collectionName,
            String queryText,
            int topK,
            List<String> outputFields) {
        MilvusSearchParam param = MilvusSearchParam.builder()
                .collectionName(collectionName)
                .queryVectors(Collections.singletonList(queryText))
                .topK(topK)
                .outputFields(outputFields)
                .build();
        return doSearch(param);
    }

    /**
     * 多向量基础检索
     *
     * @param collectionName 集合名
     * @param queryText      检索向量（float[]）
     * @param topK           返回TopK数量
     * @param outputFields   输出字段（可为null，默认返回*）
     * @return 检索结果
     */
    public List<List<SearchResp.SearchResult>> searchByBatchVector(
            String collectionName,
            String queryText,
            int topK,
            List<String> outputFields) {
        MilvusSearchParam param = MilvusSearchParam.builder()
                .collectionName(collectionName)
                .queryVectors(Collections.singletonList(queryText))
                .topK(topK)
                .outputFields(outputFields)
                .build();
        return doSearch(param);
    }

    /**
     * 单向量分区检索
     *
     * @param collectionName 集合名
     * @param queryText      检索向量（float[]）
     * @param topK           返回TopK数量
     * @param outputFields   输出字段（可为null，默认返回*）
     * @param partitionNames 目标分区名列表（不可为null/空）
     * @return 检索结果（外层List仅1个元素，对应单向量的TopK结果）
     */
    public List<List<SearchResp.SearchResult>> searchBySingleVectorWithPartition(
            String collectionName,
            String queryText,
            int topK,
            List<String> outputFields,
            List<String> partitionNames) {
        Assert.notNull(partitionNames, "分区检索失败：分区名列表不能为空");
        Assert.isTrue(!partitionNames.isEmpty(), "分区检索失败：至少指定一个分区");

        MilvusSearchParam param = MilvusSearchParam.builder()
                .collectionName(collectionName)
                .queryVectors(Collections.singletonList(queryText))
                .topK(topK)
                .outputFields(outputFields)
                .partitionNames(partitionNames) // 仅设置分区参数
                .build();
        return doSearch(param);
    }

    /**
     * 多向量多分区检索
     *
     * @param collectionName 集合名
     * @param queryTexts     检索向量列表（float[]）
     * @param topK           每个向量返回TopK数量
     * @param outputFields   输出字段（可为null，默认返回*）
     * @param partitionNames 目标分区名列表（不可为null/空）
     * @return 检索结果：外层List对应每个查询向量，内层List对应该向量的TopK结果
     */
    public List<List<SearchResp.SearchResult>> searchByBatchVectorWithPartition(
            String collectionName,
            List<String> queryTexts,
            int topK,
            List<String> outputFields,
            List<String> partitionNames) {
        Assert.notNull(partitionNames, "分区检索失败：分区名列表不能为空");
        Assert.isTrue(!partitionNames.isEmpty(), "分区检索失败：至少指定一个分区");

        MilvusSearchParam param = MilvusSearchParam.builder()
                .collectionName(collectionName)
                .queryVectors(queryTexts)
                .topK(topK)
                .outputFields(outputFields)
                .partitionNames(partitionNames)
                .build();
        return doSearch(param);
    }

    /**
     * 单向量过滤检索
     *
     * @param collectionName
     * @param queryText
     * @param topK
     * @param outputFields
     * @param filter         todo filter构造器
     * @return
     */
    public List<List<SearchResp.SearchResult>> searchBySingleVectorWithFilter(
            String collectionName,
            String queryText,
            int topK,
            List<String> outputFields,
            String filter,
            Map<String, Object> filterParam) {
        Assert.hasText(filter, "过滤检索失败：过滤条件不能为空");

        MilvusSearchParam param = MilvusSearchParam.builder()
                .collectionName(collectionName)
                .queryVectors(Collections.singletonList(queryText))
                .topK(topK)
                .outputFields(outputFields)
                .filter(filter) // 仅设置过滤参数
                .filterParam(filterParam)
                .build();
        return doSearch(param);
    }

    /**
     * 多向量过滤检索
     *
     * @param collectionName
     * @param queryTexts
     * @param topK
     * @param outputFields
     * @param filter
     * @return
     */
    public List<List<SearchResp.SearchResult>> searchByBatchVectorWithFilter(
            String collectionName,
            List<String> queryTexts,
            int topK,
            List<String> outputFields,
            String filter,
            Map<String, Object> filterParam) {
        Assert.hasText(filter, "过滤条件不能为空");

        MilvusSearchParam param = MilvusSearchParam.builder()
                .collectionName(collectionName)
                .queryVectors(queryTexts)
                .topK(topK)
                .outputFields(outputFields)
                .filter(filter)
                .filterParam(filterParam)
                .build();
        return doSearch(param);
    }

    /**
     * 单向量范围检索
     *
     * @param collectionName
     * @param queryText
     * @param topK
     * @param outputFields
     * @param rangeParams
     * @return
     */
    public List<List<SearchResp.SearchResult>> searchBySingleVectorWithRange(
            String collectionName,
            String queryText,
            int topK,
            List<String> outputFields,
            Map<String, Object> rangeParams) {
        Assert.notNull(rangeParams, "范围参数不能为空");

        MilvusSearchParam param = MilvusSearchParam.builder()
                .collectionName(collectionName)
                .queryVectors(Collections.singletonList(queryText))
                .topK(topK)
                .outputFields(outputFields)
                .rangeParams(rangeParams)
                .build();
        return doSearch(param);
    }

    /**
     * 多向量范围检索
     *
     * @param collectionName
     * @param queryTexts
     * @param topK
     * @param outputFields
     * @param rangeParams
     * @return
     */
    public List<List<SearchResp.SearchResult>> searchByBatchVectorWithRange(
            String collectionName,
            List<String> queryTexts,
            int topK,
            List<String> outputFields,
            Map<String, Object> rangeParams) {
        Assert.notNull(rangeParams, "范围参数不能为空");

        MilvusSearchParam param = MilvusSearchParam.builder()
                .collectionName(collectionName)
                .queryVectors(queryTexts)
                .topK(topK)
                .outputFields(outputFields)
                .rangeParams(rangeParams)
                .build();
        return doSearch(param);
    }

    /**
     * 通用查询逻辑
     */
    private List<List<SearchResp.SearchResult>> doSearch(MilvusSearchParam param) {
        // 1. 基础参数校验（仅校验必传参数）
        Assert.hasText(param.getCollectionName(), "集合名不能为空");
        Assert.notNull(param.getQueryVectors(), "检索向量列表不能为空");
        Assert.isTrue(param.getTopK() > 0 && param.getTopK() <= 1000, "topK必须在1~1000之间");
        if (!hasCollection(param.getCollectionName())) {
            throw new RuntimeException("集合[" + param.getCollectionName() + "]不存在，无法检索");
        }

        // 2. 补全默认参数
        List<String> finalOutputFields = param.getOutputFields() == null ? Collections.singletonList("*") : param.getOutputFields();
        // 3. 向量转换
        List<float[]> queryVectors = new ArrayList<>();
        for (String queryVector : param.getQueryVectors()) {
            queryVectors.add(embedText(queryVector));
        }
        // 3.1 空向量过滤
        List<BaseVector> baseVectors = queryVectors.stream()
                .filter(array -> array != null && array.length > 0)
                .map(FloatVec::new)
                .collect(Collectors.toList());
        if (baseVectors.isEmpty()) {
            log.warn("集合[{}]检索：无有效向量（所有向量为null/空数组）", param.getCollectionName());
            return Collections.emptyList();
        }

        // 4. 构建检索请求（核心：从参数对象中绑定所有参数）
        SearchReq.SearchReqBuilder reqBuilder = SearchReq.builder()
                .collectionName(param.getCollectionName())
                .data(baseVectors)
                .topK(param.getTopK())
                .outputFields(finalOutputFields);

        // 4.1 过滤条件
        if (StringUtils.isNotBlank(param.getFilter())) {
            reqBuilder.filter(param.getFilter());
            reqBuilder.filterTemplateValues(param.getFilterParam());
            log.info("集合[{}]检索：过滤条件={}", param.getCollectionName(), param.getFilter());
        }
        // 4.2 分区参数
        if (param.getPartitionNames() != null && !param.getPartitionNames().isEmpty()) {
            reqBuilder.partitionNames(param.getPartitionNames());
            log.info("集合[{}]检索：限定分区={}", param.getCollectionName(), param.getPartitionNames());
        }
        // 4.3 范围参数
        if (param.getRangeParams() != null && !param.getRangeParams().isEmpty()) {
            reqBuilder.searchParams(param.getRangeParams());
            log.info("集合[{}]检索：范围参数={}", param.getCollectionName(), param.getRangeParams());
        }
        // 4.4 分组参数
        if (StringUtils.isNotBlank(param.getGroupParam())) {
            reqBuilder.groupByFieldName(param.getGroupParam());
            log.info("集合[{}]检索：分组参数={}", param.getCollectionName(), param.getGroupParam());
        }

        // 5. 执行检索
        try {
            SearchResp resp = client.search(reqBuilder.build());
            List<List<SearchResp.SearchResult>> results = resp.getSearchResults();

            // 6. 打印日志
            log.info("集合[{}]检索完成：处理{}个有效向量，返回{}组Top{}结果",
                    param.getCollectionName(), baseVectors.size(), results.size(), param.getTopK());
            return results;
        } catch (Throwable e) {
            log.error("集合[{}]向量检索失败（过滤：{}，分区：{}，范围：{}）",
                    param.getCollectionName(), param.getFilter(), param.getPartitionNames(), param.getRangeParams(), e);
            throw new RuntimeException("向量检索失败：" + e.getMessage(), e);
        }
    }


    /**
     * 通用灵活检索：业务方自主组装SearchReq（支持任意复杂组合：分区+过滤+范围+分组等）
     *
     * @param searchReq
     * @return
     */
    public List<List<SearchResp.SearchResult>> search(SearchReq searchReq) {
        // 1. 基础通用校验（仅校验核心必传项，不干预业务属性）
        Assert.notNull(searchReq, "SearchReq不能为空");
        Assert.hasText(searchReq.getCollectionName(), "集合名不能为空");
        Assert.notNull(searchReq.getData(), "检索向量列表不能为空");
        Assert.isTrue(!searchReq.getData().isEmpty(), "检索向量列表不能为空");

        // 2. 集合存在性校验
        if (!hasCollection(searchReq.getCollectionName())) {
            throw new RuntimeException("集合[" + searchReq.getCollectionName() + "]不存在");
        }

        // 3. 执行检索
        try {
            log.info("灵活检索开始：集合={}，topK={}，分区={}，过滤={}",
                    searchReq.getCollectionName(), searchReq.getTopK(),
                    searchReq.getPartitionNames(), searchReq.getFilter());

            SearchResp resp = client.search(searchReq);
            List<List<SearchResp.SearchResult>> results = resp.getSearchResults();

            // 4. 结果日志
            log.info("灵活检索完成：集合={}，返回{}组结果",
                    searchReq.getCollectionName(), results.size());

            return results;
        } catch (Throwable e) {
            log.error("灵活检索失败：集合={}", searchReq.getCollectionName(), e);
            throw new RuntimeException("Milvus检索失败：" + e.getMessage(), e);
        }
    }

    /**
     * 混合搜索
     *
     * @param hybridSearchReq
     * @return
     */
    public List<List<SearchResp.SearchResult>> hybridSearch(HybridSearchReq hybridSearchReq) {
        // 1. 集合存在性校验
        if (!hasCollection(hybridSearchReq.getCollectionName())) {
            throw new RuntimeException("集合[" + hybridSearchReq.getCollectionName() + "]不存在");
        }

        // 2. 执行检索
        try {
            SearchResp resp = client.hybridSearch(hybridSearchReq);
            List<List<SearchResp.SearchResult>> results = resp.getSearchResults();

            // 3. 结果日志
            log.info("检索完成，返回{}组结果", results.size());
            return results;
        } catch (Throwable e) {
            log.error("灵活检索失败:", e);
            throw new RuntimeException("Milvus检索失败：" + e.getMessage(), e);
        }
    }

    /**
     * 按实体ID批量查询数据
     *
     * @param collectionName 集合名称
     * @param ids            要查询的实体ID列表
     * @param outputFields   要返回的字段列表
     * @return 按ID查询的结果列表，每个元素对应一个ID的实体数据
     */
    public List<QueryResp.QueryResult> getByIds(String collectionName, List<Object> ids, List<String> outputFields) {
        // 1. 参数校验（避免无效请求）
        Assert.hasText(collectionName, "集合名称不能为空");
        Assert.notNull(ids, "查询ID列表不能为空");
        Assert.isTrue(!ids.isEmpty(), "查询ID列表不能为空");

        try {
            // 2. 构建Get请求
            GetReq getReq = GetReq.builder()
                    .collectionName(collectionName)
                    .ids(ids) // 传入要查询的ID列表
                    .outputFields(outputFields == null ? Collections.singletonList("*") : outputFields) // 输出字段，null则返回所有
                    .build();

            // 3. 执行查询
            GetResp getResp = client.get(getReq);
            List<QueryResp.QueryResult> results = getResp.getGetResults();

            // 4. 日志打印
            log.info("按ID查询完成：集合={}，查询ID数={}，返回结果数={}",
                    collectionName, ids.size(), results.size());

            return results;
        } catch (Throwable e) {
            log.error("按ID查询失败：集合={}，ID列表={}", collectionName, ids, e);
            throw new RuntimeException("Milvus按ID查询失败：" + e.getMessage(), e);
        }
    }


    /**
     * 分页查询
     *
     * @param searchIteratorReq 业务方自主组装的迭代检索请求（包含集合名、向量、批次大小等所有参数）
     */
    public SearchIterator searchByIterator(SearchIteratorReq searchIteratorReq) {
        // 1. 核心参数校验（针对 SearchIteratorReq 的必传字段）
        Assert.notNull(searchIteratorReq, "SearchIteratorReq 不能为空");
        Assert.hasText(searchIteratorReq.getCollectionName(), "集合名称（collectionName）不能为空");
        Assert.notNull(searchIteratorReq.getBatchSize(), "批次大小（batchSize）不能为空");
        Assert.isTrue(searchIteratorReq.getBatchSize() > 0, "批次大小（batchSize）必须大于 0");

        SearchIterator searchIterator;
        try {
            // 2. 执行迭代式检索
            searchIterator = client.searchIterator(searchIteratorReq);
        } catch (Throwable e) {
            log.error("searchByIterator查询失败：", e);
            throw new RuntimeException("searchByIterator查询失败：" + e.getMessage(), e);
        }
        return searchIterator;
    }

    /**
     * 文本向量化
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

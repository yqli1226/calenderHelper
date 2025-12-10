package com.arclearn.calendarhelper.memory.milvus.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class MilvusSearchParam {
    // 必传参数
    private String collectionName; // 集合名
    private List<String> queryVectors; // 检索文本
    private int topK; // TopK数量
    // 可选参数（默认null）
    private List<String> outputFields; // 输出字段
    private String filter; // 过滤模板
    private Map<String, Object> filterParam; //过滤模板参数
    private List<String> partitionNames; // 分区名列表
    private Map<String, Object> rangeParams; // 范围搜索参数（如相似度区间、向量维度范围）
    private String groupParam; // 分组搜索参数
}
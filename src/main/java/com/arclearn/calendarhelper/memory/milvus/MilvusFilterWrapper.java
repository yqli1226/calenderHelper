package com.arclearn.calendarhelper.memory.milvus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * @author 汪立然
 */
public class MilvusFilterWrapper {

    // 存储单个过滤条件的片段（如"age > {age_1}"）
    private final List<String> conditionFragments = new ArrayList<>();
    // 存储过滤参数（占位符→实际值）
    private final Map<String, Object> filterParams = new HashMap<>();
    // 参数计数器：保证同一字段多次使用时占位符唯一（如age_1、age_2）
    private final Map<String, AtomicInteger> paramCounter = new HashMap<>();
    // 当前条件的逻辑连接符（默认AND，可通过or()切换）
    private String currentConnector = "AND";

    // ========== 基础比较条件 ==========
    /** 等于：field = value */
    public MilvusFilterWrapper eq(String field, Object value) {
        addCompareCondition(field, "=", value);
        return this;
    }

    /** 不等于：field != value */
    public MilvusFilterWrapper ne(String field, Object value) {
        addCompareCondition(field, "!=", value);
        return this;
    }

    /** 大于：field > value */
    public MilvusFilterWrapper gt(String field, Object value) {
        addCompareCondition(field, ">", value);
        return this;
    }

    /** 小于：field < value */
    public MilvusFilterWrapper lt(String field, Object value) {
        addCompareCondition(field, "<", value);
        return this;
    }

    /** 大于等于：field >= value */
    public MilvusFilterWrapper ge(String field, Object value) {
        addCompareCondition(field, ">=", value);
        return this;
    }

    /** 小于等于：field <= value */
    public MilvusFilterWrapper le(String field, Object value) {
        addCompareCondition(field, "<=", value);
        return this;
    }


    // ========== 集合条件 ==========
    /** IN：field IN {paramKey} */
    public MilvusFilterWrapper in(String field, List<?> values) {
        String paramKey = getUniqueParamKey(field);
        conditionFragments.add(String.format("%s IN {%s}", field, paramKey));
        filterParams.put(paramKey, values);
        return this;
    }

    /** NOT IN：field NOT IN {paramKey} */
    public MilvusFilterWrapper notIn(String field, List<?> values) {
        String paramKey = getUniqueParamKey(field);
        conditionFragments.add(String.format("%s NOT IN {%s}", field, paramKey));
        filterParams.put(paramKey, values);
        return this;
    }


    // ========== 逻辑连接符 ==========
    /** 切换下一个条件的连接符为OR（默认是AND） */
    public MilvusFilterWrapper or() {
        this.currentConnector = "OR";
        return this;
    }


    // ========== 构建最终结果 ==========
    /** 生成Milvus所需的expr和filter_params */
    public MilvusFilterResult build() {
        StringBuilder exprBuilder = new StringBuilder();
        for (int i = 0; i < conditionFragments.size(); i++) {
            if (i > 0) {
                // 拼接逻辑连接符（AND/OR）
                exprBuilder.append(" ").append(currentConnector).append(" ");
                // 重置连接符为默认AND（避免后续条件继承OR）
                this.currentConnector = "AND";
            }
            exprBuilder.append(conditionFragments.get(i));
        }
        return new MilvusFilterResult(exprBuilder.toString(), filterParams);
    }


    /** 添加比较型条件（如=、>） */
    private void addCompareCondition(String field, String operator, Object value) {
        String paramKey = getUniqueParamKey(field);
        conditionFragments.add(String.format("%s %s {%s}", field, operator, paramKey));
        filterParams.put(paramKey, value);
    }

    /** 生成唯一的参数占位符（如age_1、age_2） */
    private String getUniqueParamKey(String field) {
        AtomicInteger counter = paramCounter.getOrDefault(field, new AtomicInteger(0));
        int count = counter.incrementAndGet();
        paramCounter.put(field, counter);
        return field + "_" + count;
    }
}

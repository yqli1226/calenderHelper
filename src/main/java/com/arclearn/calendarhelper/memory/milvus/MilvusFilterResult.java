package com.arclearn.calendarhelper.memory.milvus;

import lombok.Data;

import java.util.Map;

@Data
public class MilvusFilterResult {

    // 过滤表达式（如"age > {age_1} AND city IN {city_2}"）
    private final String expr;
    // 过滤表达式对应的参数（如{"age_1":25, "city_2":["北京","上海"]}）
    private final Map<String, Object> filterParams;

    public MilvusFilterResult(String expr, Map<String, Object> filterParams) {
        this.expr = expr;
        this.filterParams = filterParams;
    }

    public String getExpr() {
        return expr;
    }

    public Map<String, Object> getFilterParams() {
        return filterParams;
    }
}

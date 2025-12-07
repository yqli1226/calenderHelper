package com.arclearn.calendarhelper.web.entity.feishu;

import lombok.Data;

@Data
public class Customer {
    private String name;
    private boolean vip;
    private double totalAmount;
    private double finalAmount; // 将被规则修改

    public Customer(String name, boolean vip, double totalAmount) {
        this.name = name;
        this.vip = vip;
        this.totalAmount = totalAmount;
    }
}
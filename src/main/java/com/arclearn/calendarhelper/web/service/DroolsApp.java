package com.arclearn.calendarhelper.web.service;


import com.arclearn.calendarhelper.web.entity.feishu.Customer;
import org.drools.io.ClassPathResource;
import org.kie.api.KieServices;
import org.kie.api.builder.KieFileSystem;
import org.kie.api.runtime.KieContainer;
import org.kie.api.runtime.KieSession;

public class DroolsApp {
    public static void main(String[] args) {
        KieServices kieServices = KieServices.Factory.get();
        KieFileSystem kfs = kieServices.newKieFileSystem();
        kfs.write("src/main/resources/rules/discountRules.drl",
                  new ClassPathResource("rules/discountRules.drl", DroolsApp.class));

        KieContainer kContainer = kieServices.newKieContainer(
            kieServices.newKieBuilder(kfs).buildAll().getKieModule().getReleaseId()
        );

        KieSession kSession = kContainer.newKieSession();

        // 插入事实创建
        kSession.insert(new Customer("张三", true, 1200));
        kSession.insert(new Customer("李四", false, 600));
        kSession.insert(new Customer("王五", true, 200));
        //执行
        kSession.fireAllRules();
        kSession.dispose();
    }
}
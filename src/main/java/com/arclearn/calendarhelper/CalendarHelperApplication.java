package com.arclearn.calendarhelper;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication(exclude = {
        DataSourceAutoConfiguration.class,
        MybatisPlusAutoConfiguration.class
})
@EnableAsync
//@MapperScan("com.arclearn.calendarhelper.infrastructure.memory.mapper") // 👈 必须指向你的 mapper 包
public class CalendarHelperApplication {

    public static void main(String[] args) {
        SpringApplication.run(CalendarHelperApplication.class, args);
    }

}

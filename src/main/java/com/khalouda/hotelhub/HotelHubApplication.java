package com.khalouda.hotelhub;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan("com.khalouda.hotelhub.repository")
@EnableScheduling
public class HotelHubApplication {

    public static void main(String[] args) {
        SpringApplication.run(HotelHubApplication.class, args);
    }

}

package com.khalouda.hotelhub;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.khalouda.hotelhub.repository")
public class HotelHubApplication {

    public static void main(String[] args) {
        SpringApplication.run(HotelHubApplication.class, args);
    }

}

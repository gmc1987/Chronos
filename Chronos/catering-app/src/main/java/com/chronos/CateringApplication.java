package com.chronos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EntityScan({"com.chronos.model", "com.chronos.industry.model"})
@EnableJpaRepositories({"com.chronos.Idao", "com.chronos.industry.dao"})
public class CateringApplication {
    public static void main(String[] args) {
        SpringApplication.run(CateringApplication.class, args);
    }
}

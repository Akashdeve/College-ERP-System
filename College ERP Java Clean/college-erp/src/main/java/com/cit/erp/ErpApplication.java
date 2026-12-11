package com.cit.erp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;

/**
 * CIT AI&DS Department ERP. Spring Boot serves the React screens and a small REST API;
 * all the real work is done by the framework-free services in {@code com.cit.erp.core}.
 */
@SpringBootApplication(exclude = DataSourceAutoConfiguration.class) // the core manages its own SQLite connection
public class ErpApplication {
    public static void main(String[] args) {
        SpringApplication.run(ErpApplication.class, args);
    }
}

package com.askdata;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

@SpringBootApplication
@ConfigurationPropertiesScan
@OpenAPIDefinition(info = @Info(title = "Ask Your Data API", version = "0.1.0",
        description = "Plain-English questions -> SQL (English2SQL model) -> safety checks -> Oracle"))
public class AskDataApplication {

    public static void main(String[] args) {
        SpringApplication.run(AskDataApplication.class, args);
    }
}

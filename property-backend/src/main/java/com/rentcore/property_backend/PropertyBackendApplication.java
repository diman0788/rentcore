package com.rentcore.property_backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.rentcore")
public class PropertyBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(PropertyBackendApplication.class, args);
	}

}
package com.paylink;

import org.springframework.boot.SpringApplication;

public class TestPaylinkBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(PaylinkBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}

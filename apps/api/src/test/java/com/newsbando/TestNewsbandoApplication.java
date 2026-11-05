package com.newsbando;

import org.springframework.boot.SpringApplication;

public class TestNewsbandoApplication {

	public static void main(String[] args) {
		SpringApplication.from(NewsbandoApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}

package com.allergysafe.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AllerjiBackendApplication {

  public static void main(String[] args) {
    SpringApplication.run(AllerjiBackendApplication.class, args);
  }
}

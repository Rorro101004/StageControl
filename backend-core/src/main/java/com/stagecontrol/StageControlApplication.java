package com.stagecontrol;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de entrada principal del núcleo transaccional de StageControl.
 */
@SpringBootApplication
public class StageControlApplication {

    public static void main(String[] args) {
        SpringApplication.run(StageControlApplication.class, args);
    }
}

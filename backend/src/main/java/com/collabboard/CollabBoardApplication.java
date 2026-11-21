package com.collabboard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class CollabBoardApplication {
    public static void main(String[] args) {
        // PostgreSQL images may omit legacy time-zone aliases supplied by the host JVM.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(CollabBoardApplication.class, args);
    }
}

package com.terranova;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/**
 * TERRANOVA - Smart EV Charging and Station Management System (REST API).
 * The default in-memory user is disabled: authentication is JWT-only.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class TerranovaBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(TerranovaBackendApplication.class, args);
    }
}

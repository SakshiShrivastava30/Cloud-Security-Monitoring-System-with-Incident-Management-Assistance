package com.example.demo;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HomeController {

    /** The deployed build contains the dashboard. When run on a laptop, Vite serves it instead. */
    @GetMapping("/")
    public ResponseEntity<?> home() {
        Resource dashboard = new ClassPathResource("static/index.html");
        if (dashboard.exists()) {
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_HTML)
                    .cacheControl(CacheControl.noCache())
                    .body(dashboard);
        }
        return ResponseEntity.ok("Cloud Monitoring System Backend is running!");
    }
}

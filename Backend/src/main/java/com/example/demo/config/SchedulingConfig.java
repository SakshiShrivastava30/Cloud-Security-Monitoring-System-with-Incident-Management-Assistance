package com.example.demo.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled jobs (e.g. clean-up of old read notifications). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}

package com.example.demo.event;

import com.example.demo.entity.MonitorEvent;

import java.util.List;

/**
 * Published by the ingestion API after a batch of monitoring events is saved.
 * Listeners that use AFTER_COMMIT only see it once the events are really in PostgreSQL.
 */
public record MonitorEventsSavedEvent(List<MonitorEvent> events) {}

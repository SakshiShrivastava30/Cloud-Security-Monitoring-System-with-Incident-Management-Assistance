package com.example.demo.service;

import com.example.demo.entity.Alert;
import com.example.demo.entity.AlertSeverity;
import com.example.demo.entity.AlertStatus;
import com.example.demo.entity.MonitorEvent;
import com.example.demo.repository.AlertRepository;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AlertServiceGroupingTest {

    private final AlertRepository repo = mock(AlertRepository.class);
    private final AlertService service = new AlertService(repo, new AlertRuleEngine());

    private static MonitorEvent suspiciousFile(long id, String severity) {
        MonitorEvent e = new MonitorEvent();
        e.setId(id);
        e.setTimestamp(OffsetDateTime.now());
        e.setEventCategory("security");
        e.setEventType("suspicious_file_indicator");
        e.setSource("test");
        e.setSeverity(severity);
        e.setFilePath("C:\\Users\\me\\Downloads\\tool.ps1");
        e.setDetailsJson("{\"reasons\":[{\"reason\":\"executable_or_script_in_downloads_directory\",\"severity\":\"" + severity + "\"}]}");
        return e;
    }

    @Test
    void firstOccurrenceCreatesAlert() {
        when(repo.findFirstByRuleCodeAndGroupKeyAndStatusNotOrderByCreatedAtDesc(any(), any(), any()))
                .thenReturn(Optional.empty());

        assertTrue(service.evaluateAndCreate(suspiciousFile(1, "low")));

        ArgumentCaptor<Alert> saved = ArgumentCaptor.forClass(Alert.class);
        verify(repo).save(saved.capture());
        assertEquals("SUSPICIOUS_FILE", saved.getValue().getRuleCode());
        assertEquals(1, saved.getValue().getOccurrenceCount());
        assertEquals("file:c:\\users\\me\\downloads\\tool.ps1", saved.getValue().getGroupKey());
    }

    @Test
    void repeatWhileOpenIsCountedNotDuplicated() {
        Alert open = new Alert();
        open.setRuleCode("SUSPICIOUS_FILE");
        open.setSeverity(AlertSeverity.LOW);
        open.setStatus(AlertStatus.NEW);
        open.setOccurrenceCount(3);
        when(repo.findFirstByRuleCodeAndGroupKeyAndStatusNotOrderByCreatedAtDesc(
                eq("SUSPICIOUS_FILE"), eq("file:c:\\users\\me\\downloads\\tool.ps1"), eq(AlertStatus.RESOLVED)))
                .thenReturn(Optional.of(open));

        assertFalse(service.evaluateAndCreate(suspiciousFile(2, "medium")));

        assertEquals(4, open.getOccurrenceCount());
        assertEquals(2L, open.getLastMonitorEventId());
        assertEquals(AlertSeverity.MEDIUM, open.getSeverity());   // escalated
        verify(repo).save(open);
        verify(repo, never()).existsByDeduplicationKey(any());
    }

    @Test
    void ordinaryEventCreatesNothing() {
        MonitorEvent e = new MonitorEvent();
        e.setId(5L);
        e.setEventCategory("file");
        e.setEventType("file_created");
        e.setSeverity("informational");
        assertFalse(service.evaluateAndCreate(e));
        verifyNoInteractions(repo);
    }
}

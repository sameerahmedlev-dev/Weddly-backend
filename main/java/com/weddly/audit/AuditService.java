package com.weddly.audit;

import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class AuditService {
    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    public void record(UUID actorUserId, UUID eventId, String action, String entityType, UUID entityId, String details) {
        repository.save(new AuditLogEntity(actorUserId, eventId, action, entityType, entityId, details));
    }
}

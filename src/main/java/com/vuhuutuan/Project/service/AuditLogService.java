package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AuditLog;
import com.vuhuutuan.Project.repository.AuditLogRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class AuditLogService {
    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    /**
     * Ghi một dòng nhật ký trong giao dịch riêng, tách biệt với thao tác chính
     * (thao tác đó đã lưu xong khi nhật ký được ghi).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String username, String module, String description, String path) {
        AuditLog entry = new AuditLog();
        entry.setTime(LocalDateTime.now());
        entry.setUsername(truncate(username == null || username.isBlank() ? "(không rõ)" : username, 50));
        entry.setModule(truncate(module, 60));
        entry.setDescription(truncate(description, 500));
        entry.setPath(truncate(path, 255));
        auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> search(
            String keyword, String module, LocalDateTime fromTime, LocalDateTime untilTime, Pageable pageable
    ) {
        return auditLogRepository.search(keyword, module, fromTime, untilTime, pageable);
    }

    @Transactional(readOnly = true)
    public List<String> modules() {
        return auditLogRepository.findModules();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}

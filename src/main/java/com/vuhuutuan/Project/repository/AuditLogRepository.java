package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    @Query("""
            select a from AuditLog a
            where (:keyword is null
                   or lower(a.username) like :keyword
                   or lower(a.description) like :keyword
                   or lower(a.module) like :keyword)
              and (:module is null or a.module = :module)
              and (:fromTime is null or a.time >= :fromTime)
              and (:untilTime is null or a.time < :untilTime)
            order by a.time desc, a.id desc
            """)
    Page<AuditLog> search(
            @Param("keyword") String keyword,
            @Param("module") String module,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("untilTime") LocalDateTime untilTime,
            Pageable pageable
    );

    @Query("select distinct a.module from AuditLog a order by a.module")
    List<String> findModules();
}

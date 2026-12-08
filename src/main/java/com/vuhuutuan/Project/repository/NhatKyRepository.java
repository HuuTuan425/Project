package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.NhatKy;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NhatKyRepository extends JpaRepository<NhatKy, Long> {
    @Query("""
            SELECT n FROM NhatKy n
            WHERE (:from IS NULL OR n.time >= :from)
              AND (:to IS NULL OR n.time < :to)
              AND (:username IS NULL OR LOWER(n.username) = :username)
              AND (:action IS NULL OR n.action = :action)
              AND (:keyword IS NULL OR LOWER(n.target) LIKE :keyword OR LOWER(n.detail) LIKE :keyword)
            ORDER BY n.time DESC, n.id DESC
            """)
    Page<NhatKy> search(@Param("from") LocalDateTime from,
                        @Param("to") LocalDateTime to,
                        @Param("username") String username,
                        @Param("action") String action,
                        @Param("keyword") String keyword,
                        Pageable pageable);

    @Query("SELECT DISTINCT n.action FROM NhatKy n ORDER BY n.action")
    List<String> findActions();

    @Query("SELECT DISTINCT n.username FROM NhatKy n WHERE n.username IS NOT NULL ORDER BY n.username")
    List<String> findUsernames();
}

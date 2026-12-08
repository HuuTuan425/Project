package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.Attendance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface AttendanceRepository extends JpaRepository<Attendance, Long> {
    List<Attendance> findByWorkDateBetweenOrderByCheckInAsc(LocalDate from, LocalDate to);

    List<Attendance> findByAccountIdAndWorkDateBetweenOrderByCheckInDesc(Long accountId, LocalDate from, LocalDate to);

    Optional<Attendance> findFirstByAccountIdAndCheckOutIsNullOrderByCheckInDesc(Long accountId);
}

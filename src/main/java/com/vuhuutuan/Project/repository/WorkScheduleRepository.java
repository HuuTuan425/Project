package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.WorkSchedule;
import com.vuhuutuan.Project.model.WorkShift;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface WorkScheduleRepository extends JpaRepository<WorkSchedule, Long> {
    List<WorkSchedule> findByWorkDateBetween(LocalDate from, LocalDate to);

    List<WorkSchedule> findByAccountIdAndWorkDate(Long accountId, LocalDate workDate);

    List<WorkSchedule> findByAccountIdAndWorkDateBetweenOrderByWorkDateAsc(Long accountId, LocalDate from, LocalDate to);

    @Modifying
    @Query("delete from WorkSchedule s where s.workDate between :from and :to")
    int deleteByWorkDateBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    boolean existsByShift(WorkShift shift);
}

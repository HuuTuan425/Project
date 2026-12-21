package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.ThuChi;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface ThuChiRepository extends JpaRepository<ThuChi, Long> {
    @Query(value = """
            select t from ThuChi t join fetch t.createdBy left join fetch t.voidedBy
            where t.date >= :fromDate and t.date <= :toDate and (:userId is null or t.createdBy.id = :userId)
            order by t.date desc, t.id desc
            """, countQuery = """
            select count(t) from ThuChi t
            where t.date >= :fromDate and t.date <= :toDate and (:userId is null or t.createdBy.id = :userId)
            """)
    Page<ThuChi> search(@Param("fromDate") LocalDate from, @Param("toDate") LocalDate to,
                        @Param("userId") Long userId, Pageable pageable);

    @Query("select t from ThuChi t join fetch t.createdBy where t.payrollMonth = :month")
    java.util.Optional<ThuChi> findPayroll(@Param("month") String month);

    /** {nhóm, tổng tiền} theo ngày phát sinh, bỏ khoản đã hủy. */
    @Query("""
            select t.category, sum(t.amount) from ThuChi t
            where t.voidedAt is null and t.date >= :fromDate and t.date <= :toDate
            and (:userId is null or t.createdBy.id = :userId)
            group by t.category
            """)
    List<Object[]> sumByCategory(@Param("fromDate") LocalDate from, @Param("toDate") LocalDate to,
                                 @Param("userId") Long userId);

    /** Chốt ca: {nhóm, tổng} lấy từ hoặc bỏ vào két trong ca. Khoản hủy sau khi chốt vẫn tính để biên bản cũ không đổi. */
    @Query("""
            select t.category, sum(t.amount) from ThuChi t
            where t.fromTill = true and t.createdBy.id = :userId
            and t.createdAt >= :fromTime and t.createdAt < :untilTime
            and (t.voidedAt is null or t.voidedAt >= :untilTime)
            group by t.category
            """)
    List<Object[]> sumTillByCategory(@Param("userId") Long userId, @Param("fromTime") LocalDateTime fromTime,
                                     @Param("untilTime") LocalDateTime untilTime);
}

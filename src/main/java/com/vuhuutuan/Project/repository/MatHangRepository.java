package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.MatHang;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import jakarta.persistence.LockModeType;

import java.util.List;

@Repository
public interface MatHangRepository extends JpaRepository<MatHang, Long> {
    List<MatHang> findByDeletedAtIsNullOrderByTenMatHangAsc();

    List<MatHang> findByDeletedAtIsNullAndTenMatHangContainingIgnoreCaseOrderByTenMatHangAsc(String query);

    java.util.Optional<MatHang> findByMaMatHangAndDeletedAtIsNull(Long maMatHang);

    @Query("""
            select m from MatHang m
            where m.deletedAt is null
            and (:query is null
                or (:productId is not null
                    and (m.maMatHang = :productId or coalesce(m.maVach, '') like :query))
                or (:productId is null
                    and (lower(m.tenMatHang) like :query
                        or lower(coalesce(m.hangSanXuat, '')) like :query
                        or lower(coalesce(m.maVach, '')) like :query)))
            order by m.maMatHang
            """)
    List<MatHang> searchProducts(
            @Param("productId") Long productId,
            @Param("query") String query
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from MatHang m where m.maMatHang = :id")
    java.util.Optional<MatHang> findByIdForUpdate(@Param("id") Long id);

    // Trang tổng quan: mặt hàng có tồn kho đã chạm mức tối thiểu riêng của nó (kể cả hết hàng).
    // Mức tối thiểu của hàng cân ký tính theo kg còn tồn kho lưu theo gam, nên nhân 1000.
    @Query("""
            select m from MatHang m
            where m.deletedAt is null
              and m.quantityInStock <= m.tonKhoToiThieu * (case when m.banTheoCan = true then 1000 else 1 end)
            order by m.quantityInStock asc, m.tenMatHang asc
            """)
    List<MatHang> findLowStock(org.springframework.data.domain.Pageable pageable);

    @Query("""
            select count(m) from MatHang m
            where m.deletedAt is null
              and m.quantityInStock <= m.tonKhoToiThieu * (case when m.banTheoCan = true then 1000 else 1 end)
            """)
    long countLowStock();

    // Danh mục hàng
    long countByDanhMucAndDeletedAtIsNull(com.vuhuutuan.Project.model.DanhMuc danhMuc);

    @Query("""
            select m.danhMuc.maDanhMuc, count(m) from MatHang m
            where m.deletedAt is null and m.danhMuc is not null
            group by m.danhMuc.maDanhMuc
            """)
    List<Object[]> countActiveProductsByCategory();

    @org.springframework.data.jpa.repository.Modifying
    @Query("update MatHang m set m.danhMuc = null where m.danhMuc = :danhMuc")
    int detachCategory(@org.springframework.data.repository.query.Param("danhMuc")
                       com.vuhuutuan.Project.model.DanhMuc danhMuc);

    // Mã vạch: mỗi mã chỉ thuộc về một mặt hàng
    boolean existsByMaVach(String maVach);

    boolean existsByMaVachAndMaMatHangNot(String maVach, Long maMatHang);
}

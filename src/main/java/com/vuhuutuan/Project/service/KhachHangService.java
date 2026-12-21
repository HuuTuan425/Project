package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.KhachHang;
import com.vuhuutuan.Project.repository.KhachHangRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class KhachHangService {

    @Autowired
    private KhachHangRepository khachHangRepository;

    @Autowired
    private KhachNoService khachNoService;


    public List<KhachHang> findAll() {
        return khachHangRepository.findAll().stream()
                .filter(khachHang -> !khachHang.isDeleted())
                .toList();
    }

    public Page<KhachHang> searchCustomers(String search, Pageable pageable) {
        return khachHangRepository.searchCustomers(search, pageable);
    }

    public KhachHang findById(Long id) {
        return khachHangRepository.findById(id)
                .filter(khachHang -> !khachHang.isDeleted())
                .orElse(null);
    }

    public void save(KhachHang khachHang) {
        khachHangRepository.save(khachHang);
    }

    /**
     * Cập nhật thông tin cá nhân của khách hàng. Điểm thưởng không lấy từ biểu mẫu mà giữ
     * nguyên giá trị trong CSDL, vì điểm chỉ thay đổi qua lập và hủy hóa đơn. Dòng khách hàng
     * được khóa như khi lập hóa đơn, để thao tác sửa không ghi đè điểm vừa được cộng hoặc trừ.
     */
    @Transactional
    public void updateCustomer(Long id, KhachHang changes) {
        KhachHang customer = khachHangRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy khách hàng."));
        if (customer.isDeleted()) {
            throw new IllegalStateException("Khách hàng đã được xóa.");
        }
        customer.setHoTen(changes.getHoTen().trim());
        customer.setSoCMND(changes.getSoCMND() == null ? "" : changes.getSoCMND().trim());
        customer.setNgaySinh(changes.getNgaySinh());
        customer.setDiaChi(changes.getDiaChi());
        customer.setEmail(changes.getEmail());
        customer.setSoDienThoai(changes.getSoDienThoai());
        customer.setLoaiKhachHang(changes.getLoaiKhachHang());
        khachHangRepository.save(customer);
    }

    @Transactional
    public void deleteById(Long id) {
        KhachHang khachHang = khachHangRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy khách hàng."));
        if (khachHang.isDeleted()) {
            throw new IllegalStateException("Khách hàng đã được xóa.");
        }
        double owing = khachNoService.balance(id);
        if (owing > 0) {
            throw new IllegalStateException("Khách còn nợ " + AuditService.vnd(owing) + " nên chưa xóa được.");
        }
        khachHang.setDeletedAt(LocalDateTime.now());
        khachHangRepository.save(khachHang);
    }
}

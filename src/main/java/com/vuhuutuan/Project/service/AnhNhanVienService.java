package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AnhNhanVien;
import com.vuhuutuan.Project.repository.AnhNhanVienRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Ảnh nhân viên; đọc và thu nhỏ giống ảnh mặt hàng. */
@Service
public class AnhNhanVienService {
    private final AnhNhanVienRepository repository;
    private volatile Map<Long, String> cached;
    private volatile long cachedAt;

    public AnhNhanVienService(AnhNhanVienRepository repository) {
        this.repository = repository;
    }

    /** Đường dẫn ảnh theo mã tài khoản. Đầu trang nào cũng cần nên nhớ kết quả 30 giây. */
    public Map<Long, String> urls() {
        Map<Long, String> urls = cached;
        long now = System.currentTimeMillis();
        if (urls == null || now - cachedAt > 30_000) {
            urls = new HashMap<>();
            for (AnhNhanVienRepository.Version version : repository.findVersions()) {
                urls.put(version.getUserId(), "/nhan-vien/" + version.getUserId() + "/anh?v="
                        + version.getUpdatedAt().toEpochSecond(ZoneOffset.UTC));
            }
            cached = urls;
            cachedAt = now;
        }
        return urls;
    }

    public Optional<AnhNhanVien> find(Long userId) {
        return repository.findById(userId);
    }

    public void save(Long userId, byte[] original) {
        AnhNhanVien image = new AnhNhanVien();
        image.setUserId(userId);
        image.setData(AnhMatHangService.normalize(original));
        image.setUpdatedAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        repository.save(image);
        cached = null;
    }

    public void delete(Long userId) {
        repository.findById(userId).ifPresent(repository::delete);
        cached = null;
    }
}

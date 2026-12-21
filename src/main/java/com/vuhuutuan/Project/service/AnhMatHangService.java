package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AnhMatHang;
import com.vuhuutuan.Project.repository.AnhMatHangRepository;
import org.springframework.stereotype.Service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

/** Ảnh mặt hàng: luôn đọc và vẽ lại thành JPEG nhỏ (tối đa 480 px) nên mỗi ảnh chỉ vài chục KB. */
@Service
public class AnhMatHangService {
    private static final int MAX_SIDE = 480;
    private static final long MAX_PIXELS = 50_000_000;

    private final AnhMatHangRepository repository;

    public AnhMatHangService(AnhMatHangRepository repository) {
        this.repository = repository;
    }

    /** Đường dẫn ảnh theo mã mặt hàng; mặt hàng không có ảnh thì không có trong danh sách. */
    public Map<Long, String> urls() {
        Map<Long, String> urls = new HashMap<>();
        for (AnhMatHangRepository.Version version : repository.findVersions()) {
            urls.put(version.getProductId(), "/mat-hang/" + version.getProductId() + "/anh?v="
                    + version.getUpdatedAt().toEpochSecond(ZoneOffset.UTC));
        }
        return urls;
    }

    public Optional<AnhMatHang> find(Long productId) {
        return repository.findById(productId);
    }

    public void save(Long productId, byte[] jpeg) {
        AnhMatHang image = new AnhMatHang();
        image.setProductId(productId);
        image.setData(jpeg);
        image.setUpdatedAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        repository.save(image);
    }

    public void delete(Long productId) {
        repository.findById(productId).ifPresent(repository::delete);
    }

    /** Kiểm tra đúng là ảnh, thu nhỏ và chuyển sang JPEG. */
    public static byte[] normalize(byte[] original) {
        BufferedImage source = read(original);
        double scale = Math.min(1, (double) MAX_SIDE / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();

        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.85f);
            writer.write(null, new IIOImage(target, null, null), param);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Không lưu được ảnh này. Hãy chọn ảnh khác.");
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static BufferedImage read(byte[] original) {
        BufferedImage source = null;
        boolean tooLarge = false;
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (readers.hasNext()) {
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    // Xem kích thước trước khi giải nén để ảnh khổng lồ không làm hết bộ nhớ.
                    tooLarge = (long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS;
                    if (!tooLarge) {
                        source = reader.read(0);
                    }
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | RuntimeException exception) {
            source = null;
        }
        if (tooLarge) {
            throw new IllegalArgumentException("Ảnh quá lớn. Hãy chọn ảnh nhỏ hơn.");
        }
        if (source == null) {
            throw new IllegalArgumentException("Không đọc được ảnh. Hãy chọn ảnh JPG hoặc PNG.");
        }
        return source;
    }
}

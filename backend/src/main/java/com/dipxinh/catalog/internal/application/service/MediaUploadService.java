package com.dipxinh.catalog.internal.application.service;

import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.shared.exception.BusinessRuleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;

@Service
public class MediaUploadService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5MB
    private static final Map<String, String> ALLOWED_CONTENT_TYPES = Map.of(
        "image/jpeg", ".jpg",
        "image/png", ".png",
        "image/webp", ".webp"
    );

    public record UploadedMedia(String url, String contentType, long size) {}

    private final TenantGuard tenantGuard;
    private final Path uploadRoot;

    public MediaUploadService(
        TenantGuard tenantGuard,
        @Value("${app.media.upload-dir:uploads}") String uploadDir
    ) {
        this.tenantGuard = tenantGuard;
        this.uploadRoot = Path.of(uploadDir).toAbsolutePath().normalize();
    }

    public UploadedMedia uploadImage(UUID shopId, UUID actorUserId, MultipartFile file) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException("EMPTY_FILE", "Vui lòng chọn tệp ảnh để tải lên");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BusinessRuleException("FILE_TOO_LARGE", "Kích thước ảnh tối đa là 5MB");
        }

        String contentType = file.getContentType();
        String extension = contentType != null ? ALLOWED_CONTENT_TYPES.get(contentType.toLowerCase()) : null;
        if (extension == null) {
            throw new BusinessRuleException("UNSUPPORTED_MEDIA_TYPE", "Chỉ hỗ trợ ảnh định dạng JPEG, PNG hoặc WebP");
        }

        String filename = UUID.randomUUID() + extension;
        Path shopDir = uploadRoot.resolve(shopId.toString()).normalize();
        if (!shopDir.startsWith(uploadRoot)) {
            throw new BusinessRuleException("INVALID_UPLOAD_PATH", "Đường dẫn lưu trữ không hợp lệ");
        }

        try {
            byte[] headerBytes = new byte[12];
            int readLen;
            try (InputStream probe = file.getInputStream()) {
                readLen = probe.read(headerBytes);
            }
            if (!matchesMagicBytes(contentType.toLowerCase(), headerBytes, readLen)) {
                throw new BusinessRuleException("INVALID_IMAGE_CONTENT", "Nội dung tệp không khớp định dạng ảnh JPEG, PNG hoặc WebP");
            }
            Files.createDirectories(shopDir);
            Path target = shopDir.resolve(filename).normalize();
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Không thể lưu tệp ảnh tải lên", ex);
        }

        String publicUrl = "/uploads/" + shopId + "/" + filename;
        return new UploadedMedia(publicUrl, contentType, file.getSize());
    }

    private static boolean matchesMagicBytes(String contentType, byte[] bytes, int len) {
        if ("image/jpeg".equals(contentType)) {
            return len >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF;
        }
        if ("image/png".equals(contentType)) {
            return len >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A;
        }
        if ("image/webp".equals(contentType)) {
            return len >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
        }
        return false;
    }
}

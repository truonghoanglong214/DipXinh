package com.dipxinh.support.internal.infrastructure.storage;

import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.support.internal.application.dto.AiClientDtos.InlineImage;
import com.dipxinh.support.internal.application.dto.AiClientDtos.UploadedSupportMedia;
import com.dipxinh.support.internal.application.port.out.SupportMediaStoragePort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Component
public class LocalSupportMediaStorageAdapter implements SupportMediaStoragePort {

    private static final Map<String, String> ALLOWED_CONTENT_TYPES = Map.of(
        "image/jpeg", ".jpg",
        "image/png", ".png",
        "image/webp", ".webp"
    );

    private final Path uploadRoot;

    public LocalSupportMediaStorageAdapter(@Value("${app.media.upload-dir:uploads}") String uploadDir) {
        this.uploadRoot = Path.of(uploadDir).toAbsolutePath().normalize();
    }

    @Override
    public UploadedSupportMedia storeSupportImage(UUID shopId, String contentType, byte[] bytes, long maxBytes) {
        if (bytes == null || bytes.length == 0) {
            throw new BusinessRuleException("EMPTY_FILE", "Vui lòng chọn tệp ảnh để tải lên");
        }
        if (bytes.length > maxBytes) {
            throw new BusinessRuleException("FILE_TOO_LARGE", "Kích thước ảnh vượt quá giới hạn cho phép");
        }
        String normType = contentType != null ? contentType.toLowerCase() : "";
        String extension = ALLOWED_CONTENT_TYPES.get(normType);
        if (extension == null) {
            throw new BusinessRuleException("UNSUPPORTED_MEDIA_TYPE", "Chỉ hỗ trợ ảnh định dạng JPEG, PNG hoặc WebP");
        }
        if (!matchesMagicBytes(normType, bytes)) {
            throw new BusinessRuleException("INVALID_IMAGE_CONTENT", "Nội dung tệp không khớp định dạng ảnh JPEG, PNG hoặc WebP");
        }

        Path supportDir = uploadRoot.resolve("support").resolve(shopId.toString()).normalize();
        if (!supportDir.startsWith(uploadRoot)) {
            throw new BusinessRuleException("INVALID_UPLOAD_PATH", "Đường dẫn lưu trữ không hợp lệ");
        }
        String filename = UUID.randomUUID() + extension;
        Path target = supportDir.resolve(filename).normalize();
        try {
            Files.createDirectories(supportDir);
            Files.write(target, bytes);
        } catch (IOException ex) {
            throw new IllegalStateException("Không thể lưu tệp ảnh đính kèm", ex);
        }
        return new UploadedSupportMedia("/uploads/support/" + shopId + "/" + filename, normType, bytes.length);
    }

    @Override
    public Optional<InlineImage> readInlineImageIfSafe(String publicUrl, long maxBytes) {
        if (publicUrl == null || !publicUrl.startsWith("/uploads/")) {
            return Optional.empty();
        }
        String relative = publicUrl.substring("/uploads/".length());
        Path candidate = uploadRoot.resolve(relative).normalize();
        if (!candidate.startsWith(uploadRoot) || !Files.isRegularFile(candidate)) {
            return Optional.empty();
        }
        try {
            long size = Files.size(candidate);
            if (size <= 0 || size > maxBytes) {
                return Optional.empty();
            }
            byte[] data = Files.readAllBytes(candidate);
            String lower = candidate.getFileName().toString().toLowerCase();
            String mime = lower.endsWith(".png") ? "image/png" : lower.endsWith(".webp") ? "image/webp" : "image/jpeg";
            return Optional.of(new InlineImage(mime, Base64.getEncoder().encodeToString(data)));
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    private static boolean matchesMagicBytes(String contentType, byte[] bytes) {
        if ("image/jpeg".equals(contentType)) {
            return bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF;
        }
        if ("image/png".equals(contentType)) {
            return bytes.length >= 8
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
            return bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
        }
        return false;
    }
}

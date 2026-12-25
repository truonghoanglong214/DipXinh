package com.dipxinh.catalog.internal.infrastructure.storage;

import com.dipxinh.catalog.internal.application.port.out.MediaStoragePort;
import com.dipxinh.shared.exception.BusinessRuleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Component
public class LocalMediaStorageAdapter implements MediaStoragePort {

    private final Path uploadRoot;

    public LocalMediaStorageAdapter(@Value("${app.media.upload-dir:uploads}") String uploadDir) {
        this.uploadRoot = Path.of(uploadDir).toAbsolutePath().normalize();
    }

    @Override
    public String storeImage(UUID shopId, String filename, InputStream content) {
        Path shopDir = uploadRoot.resolve(shopId.toString()).normalize();
        if (!shopDir.startsWith(uploadRoot)) {
            throw new BusinessRuleException("INVALID_UPLOAD_PATH", "Đường dẫn lưu trữ không hợp lệ");
        }
        Path target = shopDir.resolve(filename).normalize();
        if (!target.startsWith(shopDir)) {
            throw new BusinessRuleException("INVALID_UPLOAD_PATH", "Tên tệp không hợp lệ");
        }
        try {
            Files.createDirectories(shopDir);
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new IllegalStateException("Không thể lưu tệp ảnh tải lên", ex);
        }
        return "/uploads/" + shopId + "/" + filename;
    }
}

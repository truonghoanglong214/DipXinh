package com.dipxinh.support.internal.application.port.out;

import com.dipxinh.support.internal.application.dto.AiClientDtos.InlineImage;
import com.dipxinh.support.internal.application.dto.AiClientDtos.UploadedSupportMedia;

import java.util.Optional;
import java.util.UUID;

public interface SupportMediaStoragePort {
    UploadedSupportMedia storeSupportImage(UUID shopId, String contentType, byte[] bytes, long maxBytes);

    /**
     * Safely reads an uploaded image under /uploads/... if path stays strictly inside uploadRoot
     * and file size does not exceed maxBytes.
     */
    Optional<InlineImage> readInlineImageIfSafe(String publicUrl, long maxBytes);
}

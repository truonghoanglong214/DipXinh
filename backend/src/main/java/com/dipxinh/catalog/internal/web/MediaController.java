package com.dipxinh.catalog.internal.web;

import com.dipxinh.catalog.internal.application.service.MediaUploadService;
import com.dipxinh.catalog.internal.web.dto.MediaUploadResponse;
import com.dipxinh.identity.api.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/media")
public class MediaController {

    private final MediaUploadService mediaUploadService;

    public MediaController(MediaUploadService mediaUploadService) {
        this.mediaUploadService = mediaUploadService;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MediaUploadResponse> upload(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestPart("file") MultipartFile file
    ) {
        var uploaded = mediaUploadService.uploadImage(shopId, principal.userId(), file);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(new MediaUploadResponse(uploaded.url(), uploaded.contentType(), uploaded.size()));
    }
}

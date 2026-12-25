package com.dipxinh.catalog.internal.application.port.out;

import java.io.InputStream;
import java.util.UUID;

/**
 * Outbound storage abstraction for catalog media uploads.
 * Current implementation persists to local disk; swap in an S3/MinIO/R2 adapter for multi-replica scale-out.
 */
public interface MediaStoragePort {

    String storeImage(UUID shopId, String filename, InputStream content);
}

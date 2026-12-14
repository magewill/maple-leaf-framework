package cn.maple.core.framework.service;

import cn.maple.core.framework.controller.GXBase64DecodedMultipartFile;
import org.springframework.web.multipart.MultipartFile;

public interface GXFileUploadService {
    String upload(String relativePath, MultipartFile file);

    String upload(String relativePath, GXBase64DecodedMultipartFile file);

    /**
     * Returns the absolute path of the configured storage root.
     *
     * <p>The value is derived from configuration only, so it is stable across requests and
     * never reflects the directory used by a previous upload.</p>
     *
     * @return absolute storage root path
     */
    String getStoragePath();

    /**
     * Deletes a stored file.
     *
     * <p>{@code filename} is resolved against the storage root; a sub directory uploaded with
     * a relative path must be part of the name (for example {@code "docs/2026-report.pdf"}).
     * Names containing {@code ..}, a drive separator, or a leading separator are rejected.</p>
     *
     * @param filename path relative to the storage root
     * @return {@code true} when the file is deleted or did not exist
     */
    boolean deleteFile(String filename);
}

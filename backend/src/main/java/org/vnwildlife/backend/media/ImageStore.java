package org.vnwildlife.backend.media;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;

import java.io.IOException;

public interface ImageStore {
    // Chỉ nhận byte ảnh đã qua kiểm tra và chuẩn hóa.
    void write(String key, byte[] bytes) throws IOException;

    StoredImage read(String key);

    void delete(String key);

    record StoredImage(Resource content, MediaType contentType) {}
}

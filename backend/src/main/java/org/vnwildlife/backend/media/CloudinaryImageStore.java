package org.vnwildlife.backend.media;

import com.cloudinary.Cloudinary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.FileAlreadyExistsException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

final class CloudinaryImageStore implements ImageStore {
    private static final Logger LOG = LoggerFactory.getLogger(CloudinaryImageStore.class);
    private static final Pattern KEY = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png)");
    private static final String DELIVERY_TYPE = "authenticated";
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 15_000;
    private static final int MAX_BYTES = (int) LocalImageStorage.MAX_BYTES;

    private final Cloudinary cloudinary;
    private final String prefix;

    CloudinaryImageStore(Cloudinary cloudinary, String prefix) {
        if (!prefix.matches("(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("CLOUDINARY_IMAGE_PREFIX không hợp lệ");
        }
        this.cloudinary = cloudinary;
        this.prefix = prefix;
    }

    @Override
    public void write(String key, byte[] bytes) throws IOException {
        String id = publicId(key);
        var options = uploadOptions();
        options.put("public_id", id);
        options.put("overwrite", false);
        Map<?, ?> result;
        try {
            result = cloudinary.uploader().upload(bytes, options);
        } catch (IOException | RuntimeException exception) {
            // Lỗi SDK có thể chứa URL đã ký. Chỉ ghi key và loại lỗi.
            LOG.warn("Upload Cloudinary chưa được xác nhận cho {} ({})", id, exception.getClass().getSimpleName());
            throw new IOException("Không thể lưu ảnh lên Cloudinary");
        }
        if (Boolean.TRUE.equals(result.get("existing"))) {
            throw new FileAlreadyExistsException(key);
        }
        if (!id.equals(result.get("public_id")) || !DELIVERY_TYPE.equals(result.get("type"))
                || !format(key).equals(result.get("format"))) {
            LOG.warn("Cloudinary trả kết quả upload không khớp cho {}", id);
            throw new IOException("Kết quả upload Cloudinary không hợp lệ");
        }
    }

    @Override
    public StoredImage read(String key) {
        String id = publicId(key);
        String format = format(key);
        MediaType expected = format.equals("png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        HttpURLConnection connection = null;
        try {
            String url = cloudinary.privateDownload(id, format, Map.of(
                    "resource_type", "image", "type", DELIVERY_TYPE,
                    "expires_at", Instant.now().plusSeconds(120).getEpochSecond()));
            connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
            // Giữ URL tải riêng tư trong backend, không chuyển hướng trình duyệt tới Cloudinary.
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            int status = connection.getResponseCode();
            if (status == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
            }
            if (status != 200 || connection.getContentType() == null
                    || !expected.equalsTypeAndSubtype(MediaType.parseMediaType(connection.getContentType()))) {
                LOG.warn("Cloudinary trả phản hồi tải ảnh không hợp lệ cho {} (HTTP {})", id, status);
                throw unavailable();
            }
            try (var input = connection.getInputStream()) {
                byte[] bytes = input.readNBytes(MAX_BYTES + 1);
                if (bytes.length == 0 || bytes.length > MAX_BYTES) throw unavailable();
                return new StoredImage(new ByteArrayResource(bytes), expected);
            }
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            LOG.warn("Không đọc được ảnh Cloudinary {} ({})", id, exception.getClass().getSimpleName());
            throw unavailable();
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    @Override
    public void delete(String key) {
        if (key == null) return;
        String id = publicId(key);
        try {
            Map<?, ?> response = cloudinary.uploader().destroy(id, uploadOptions());
            Object result = response.get("result");
            if (!"ok".equals(result) && !"not found".equals(result)) {
                LOG.warn("Cloudinary chưa xác nhận dọn ảnh {}", id);
            }
        } catch (IOException | RuntimeException exception) {
            // Callback có thể chạy sau commit. Ghi lại key để đối chiếu khi dọn thất bại.
            LOG.warn("Chưa dọn được ảnh Cloudinary {} ({})", id, exception.getClass().getSimpleName());
        }
    }

    private static Map<String, Object> uploadOptions() {
        return new HashMap<>(Map.of("resource_type", "image", "type", DELIVERY_TYPE));
    }

    private String publicId(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
        }
        return prefix + "/" + key.substring(0, key.lastIndexOf('.'));
    }

    private static String format(String key) {
        return key.substring(key.lastIndexOf('.') + 1);
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể tải ảnh từ kho lưu trữ");
    }
}

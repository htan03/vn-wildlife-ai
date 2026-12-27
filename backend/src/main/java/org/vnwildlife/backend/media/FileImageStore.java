package org.vnwildlife.backend.media;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.regex.Pattern;

public final class FileImageStore implements ImageStore {
    private static final Logger LOG = LoggerFactory.getLogger(FileImageStore.class);
    private static final Pattern KEY = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png)");
    private final Path directory;

    public FileImageStore(String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    @Override
    public void write(String key, byte[] bytes) throws IOException {
        Path path = resolve(key);
        Files.createDirectories(directory);
        // Chỉ dọn file do lần ghi này tạo, tránh xóa ảnh có sẵn nếu key trùng.
        var stream = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        try (stream) {
            stream.write(bytes);
        } catch (IOException exception) {
            delete(key);
            throw exception;
        }
    }

    @Override
    public StoredImage read(String key) {
        Path path = resolve(key);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
        }
        // Key mang phần mở rộng do bộ mã hóa ảnh tạo ra.
        MediaType type = key.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return new StoredImage(new FileSystemResource(path), type);
    }

    @Override
    public void delete(String key) {
        if (key == null) return;
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException exception) {
            LOG.warn("Chưa dọn được file ảnh {}", key, exception);
        }
    }

    private Path resolve(String key) {
        if (key == null || !KEY.matcher(key).matches()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
        Path path = directory.resolve(key).normalize();
        if (!directory.equals(path.getParent())) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
        return path;
    }
}

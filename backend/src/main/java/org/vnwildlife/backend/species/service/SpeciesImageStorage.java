package org.vnwildlife.backend.species.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.vnwildlife.backend.media.ImageStore;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.media.ImageStore.StoredImage;

import javax.imageio.ImageIO;
import java.io.*;
import java.nio.file.FileAlreadyExistsException;
import java.util.Locale;
import java.util.UUID;

@Component
public class SpeciesImageStorage {
    public static final long MAX_BYTES = 5L * 1024 * 1024;
    private final ImageStore imageStore;

    public SpeciesImageStorage(@Qualifier("speciesCoverStore") ImageStore imageStore) {
        this.imageStore = imageStore;
    }

    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) throw invalidImage("Vui lòng chọn ảnh JPG hoặc PNG");
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Ảnh không được vượt quá 5 MB");
        }
        try (InputStream input = file.getInputStream()) {
            byte[] bytes = input.readNBytes((int) MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Ảnh không được vượt quá 5 MB");
            }
            // Đọc định dạng thật và giải mã ảnh; tên file/MIME do client gửi không quyết định định dạng.
            try (var stream = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(stream);
                if (!readers.hasNext()) throw invalidImage("Nội dung file không phải ảnh JPG hoặc PNG hợp lệ");
                var reader = readers.next();
                try {
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    if (!format.equals("jpeg") && !format.equals("png")) {
                        throw invalidImage("Chỉ chấp nhận JPG hoặc PNG");
                    }
                    reader.setInput(stream, true, true);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    // File nén nhỏ vẫn có thể giải mã thành ảnh rất lớn,giới hạn cả số điểm ảnh.
                    if (width < 1 || height < 1 || width > 10000 || height > 10000
                            || (long) width * height > 20000000) {
                        throw invalidImage("Ảnh tối đa 20 triệu điểm ảnh, mỗi chiều không quá 10.000");
                    }
                    var decoded = reader.read(0);
                    if (decoded == null) throw invalidImage("Không đọc được nội dung ảnh");
                    // Mã hóa lại để loại metadata và dữ liệu thừa; không lưu nguyên file upload.
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    if (!ImageIO.write(decoded, format, output)) throw invalidImage("Không xử lý được ảnh");
                    if (output.size() > MAX_BYTES) {
                        throw invalidImage("Ảnh sau xử lý vượt quá 5 MB; vui lòng giảm kích thước");
                    }
                    String key = UUID.randomUUID() + (format.equals("jpeg") ? ".jpg" : ".png");
                    try {
                        imageStore.write(key, output.toByteArray());
                    } catch (FileAlreadyExistsException exception) {
                        // Không xóa file đã có nếu tên sinh ngẫu nhiên gặp xung đột.
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Tên ảnh bị trùng; vui lòng tải lại ảnh");
                    }
                    return key;
                } finally {
                    reader.dispose();
                }
            }
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (javax.imageio.IIOException exception) {
            throw invalidImage("Nội dung ảnh bị hỏng hoặc không hợp lệ");
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc hoặc lưu ảnh");
        }
    }

    public StoredImage load(String key) {
        return imageStore.read(key);
    }

    public String url(String key) {
        return key == null ? null : "/media/species/" + key;
    }

    public void delete(String key) {
        imageStore.delete(key);
    }

    private ResponseStatusException invalidImage(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}

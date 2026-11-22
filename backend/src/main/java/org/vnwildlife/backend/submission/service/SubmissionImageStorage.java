package org.vnwildlife.backend.submission.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;

@Component
public class SubmissionImageStorage {
    public static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Pattern KEY = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png)");
    private final Path directory;

    public SubmissionImageStorage(@Value("${app.submissions.image-directory:D:/Projects/vn-wildlife-ai/uploads/submissions}") String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    public record PreparedImage(byte[] displayBytes, String extension, String originalSha256) {}

    public PreparedImage prepare(MultipartFile file) {
        if (file == null || file.isEmpty()) throw invalid("Thiếu ảnh đóng góp");
        if (file.getSize() > MAX_BYTES) throw tooLarge();
        try (InputStream input = file.getInputStream()) {
            byte[] original = input.readNBytes((int) MAX_BYTES + 1);
            if (original.length > MAX_BYTES) throw tooLarge();
            try (var stream = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(original))) {
                var readers = ImageIO.getImageReaders(stream);
                if (!readers.hasNext()) throw invalid("Chỉ nhận nội dung ảnh JPEG hoặc PNG hợp lệ");
                var reader = readers.next();
                try {
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    if (!format.equals("jpeg") && !format.equals("png")) throw invalid("Chỉ nhận ảnh JPEG hoặc PNG");
                    reader.setInput(stream, true, true);
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    // Kiểm tra header trước khi giải mã để tránh ảnh nén nhỏ nhưng chiếm bộ nhớ quá lớn.
                    if (width < 1 || height < 1 || width > 10000 || height > 10000 || (long) width * height > 20000000) {
                        throw invalid("Ảnh tối đa 20 triệu điểm ảnh, mỗi chiều không quá 10.000 pixel");
                    }
                    int orientation = readOrientation(original, format);
                    BufferedImage decoded = reader.read(0);
                    if (decoded == null) throw invalid("Không đọc được ảnh");
                    BufferedImage display = orient(decoded, orientation, format.equals("png"));
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    if (!ImageIO.write(display, format, output)) throw invalid("Không mã hóa được ảnh");
                    if (output.size() > MAX_BYTES) throw tooLarge();
                    return new PreparedImage(output.toByteArray(), format.equals("jpeg") ? ".jpg" : ".png", sha256(original));
                } finally { reader.dispose(); }
            }
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException exception) {
            throw invalid("Nội dung ảnh hoặc metadata ảnh không hợp lệ");
        }
    }

    public String store(PreparedImage image) {
        String key = UUID.randomUUID() + image.extension();
        Path target = resolve(key);
        try {
            Files.createDirectories(directory);
            Files.write(target, image.displayBytes(), StandardOpenOption.CREATE_NEW);
            return key;
        } catch (FileAlreadyExistsException exception) {
            // Không xóa hay ghi đè file của lần xử lý khác nếu UUID trùng.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tên file bị trùng, vui lòng gửi lại");
        } catch (IOException exception) {
            delete(key);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không lưu được ảnh đóng góp");
        }
    }

    public Resource load(String key) {
        Path path = resolve(key);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
        }
        return new FileSystemResource(path);
    }

    public void delete(String key) {
        try { Files.deleteIfExists(resolve(key)); }
        catch (IOException exception) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("Chưa dọn được file ảnh đóng góp không còn sử dụng");
        }
    }

    private Path resolve(String key) {
        if (key == null || !KEY.matcher(key).matches()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
        Path path = directory.resolve(key).normalize();
        if (!directory.equals(path.getParent())) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
        return path;
    }

    public static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException exception) { throw new IllegalStateException("SHA-256 unavailable", exception); }
    }

    private BufferedImage orient(BufferedImage source, int orientation, boolean alpha) {
        int width = source.getWidth(), height = source.getHeight();
        boolean swap = orientation >= 5;
        BufferedImage result = new BufferedImage(swap ? height : width, swap ? width : height,
                alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        // Tám giá trị Orientation theo EXIF/TIFF: gồm cả lật gương, không chỉ xoay 90 độ.
        AffineTransform transform = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, height, width);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);
            default -> new AffineTransform();
        };
        Graphics2D graphics = result.createGraphics();
        try { graphics.drawImage(source, transform, null); }
        finally { graphics.dispose(); }
        return result;
    }

    private int readOrientation(byte[] bytes, String format) {
        // Chỉ đọc IFD0/Orientation; không cần thư viện ngoài để đọc toàn bộ EXIF hoặc GPS.
        if (format.equals("jpeg")) {
            int offset = 2;
            while (offset + 4 <= bytes.length) {
                if ((bytes[offset++] & 255) != 255) throw invalid("Cấu trúc JPEG không hợp lệ");
                while (offset < bytes.length && (bytes[offset] & 255) == 255) offset++;
                if (offset >= bytes.length) break;
                int marker = bytes[offset++] & 255;
                if (marker == 0xda || marker == 0xd9) break;
                if (marker == 0x01 || marker >= 0xd0 && marker <= 0xd7) continue;
                if (offset + 2 > bytes.length) throw invalid("Cấu trúc JPEG không hợp lệ");
                int length = ((bytes[offset] & 255) << 8) | (bytes[offset + 1] & 255);
                if (length < 2 || offset + length > bytes.length) throw invalid("Cấu trúc JPEG không hợp lệ");
                if (marker == 0xe1 && length >= 8 && bytes[offset + 2] == 'E' && bytes[offset + 3] == 'x'
                        && bytes[offset + 4] == 'i' && bytes[offset + 5] == 'f' && bytes[offset + 6] == 0 && bytes[offset + 7] == 0) {
                    return tiffOrientation(bytes, offset + 8, length - 8);
                }
                offset += length;
            }
        } else {
            int offset = 8;
            while (offset + 12 <= bytes.length) {
                int length = ByteBuffer.wrap(bytes, offset, 4).getInt();
                if (length < 0 || (long) offset + length + 12 > bytes.length) throw invalid("Cấu trúc PNG không hợp lệ");
                if (bytes[offset + 4] == 'e' && bytes[offset + 5] == 'X' && bytes[offset + 6] == 'I' && bytes[offset + 7] == 'f') {
                    return tiffOrientation(bytes, offset + 8, length);
                }
                offset += length + 12;
            }
        }
        return 1;
    }

    private int tiffOrientation(byte[] bytes, int offset, int length) {
        if (length < 8) throw invalid("EXIF không hợp lệ");
        ByteBuffer tiff = ByteBuffer.wrap(bytes, offset, length).slice();
        if (tiff.get(0) == 'I' && tiff.get(1) == 'I') tiff.order(ByteOrder.LITTLE_ENDIAN);
        else if (tiff.get(0) == 'M' && tiff.get(1) == 'M') tiff.order(ByteOrder.BIG_ENDIAN);
        else throw invalid("EXIF không hợp lệ");
        if (Short.toUnsignedInt(tiff.getShort(2)) != 42) throw invalid("EXIF không hợp lệ");
        long ifd = Integer.toUnsignedLong(tiff.getInt(4));
        if (ifd > length - 2) throw invalid("EXIF không hợp lệ");
        int count = Short.toUnsignedInt(tiff.getShort((int) ifd));
        if (ifd + 2 + 12L * count > length) throw invalid("EXIF không hợp lệ");
        for (int index = 0; index < count; index++) {
            int entry = (int) ifd + 2 + index * 12;
            if (Short.toUnsignedInt(tiff.getShort(entry)) == 0x0112) {
                if (tiff.getShort(entry + 2) != 3 || tiff.getInt(entry + 4) != 1) throw invalid("EXIF Orientation không hợp lệ");
                int orientation = Short.toUnsignedInt(tiff.getShort(entry + 8));
                if (orientation < 1 || orientation > 8) throw invalid("EXIF Orientation không hợp lệ");
                return orientation;
            }
        }
        return 1;
    }

    private ResponseStatusException invalid(String detail) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, detail); }
    private ResponseStatusException tooLarge() { return new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Ảnh tối đa 5 MB, kể cả sau xử lý metadata"); }
}

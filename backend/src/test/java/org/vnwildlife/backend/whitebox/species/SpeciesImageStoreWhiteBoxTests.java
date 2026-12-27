package org.vnwildlife.backend.whitebox.species;

import org.vnwildlife.backend.media.FileImageStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.species.service.SpeciesImageStorage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;
import static org.vnwildlife.backend.whitebox.media.FakeImages.*;

// Đường cơ sở của SpeciesImageStorage.store (WB-22): kiểm tra và lưu ảnh bìa loài.
class SpeciesImageStoreWhiteBoxTests {
    @TempDir
    Path directory;
    private SpeciesImageStorage storage;

    @BeforeEach
    void setUp() {
        storage = new SpeciesImageStorage(new FileImageStore(directory.toString()));
    }

    @Test
    void path1_jpeg_savesFile() throws Exception {
        // WB-22-01: ảnh JPEG hợp lệ, đi hết hàm.
        String key = storage.store(file(realImage("jpeg")));
        assertTrue(key.endsWith(".jpg"));
        assertEquals(List.of(key), savedFiles());
    }

    @Test
    void path2_png_savesFile() throws Exception {
        // WB-22-02: không phải JPEG nhưng là PNG.
        String key = storage.store(file(realImage("png")));
        assertTrue(key.endsWith(".png"));
        assertEquals(List.of(key), savedFiles());
    }

    @Test
    void path3_nullFile_badRequest() {
        // WB-22-03: không gửi file.
        assertError(400, "Vui lòng chọn ảnh JPG hoặc PNG", null);
    }

    @Test
    void path4_emptyFile_badRequest() {
        // WB-22-04: file 0 byte.
        assertError(400, "Vui lòng chọn ảnh JPG hoặc PNG", file(new byte[0]));
    }

    @Test
    void path5_sizeOver5Mb_tooLarge() {
        // WB-22-05: dung lượng khai báo là 5 MB cộng 1 byte.
        assertError(413, "Ảnh không được vượt quá 5 MB", file(new byte[MAX_BYTES + 1]));
    }

    @Test
    void path6_realBytesOver5Mb_tooLarge() {
        // WB-22-06: khai báo 100 byte nhưng nội dung đọc được vượt 5 MB.
        assertError(413, "Ảnh không được vượt quá 5 MB", fileWithWrongSize());
    }

    @Test
    void path7_notImage_badRequest() {
        // WB-22-07: nội dung không phải ảnh, không có bộ đọc nào nhận.
        assertError(400, "Nội dung file không phải ảnh JPG hoặc PNG hợp lệ", file(new byte[]{1, 2, 3}));
    }

    @Test
    void path8_gif_badRequest() throws Exception {
        // WB-22-08: là ảnh thật nhưng không phải JPEG hay PNG.
        assertError(400, "Chỉ chấp nhận JPG hoặc PNG", file(realImage("gif")));
    }

    @Test
    void path9_widthZero_badRequest() throws Exception {
        // WB-22-09: chiều rộng nhỏ hơn 1.
        assertSizeRejected(0, 4);
    }

    @Test
    void path10_heightZero_badRequest() throws Exception {
        // WB-22-10: chiều cao nhỏ hơn 1.
        assertSizeRejected(8, 0);
    }

    @Test
    void path11_widthOver10000_badRequest() throws Exception {
        // WB-22-11: rộng 10.001, tổng điểm ảnh vẫn nhỏ.
        assertSizeRejected(10001, 1);
    }

    @Test
    void path12_heightOver10000_badRequest() throws Exception {
        // WB-22-12: cao 10.001, tổng điểm ảnh vẫn nhỏ.
        assertSizeRejected(1, 10001);
    }

    @Test
    void path13_over20MillionPixels_badRequest() throws Exception {
        // WB-22-13: mỗi chiều hợp lệ nhưng 5000 x 4001 vượt 20 triệu điểm ảnh.
        assertSizeRejected(5000, 4001);
    }

    @Test
    void path14_cannotDecode_badRequest() throws Exception {
        // WB-22-14: bộ đọc không trả về ảnh.
        try (var imageIO = mockStatic(ImageIO.class)) {
            useReader(imageIO, 8, 4, null);
            assertError(400, "Không đọc được nội dung ảnh", file(new byte[]{1}));
        }
    }

    @Test
    void path15_cannotEncode_badRequest() throws Exception {
        // WB-22-15: không mã hóa lại được ảnh.
        try (var imageIO = mockStatic(ImageIO.class)) {
            useReader(imageIO, 8, 4, smallImage());
            useWriter(imageIO, 0, false);
            assertError(400, "Không xử lý được ảnh", file(new byte[]{1}));
        }
    }

    @Test
    void path16_outputOver5Mb_badRequest() throws Exception {
        // WB-22-16: ảnh gửi lên nhỏ nhưng sau khi mã hóa lại vượt 5 MB.
        try (var imageIO = mockStatic(ImageIO.class)) {
            useReader(imageIO, 8, 4, smallImage());
            useWriter(imageIO, MAX_BYTES + 1, true);
            assertError(400, "Ảnh sau xử lý vượt quá 5 MB; vui lòng giảm kích thước", file(new byte[]{1}));
        }
    }

    @Test
    void path17_brokenImage_badRequest() throws Exception {
        // WB-22-17: ảnh PNG bị cắt mất nửa sau, bộ đọc ném IIOException.
        byte[] png = realImage("png");
        assertError(400, "Nội dung ảnh bị hỏng hoặc không hợp lệ", file(Arrays.copyOf(png, png.length / 2)));
    }

    @Test
    void path18_unreadableFile_serverError() {
        // WB-22-18: lỗi khi đọc file, không phải do nội dung ảnh.
        assertError(500, "Không thể đọc hoặc lưu ảnh", unreadableFile());
    }

    @Test
    void path19_nameExists_conflict() throws Exception {
        // WB-22-19: tên sinh ra trùng file đã có -> báo lỗi và không được xóa file cũ.
        assertWriteError(new FileAlreadyExistsException("trùng"), 409, "Tên ảnh bị trùng; vui lòng tải lại ảnh");
        assertEquals(1, savedFiles().size());
    }

    @Test
    void path20_cannotWrite_serverErrorAndCleansUp() throws Exception {
        // WB-22-20: ghi giữa chừng thì lỗi -> báo lỗi và xóa file ghi dở.
        assertWriteError(new IOException("hết chỗ"), 500, "Không thể đọc hoặc lưu ảnh");
        assertEquals(List.of(), savedFiles());
    }

    // Giả lập lỗi khi mở file trùng hoặc khi ghi sau khi đã tạo file.
    private void assertWriteError(IOException failure, int status, String message) throws Exception {
        MultipartFile image = file(realImage("png"));
        ResponseStatusException error;
        try (var files = mockStatic(Files.class, call -> {
            if (!call.getMethod().getName().equals("newOutputStream")) return call.callRealMethod();
            assertTrue(call.<Path>getArgument(0).toFile().createNewFile());
            if (failure instanceof FileAlreadyExistsException) throw failure;
            return new OutputStream() {
                @Override
                public void write(int value) throws IOException {
                    throw failure;
                }
            };
        })) {
            error = assertThrows(ResponseStatusException.class, () -> storage.store(image));
        }
        assertEquals(status, error.getStatusCode().value());
        assertEquals(message, error.getReason());
    }

    private List<String> savedFiles() {
        return Arrays.stream(directory.toFile().listFiles()).map(File::getName).toList();
    }

    private void assertSizeRejected(int width, int height) throws Exception {
        try (var imageIO = mockStatic(ImageIO.class)) {
            useReader(imageIO, width, height, smallImage());
            assertError(400, "Ảnh tối đa 20 triệu điểm ảnh, mỗi chiều không quá 10.000", file(new byte[]{1}));
        }
    }

    private void assertError(int status, String message, MultipartFile file) {
        var error = assertThrows(ResponseStatusException.class, () -> storage.store(file));
        assertEquals(status, error.getStatusCode().value());
        assertEquals(message, error.getReason());
        assertEquals(List.of(), savedFiles()); // bị từ chối thì không để lại file
    }

    private BufferedImage smallImage() {
        return new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB);
    }
}

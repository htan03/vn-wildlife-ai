package org.vnwildlife.backend.whitebox.media;

import org.vnwildlife.backend.media.FileImageStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.media.LocalImageStorage;
import org.vnwildlife.backend.submission.service.SubmissionImageStorage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;
import static org.vnwildlife.backend.whitebox.media.FakeImages.*;

// Đường cơ sở của LocalImageStorage.prepare (WB-21): kiểm tra ảnh người dùng gửi lên.
// Lớp này là abstract nên test qua lớp con SubmissionImageStorage.
class ImagePrepareWhiteBoxTests {
    @TempDir
    Path directory;
    private LocalImageStorage storage;

    @BeforeEach
    void setUp() {
        storage = new SubmissionImageStorage(new FileImageStore(directory.toString()));
    }

    @Test
    void path1_jpeg_returnsImage() throws Exception {
        // WB-21-01: ảnh JPEG hợp lệ, đi hết hàm.
        var result = storage.prepare(file(realImage("jpeg")));
        assertEquals(".jpg", result.extension());
        assertEquals(LocalImageStorage.sha256(realImage("jpeg")), result.originalSha256());
    }

    @Test
    void path2_png_returnsImage() throws Exception {
        // WB-21-02: không phải JPEG nhưng là PNG.
        var result = storage.prepare(file(realImage("png")));
        assertEquals(".png", result.extension());
        assertEquals(LocalImageStorage.sha256(realImage("png")), result.originalSha256());
    }

    @Test
    void path3_nullFile_badRequest() {
        // WB-21-03: không gửi file.
        assertError(400, "Thiếu ảnh đóng góp", null);
    }

    @Test
    void path4_emptyFile_badRequest() {
        // WB-21-04: file 0 byte.
        assertError(400, "Thiếu ảnh đóng góp", file(new byte[0]));
    }

    @Test
    void path5_sizeOver5Mb_tooLarge() {
        // WB-21-05: dung lượng khai báo là 5 MB cộng 1 byte.
        assertError(413, "Ảnh tối đa 5 MB, kể cả sau xử lý metadata", file(new byte[MAX_BYTES + 1]));
    }

    @Test
    void path6_realBytesOver5Mb_tooLarge() {
        // WB-21-06: khai báo 100 byte nhưng nội dung đọc được vượt 5 MB.
        assertError(413, "Ảnh tối đa 5 MB, kể cả sau xử lý metadata", fileWithWrongSize());
    }

    @Test
    void path7_notImage_badRequest() {
        // WB-21-07: nội dung không phải ảnh, không có bộ đọc nào nhận.
        assertError(400, "Chỉ nhận nội dung ảnh JPEG hoặc PNG hợp lệ", file(new byte[]{1, 2, 3}));
    }

    @Test
    void path8_gif_badRequest() throws Exception {
        // WB-21-08: là ảnh thật nhưng không phải JPEG hay PNG.
        assertError(400, "Chỉ nhận ảnh JPEG hoặc PNG", file(realImage("gif")));
    }

    @Test
    void path9_widthZero_badRequest() throws Exception {
        // WB-21-09: chiều rộng nhỏ hơn 1.
        assertSizeRejected(0, 4);
    }

    @Test
    void path10_heightZero_badRequest() throws Exception {
        // WB-21-10: chiều cao nhỏ hơn 1.
        assertSizeRejected(8, 0);
    }

    @Test
    void path11_widthOver10000_badRequest() throws Exception {
        // WB-21-11: rộng 10.001, tổng điểm ảnh vẫn nhỏ.
        assertSizeRejected(10001, 1);
    }

    @Test
    void path12_heightOver10000_badRequest() throws Exception {
        // WB-21-12: cao 10.001, tổng điểm ảnh vẫn nhỏ.
        assertSizeRejected(1, 10001);
    }

    @Test
    void path13_over20MillionPixels_badRequest() throws Exception {
        // WB-21-13: mỗi chiều hợp lệ nhưng 5000 x 4001 vượt 20 triệu điểm ảnh.
        assertSizeRejected(5000, 4001);
    }

    @Test
    void path14_cannotDecode_badRequest() throws Exception {
        // WB-21-14: bộ đọc không trả về ảnh.
        try (var imageIO = mockStatic(ImageIO.class)) {
            useReader(imageIO, 8, 4, null);
            assertError(400, "Không đọc được ảnh", file(new byte[]{1}));
        }
    }

    @Test
    void path15_cannotEncode_badRequest() throws Exception {
        // WB-21-15: không mã hóa lại được ảnh.
        try (var imageIO = mockStatic(ImageIO.class)) {
            useReader(imageIO, 8, 4, smallImage());
            useWriter(imageIO, 0, false);
            assertError(400, "Không mã hóa được ảnh", file(new byte[]{1}));
        }
    }

    @Test
    void path16_outputOver5Mb_tooLarge() throws Exception {
        // WB-21-16: ảnh gửi lên nhỏ nhưng sau khi mã hóa lại vượt 5 MB.
        try (var imageIO = mockStatic(ImageIO.class)) {
            useReader(imageIO, 8, 4, smallImage());
            useWriter(imageIO, MAX_BYTES + 1, true);
            assertError(413, "Ảnh tối đa 5 MB, kể cả sau xử lý metadata", file(new byte[]{1}));
        }
    }

    @Test
    void path17_unreadableFile_badRequest() {
        // WB-21-17: lỗi khi đọc file, vào nhánh catch.
        assertError(400, "Nội dung ảnh hoặc metadata ảnh không hợp lệ", unreadableFile());
    }

    private void assertSizeRejected(int width, int height) throws Exception {
        try (var imageIO = mockStatic(ImageIO.class)) {
            useReader(imageIO, width, height, smallImage());
            assertError(400, "Ảnh tối đa 20 triệu điểm ảnh, mỗi chiều không quá 10.000 pixel", file(new byte[]{1}));
        }
    }

    private void assertError(int status, String message, MultipartFile file) {
        var error = assertThrows(ResponseStatusException.class, () -> storage.prepare(file));
        assertEquals(status, error.getStatusCode().value());
        assertEquals(message, error.getReason());
    }

    private BufferedImage smallImage() {
        return new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB);
    }
}

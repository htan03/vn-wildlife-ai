package org.vnwildlife.backend.whitebox.media;

import org.mockito.MockedStatic;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Dữ liệu ảnh dùng chung cho test hộp trắng của hai hàm kiểm tra ảnh (WB-21, WB-22).
public final class FakeImages {
    public static final int MAX_BYTES = 5 * 1024 * 1024;

    private FakeImages() {}

    // Ảnh thật, nhỏ, đúng định dạng yêu cầu.
    public static byte[] realImage(String format) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB), format, output);
        return output.toByteArray();
    }

    public static MockMultipartFile file(byte[] bytes) {
        return new MockMultipartFile("image", bytes);
    }

    // File khai báo dung lượng nhỏ nhưng nội dung thật vượt 5 MB.
    public static MockMultipartFile fileWithWrongSize() {
        return new MockMultipartFile("image", new byte[MAX_BYTES + 1]) {
            @Override public long getSize() { return 100; }
        };
    }

    // File không đọc được, ví dụ ổ đĩa tạm bị lỗi.
    public static MockMultipartFile unreadableFile() {
        return new MockMultipartFile("image", new byte[]{1}) {
            @Override public InputStream getInputStream() throws IOException { throw new IOException("lỗi đọc"); }
        };
    }

    // Bộ đọc ảnh giả: báo kích thước tùy ý mà không phải tạo ảnh lớn thật.
    // Cần gọi bên trong mockStatic(ImageIO.class).
    public static void useReader(MockedStatic<ImageIO> imageIO, int width, int height, BufferedImage decoded)
            throws IOException {
        ImageReader reader = mock(ImageReader.class);
        when(reader.getFormatName()).thenReturn("png");
        when(reader.getWidth(0)).thenReturn(width);
        when(reader.getHeight(0)).thenReturn(height);
        when(reader.read(0)).thenReturn(decoded);
        imageIO.when(() -> ImageIO.getImageReaders(any())).thenReturn(List.of(reader).iterator());
    }

    // Giả lập bước mã hóa lại: ghi ra số byte cho trước rồi trả về kết quả thành công hay không.
    public static void useWriter(MockedStatic<ImageIO> imageIO, int outputBytes, boolean success) {
        imageIO.when(() -> ImageIO.write(any(), anyString(), any(OutputStream.class))).thenAnswer(call -> {
            call.<OutputStream>getArgument(2).write(new byte[outputBytes]);
            return success;
        });
    }
}

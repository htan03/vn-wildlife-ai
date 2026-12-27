package org.vnwildlife.backend.unit.submission;

import org.vnwildlife.backend.media.FileImageStore;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.submission.service.SubmissionImageStorage;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.CRC32;
import static org.junit.jupiter.api.Assertions.*;

class SubmissionImageStorageTests {
    @TempDir Path directory;

    @ParameterizedTest
    @ValueSource(ints = {1,2,3,4,5,6,7,8})
    void normalizesEveryExifOrientationAndStripsPngMetadata(int orientation) throws Exception {
        var storage = new SubmissionImageStorage(new FileImageStore(directory.toString()));
        BufferedImage source = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 3; x++) source.setRGB(x, y, 0x100000 * (x + y * 3 + 1));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(source, "png", output);
        byte[] plain = output.toByteArray();
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        original.write(plain, 0, 33);
        original.write(chunk("eXIf", tiff(orientation)));
        original.write(plain, 33, plain.length - 33);
        byte[] bytes = original.toByteArray();
        var prepared = storage.prepare(new MockMultipartFile("image", "ignored.jpg", "text/plain", bytes));
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), prepared.originalSha256());
        assertEquals(".png", prepared.extension());
        assertFalse(new String(prepared.displayBytes(), java.nio.charset.StandardCharsets.ISO_8859_1).contains("eXIf"));
        var normalized = ImageIO.read(new ByteArrayInputStream(prepared.displayBytes()));
        assertEquals(orientation >= 5 ? 2 : 3, normalized.getWidth());
        assertEquals(orientation >= 5 ? 3 : 2, normalized.getHeight());
        // So từng điểm ảnh để kiểm cả chiều xoay và lật gương, không chỉ kiểm kích thước.
        for (int y = 0; y < 2; y++) for (int x = 0; x < 3; x++) {
            int destinationX = switch (orientation) {
                case 2,3 -> 2-x; case 5,8 -> y; case 6,7 -> 1-y; default -> x;
            };
            int destinationY = switch (orientation) {
                case 3,4 -> 1-y; case 5,6 -> x; case 7,8 -> 2-x; default -> y;
            };
            assertEquals(source.getRGB(x,y), normalized.getRGB(destinationX,destinationY));
        }
        try (var files = Files.list(directory)) { assertEquals(0, files.count()); }
    }

    @Test
    void stripsJpegExifAndRetainsOriginalHashWhileRotating() throws Exception {
        var storage = new SubmissionImageStorage(new FileImageStore(directory.toString()));
        ByteArrayOutputStream base = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(12, 6, BufferedImage.TYPE_INT_RGB), "jpeg", base);
        ByteArrayOutputStream exif = new ByteArrayOutputStream();
        exif.write(new byte[]{'E','x','i','f',0,0});
        exif.write(tiff(6));
        exif.write("GPS_PRIVATE_METADATA".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        original.write(base.toByteArray(), 0, 2);
        original.write(new byte[]{(byte)255,(byte)225});
        new DataOutputStream(original).writeShort(exif.size()+2);
        original.write(exif.toByteArray());
        original.write(base.toByteArray(), 2, base.size()-2);
        var prepared = storage.prepare(new MockMultipartFile("image", "../../name.png", "image/png", original.toByteArray()));
        assertEquals(".jpg", prepared.extension());
        assertNotEquals(prepared.originalSha256(), SubmissionImageStorage.sha256(prepared.displayBytes()));
        String display = new String(prepared.displayBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);
        assertFalse(display.contains("Exif"));
        assertFalse(display.contains("GPS_PRIVATE_METADATA"));
        var image = ImageIO.read(new ByteArrayInputStream(prepared.displayBytes()));
        assertEquals(6, image.getWidth());
        assertEquals(12, image.getHeight());
        String key = storage.store(prepared);
        assertTrue(key.matches("[0-9a-f-]{36}\\.jpg"));
        var stored = storage.load(key);
        assertEquals(MediaType.IMAGE_JPEG, stored.contentType());
        try (var input = stored.content().getInputStream()) {
            assertArrayEquals(prepared.displayBytes(), input.readAllBytes());
        }
        storage.delete(key);
        assertFalse(Files.exists(directory.resolve(key)));
    }

    @Test
    void rejectsInvalidOversizedImagesAndTraversal() throws Exception {
        var storage = new SubmissionImageStorage(new FileImageStore(directory.toString()));
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> storage.prepare(new MockMultipartFile("image", new byte[]{1,2,3}))).getStatusCode().value());
        assertEquals(413, assertThrows(ResponseStatusException.class,
                () -> storage.prepare(new MockMultipartFile("image", new byte[(int)SubmissionImageStorage.MAX_BYTES + 1]))).getStatusCode().value());
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10001, 1, BufferedImage.TYPE_INT_RGB), "png", output);
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> storage.prepare(new MockMultipartFile("image", output.toByteArray()))).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> storage.load("../outside.jpg")).getStatusCode().value());
    }

    @Test
    void fileStoreDoesNotOverwriteExistingKey() throws IOException {
        var store = new FileImageStore(directory.toString());
        String key = UUID.randomUUID() + ".png";
        byte[] original = {1, 2, 3};

        store.write(key, original);
        assertThrows(FileAlreadyExistsException.class, () -> store.write(key, new byte[]{4}));
        assertArrayEquals(original, Files.readAllBytes(directory.resolve(key)));
    }

    private byte[] tiff(int orientation) {
        // TIFF little-endian, IFD0 có duy nhất tag Orientation; dữ liệu thử không lấy từ ảnh thật.
        ByteBuffer bytes = ByteBuffer.allocate(26).order(ByteOrder.LITTLE_ENDIAN);
        bytes.put((byte)'I').put((byte)'I').putShort((short)42).putInt(8).putShort((short)1);
        bytes.putShort((short)0x0112).putShort((short)3).putInt(1).putShort((short)orientation).putShort((short)0).putInt(0);
        return bytes.array();
    }

    private byte[] chunk(String type, byte[] content) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(output);
        byte[] name = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        data.writeInt(content.length); data.write(name); data.write(content);
        CRC32 crc = new CRC32(); crc.update(name); crc.update(content); data.writeInt((int)crc.getValue());
        return output.toByteArray();
    }
}

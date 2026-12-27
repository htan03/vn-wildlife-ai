package org.vnwildlife.backend.unit.species;

import org.vnwildlife.backend.media.FileImageStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.species.service.SpeciesImageStorage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;

class SpeciesImageStorageTests {
    @TempDir Path directory;

    @Test
    void acceptsJpegByContentAndGeneratesNameInsideOwnDirectory() throws Exception {
        SpeciesImageStorage storage = new SpeciesImageStorage(new FileImageStore(directory.toString()));
        byte[] original = image("jpeg", 8, 8);
        String key = storage.store(new MockMultipartFile("file", "../../wrong-extension.png",
                "application/octet-stream", original));
        assertTrue(key.matches("[0-9a-f-]{36}\\.jpg"));
        assertTrue(Files.exists(directory.resolve(key)));
        assertNotNull(ImageIO.read(storage.load(key).content().getInputStream()));
        assertEquals("/media/species/" + key, storage.url(key));
    }

    @Test
    void stripsAppendedDataByReencoding() throws Exception {
        SpeciesImageStorage storage = new SpeciesImageStorage(new FileImageStore(directory.toString()));
        byte[] original = image("png", 8, 8);
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        payload.write(original);
        payload.write("<script>unexpected tail</script>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String key = storage.store(new MockMultipartFile("file", "image.png", "image/png", payload.toByteArray()));
        byte[] saved = Files.readAllBytes(directory.resolve(key));
        assertFalse(new String(saved, java.nio.charset.StandardCharsets.ISO_8859_1).contains("<script>"));
        assertNotNull(ImageIO.read(directory.resolve(key).toFile()));
    }

    @Test
    void rejectsRealGifDisguisedAsPng() throws Exception {
        SpeciesImageStorage storage = new SpeciesImageStorage(new FileImageStore(directory.toString()));
        var error = assertThrows(ResponseStatusException.class, () -> storage.store(
                new MockMultipartFile("file", "fake.png", "image/png", image("gif", 8, 8))));
        assertEquals(400, error.getStatusCode().value());
        try (var files = Files.list(directory)) { assertEquals(0, files.count()); }
    }

    @Test
    void rejectsExcessiveDimensionsBeforeDecoding() throws Exception {
        SpeciesImageStorage storage = new SpeciesImageStorage(new FileImageStore(directory.toString()));
        var error = assertThrows(ResponseStatusException.class, () -> storage.store(
                new MockMultipartFile("file", "large.png", "image/png", image("png", 10001, 1))));
        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void refusesPathsOutsideStorageAndMissingFiles() {
        SpeciesImageStorage storage = new SpeciesImageStorage(new FileImageStore(directory.toString()));
        for (String key : new String[]{"../outside.png", "C:\\outside.png", "7341628a-51f3-4a18-8bc2-000000000001.png"}) {
            assertEquals(404, assertThrows(ResponseStatusException.class, () -> storage.load(key)).getStatusCode().value());
        }
    }

    private byte[] image(String format, int width, int height) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, output));
        return output.toByteArray();
    }
}

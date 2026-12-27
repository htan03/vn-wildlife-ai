package org.vnwildlife.backend.media;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "RUN_CLOUDINARY_IMAGE_IT", matches = "true")
class CloudinaryImageStoreIT {
    @Test
    void readsAndDeletesAuthenticatedPngAndJpegUsingRealCloudinary() throws Exception {
        var credentials = new MockEnvironment()
                .withProperty("CLOUDINARY_CLOUD_NAME", System.getenv("CLOUDINARY_CLOUD_NAME"))
                .withProperty("CLOUDINARY_API_KEY", System.getenv("CLOUDINARY_API_KEY"))
                .withProperty("CLOUDINARY_API_SECRET", System.getenv("CLOUDINARY_API_SECRET"))
                .withProperty("CLOUDINARY_IMAGE_PREFIX", "vn-wildlife/phase2-probe");
        var config = new ImageStoreConfiguration("cloudinary", credentials);
        roundTrip(config.speciesCoverStore("unused"), "png", MediaType.IMAGE_PNG);
        roundTrip(config.submissionImageStore("unused"), "jpg", MediaType.IMAGE_JPEG);
    }

    private void roundTrip(ImageStore store, String format, MediaType expected) throws Exception {
        String key = UUID.randomUUID() + "." + format;
        var output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), format, output));
        byte[] bytes = output.toByteArray();

        store.write(key, bytes);
        try {
            assertThrows(FileAlreadyExistsException.class, () -> store.write(key, bytes));
            var image = store.read(key);
            assertEquals(expected, image.contentType());
            try (var input = image.content().getInputStream()) {
                assertArrayEquals(bytes, input.readAllBytes());
            }
        } finally {
            // Chỉ dọn key ngẫu nhiên vừa tạo trong namespace thử nghiệm.
            store.delete(key);
        }
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> store.read(key)).getStatusCode().value());
    }
}

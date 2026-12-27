package org.vnwildlife.backend.media;

import com.cloudinary.Cloudinary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Map;

@Configuration(proxyBeanMethods = false)
public class ImageStoreConfiguration {
    private final Cloudinary cloudinary;
    private final String cloudPrefix;

    public ImageStoreConfiguration(@Value("${app.images.provider:local}") String provider, Environment environment) {
        cloudinary = switch (provider) {
            case "local" -> null;
            case "cloudinary" -> new Cloudinary(Map.of(
                    "cloud_name", required(environment, "CLOUDINARY_CLOUD_NAME"),
                    "api_key", required(environment, "CLOUDINARY_API_KEY"),
                    "api_secret", required(environment, "CLOUDINARY_API_SECRET"),
                    "secure", true,
                    "signature_algorithm", "SHA256",
                    "timeout", 15));
            default -> throw new IllegalArgumentException("IMAGE_STORAGE_PROVIDER phải là local hoặc cloudinary");
        };
        cloudPrefix = environment.getProperty("CLOUDINARY_IMAGE_PREFIX", "vn-wildlife");
    }

    @Bean
    ImageStore speciesCoverStore(@Value("${app.species.cover-directory:${user.home}/.vn-wildlife/species-covers}") String directory) {
        return store(directory, "species-covers");
    }

    @Bean
    ImageStore avatarStore(@Value("${app.users.avatar-directory:D:/Projects/vn-wildlife-ai/uploads/user-avatars}") String directory) {
        return store(directory, "user-avatars");
    }

    @Bean
    ImageStore submissionImageStore(@Value("${app.submissions.image-directory:D:/Projects/vn-wildlife-ai/uploads/submissions}") String directory) {
        return store(directory, "submissions");
    }

    private ImageStore store(String directory, String group) {
        return cloudinary == null ? new FileImageStore(directory)
                : new CloudinaryImageStore(cloudinary, cloudPrefix + "/" + group);
    }

    private static String required(Environment environment, String name) {
        String value = environment.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Thiếu biến môi trường " + name);
        }
        return value.strip();
    }
}

package org.vnwildlife.backend.media;

import org.springframework.core.env.StandardEnvironment;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

public final class ImageMigration {
    private enum Mode { INVENTORY, COPY, VERIFY }

    private record Group(String name, String directoryVariable, String sql) {}

    private record ImageKey(Group group, String key) {}

    private static final Group COVERS = new Group("species-covers", "SPECIES_COVER_DIRECTORY",
            "SELECT DISTINCT cover_image_key FROM public.species WHERE cover_image_key IS NOT NULL ORDER BY 1");
    private static final Group AVATARS = new Group("user-avatars", "USER_AVATAR_DIRECTORY",
            "SELECT DISTINCT avatar_image_key FROM public.users WHERE avatar_image_key IS NOT NULL ORDER BY 1");
    private static final Group SUBMISSIONS = new Group("submissions", "SUBMISSION_IMAGE_DIRECTORY",
            "SELECT DISTINCT image_key FROM public.submissions WHERE image_key IS NOT NULL ORDER BY 1");
    private static final List<Group> GROUPS = List.of(COVERS, AVATARS, SUBMISSIONS);

    private ImageMigration() {}

    public static void main(String[] args) {
        if (args.length != 1 || !List.of("inventory", "copy", "verify").contains(args[0])) {
            System.err.println("Usage: ImageMigration inventory|copy|verify");
            System.exit(2);
        }
        try {
            System.exit(run(Mode.valueOf(args[0].toUpperCase(java.util.Locale.ROOT))));
        } catch (SQLException exception) {
            System.err.println("Could not read image keys from PostgreSQL. SQLSTATE=" + exception.getSQLState());
            System.exit(1);
        } catch (IllegalArgumentException exception) {
            System.err.println(exception.getMessage());
            System.exit(1);
        }
    }

    private static int run(Mode mode) throws SQLException {
        List<ImageKey> keys = readKeys();
        var environment = new StandardEnvironment();
        // Inventory chỉ mở kho local. Hai chế độ so sánh đích dùng cùng cấu hình với backend.
        ImageStoreConfiguration cloud = mode == Mode.INVENTORY ? null
                : new ImageStoreConfiguration("cloudinary", environment);

        Map<Group, ImageStore> sources = new HashMap<>();
        int problems = 0;
        for (Group group : GROUPS) {
            var source = new FileImageStore(required(group.directoryVariable()));
            sources.put(group, source);
            var groupKeys = keys.stream().filter(item -> item.group().equals(group)).toList();
            long bytes = 0;
            int ready = 0;
            for (ImageKey entry : groupKeys) {
                try {
                    bytes += readLocal(source, entry.key()).length;
                    ready++;
                } catch (IOException | ResponseStatusException exception) {
                    report(entry, "missing or unreadable source");
                    problems++;
                }
            }
            System.out.printf("Inventory %s: %d referenced, %d ready, %d bytes%n",
                    group.name(), groupKeys.size(), ready, bytes);
        }
        if (problems > 0 || mode == Mode.INVENTORY) return problems == 0 ? 0 : 1;

        int uploaded = 0;
        int matched = 0;
        Map<Group, ImageStore> targets = Map.of(
                COVERS, cloud.speciesCoverStore(""),
                AVATARS, cloud.avatarStore(""),
                SUBMISSIONS, cloud.submissionImageStore(""));
        for (ImageKey entry : keys) {
            ImageStore target = targets.get(entry.group());
            try {
                byte[] source = readLocal(sources.get(entry.group()), entry.key());
                boolean created = false;
                if (mode == Mode.COPY) {
                    try {
                        target.write(entry.key(), source);
                        created = true;
                    } catch (FileAlreadyExistsException exception) {
                        // Trùng key chỉ được chấp nhận nếu byte ở đích khớp với file nguồn.
                    }
                }
                try (var input = target.read(entry.key()).content().getInputStream()) {
                    if (!Arrays.equals(source, input.readNBytes(source.length + 1))) {
                        report(entry, "destination bytes differ");
                        problems++;
                    } else if (created) {
                        uploaded++;
                    } else {
                        matched++;
                    }
                }
            } catch (IOException | ResponseStatusException exception) {
                report(entry, "copy or verification failed");
                problems++;
            }
        }

        if (!keys.equals(readKeys())) {
            System.err.println("Image references changed during the run. Run again before switching providers.");
            problems++;
        }
        System.out.printf("Result %s: %d uploaded and verified, %d already matched, %d problems%n",
                mode.name().toLowerCase(java.util.Locale.ROOT), uploaded, matched, problems);
        return problems == 0 ? 0 : 1;
    }

    private static byte[] readLocal(ImageStore source, String key) throws IOException {
        try (var input = source.read(key).content().getInputStream()) {
            byte[] data = input.readNBytes((int) LocalImageStorage.MAX_BYTES + 1);
            if (data.length == 0 || data.length > LocalImageStorage.MAX_BYTES) {
                throw new IOException("Invalid image size");
            }
            return data;
        }
    }

    private static List<ImageKey> readKeys() throws SQLException {
        List<ImageKey> result = new ArrayList<>();
        try (var connection = DriverManager.getConnection(required("DB_URL"), required("DB_USERNAME"), required("DB_PASSWORD"))) {
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            connection.setTransactionIsolation(java.sql.Connection.TRANSACTION_REPEATABLE_READ);
            for (Group group : GROUPS) {
                try (var statement = connection.createStatement(); var rows = statement.executeQuery(group.sql())) {
                    while (rows.next()) result.add(new ImageKey(group, rows.getString(1)));
                }
            }
            connection.rollback();
        }
        return result;
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing environment variable " + name);
        return value;
    }

    private static void report(ImageKey image, String problem) {
        String key = image.key().matches("[0-9a-f-]{36}\\.(jpg|png)") ? image.key() : "[invalid key]";
        System.err.printf("%s / %s: %s%n", image.group().name(), key, problem);
    }
}

package co.ranikstore.backup.service;

import tools.jackson.databind.ObjectMapper;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import org.sqlite.SQLiteConnection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.sql.DataSource;

@Component
public class BackupArchiveService {

    static final int FORMAT_VERSION = 1;
    static final long MAX_ARCHIVE_BYTES = 2L * 1024 * 1024 * 1024;
    static final int MAX_ENTRIES = 10_000;
    static final int ARGON_MEMORY_KIB = 65_536;
    static final int ARGON_ITERATIONS = 3;
    static final int ARGON_PARALLELISM = 1;
    static final int KEY_BYTES = 32;
    static final int SALT_BYTES = 16;
    static final int NONCE_BYTES = 12;
    static final int GCM_TAG_BITS = 128;
    static final int MAX_HEADER_BYTES = 16_384;
    static final byte[] MAGIC = "RANIKBK1".getBytes(StandardCharsets.US_ASCII);
    private static final long MAX_PASSWORD_LENGTH = 256;
    private static final long MAX_PASSWORD_MIN_LENGTH = 12;
    private static final String DATABASE_ENTRY = "database/ranik-store.db";
    private static final String MANIFEST_ENTRY = "manifest.json";

    private final DataSource dataSource;
    private final ObjectMapper objectMapper;
    private final Path databasePath;
    private final Path mediaDirectory;
    private final Path backupDirectory;
    private final SecureRandom secureRandom = new SecureRandom();

    public BackupArchiveService(
            DataSource dataSource,
            ObjectMapper objectMapper,
            @Value("${spring.datasource.url}") String databaseUrl,
            @Value("${ranik.store-profile.media-directory:${user.home}/.ranik-store/store-media}")
                    String mediaDirectory,
            @Value("${ranik.backup.directory:${user.home}/.ranik-store/backups}")
                    String backupDirectory) {
        this.dataSource = dataSource;
        this.objectMapper = objectMapper;
        this.databasePath = databasePath(databaseUrl);
        this.mediaDirectory = Path.of(mediaDirectory).toAbsolutePath().normalize();
        this.backupDirectory = Path.of(backupDirectory).toAbsolutePath().normalize();
    }

    public Path backupDirectory() {
        return backupDirectory;
    }

    public Path databasePath() {
        return databasePath;
    }

    public Path mediaDirectory() {
        return mediaDirectory;
    }

    public Path createLocalArchive(Path output) {
        Path work = backupDirectory.resolve("work-" + UUID.randomUUID());
        Path databaseCopy = work.resolve(DATABASE_ENTRY);
        Path mediaCopy = work.resolve("media");
        try {
            Files.createDirectories(databaseCopy.getParent());
            Files.createDirectories(mediaCopy);
            snapshotDatabase(databaseCopy);
            copyMediaSnapshot(mediaCopy);
            verifyMediaReferences(databaseCopy, mediaCopy);
            String schemaVersion = schemaVersion(databaseCopy);
            Map<String, ManifestFile> files = manifestFiles(work);
            BackupManifest manifest = new BackupManifest(
                    FORMAT_VERSION, "0.1.0", schemaVersion, Instant.now(), files);
            writeArchive(work, manifest, output);
            if (Files.size(output) > MAX_ARCHIVE_BYTES) throw invalidBackup();
            return output;
        } catch (BackupException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BackupException("No fue posible crear una copia local válida.", exception);
        } finally {
            deleteTree(work);
        }
    }

    public String encryptArchive(Path plaintextArchive, Path encryptedArchive, String password) {
        char[] passwordChars = passwordChars(password);
        byte[] salt = randomBytes(SALT_BYTES);
        byte[] nonce = randomBytes(NONCE_BYTES);
        byte[] key = deriveKey(passwordChars, salt, ARGON_MEMORY_KIB, ARGON_ITERATIONS, ARGON_PARALLELISM);
        try {
            CryptoHeader cryptoHeader = new CryptoHeader(
                    FORMAT_VERSION,
                    "AES-256-GCM",
                    "Argon2id",
                    Base64.getEncoder().encodeToString(salt),
                    Base64.getEncoder().encodeToString(nonce),
                    ARGON_MEMORY_KIB,
                    ARGON_ITERATIONS,
                    ARGON_PARALLELISM,
                    KEY_BYTES);
            byte[] metadata = objectMapper.writeValueAsBytes(cryptoHeader);
            if (metadata.length > MAX_HEADER_BYTES) throw invalidBackup();
            byte[] header = ByteBuffer.allocate(MAGIC.length + Integer.BYTES + metadata.length)
                    .put(MAGIC)
                    .putInt(metadata.length)
                    .put(metadata)
                    .array();

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(GCM_TAG_BITS, nonce));
            cipher.updateAAD(header);
            Files.createDirectories(encryptedArchive.getParent());
            try (OutputStream file = new BufferedOutputStream(Files.newOutputStream(
                            encryptedArchive, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE));
                    OutputStream headerOutput = file) {
                headerOutput.write(header);
                try (CipherOutputStream encrypted = new CipherOutputStream(headerOutput, cipher);
                        InputStream plaintext = new BufferedInputStream(Files.newInputStream(plaintextArchive))) {
                    plaintext.transferTo(encrypted);
                }
            }
            if (Files.size(encryptedArchive) > MAX_ARCHIVE_BYTES) throw invalidBackup();
            return sha256(encryptedArchive);
        } catch (BackupException exception) {
            throw exception;
        } catch (GeneralSecurityException | IOException exception) {
            throw new BackupException("No fue posible cifrar la copia exportada.", exception);
        } finally {
            java.util.Arrays.fill(passwordChars, '\0');
            java.util.Arrays.fill(key, (byte) 0);
        }
    }

    public ValidatedBackup decryptAndValidate(Path encryptedArchive, String password, Path stagingDirectory) {
        char[] passwordChars = passwordChars(password);
        byte[] key = null;
        try {
            if (!Files.isRegularFile(encryptedArchive) || Files.size(encryptedArchive) <= MAGIC.length + 4
                    || Files.size(encryptedArchive) > MAX_ARCHIVE_BYTES) {
                throw invalidBackup();
            }
            CryptoEnvelope envelope = readHeader(encryptedArchive);
            key = deriveKey(passwordChars, envelope.salt(), envelope.header().memoryKiB(),
                    envelope.header().iterations(), envelope.header().parallelism());
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(GCM_TAG_BITS, envelope.nonce()));
            cipher.updateAAD(envelope.headerBytes());

            Path plaintext = stagingDirectory.resolve("decrypted.zip");
            Files.createDirectories(stagingDirectory);
            try (InputStream file = new BufferedInputStream(Files.newInputStream(encryptedArchive))) {
                file.skipNBytes(envelope.headerBytes().length);
                try (CipherInputStream decrypted = new CipherInputStream(file, cipher);
                        OutputStream output = new BufferedOutputStream(Files.newOutputStream(
                                plaintext, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))) {
                    copyLimited(decrypted, output, MAX_ARCHIVE_BYTES);
                }
            } catch (IOException exception) {
                if (containsAuthenticationFailure(exception)) {
                    throw new BackupException("La contraseña es incorrecta o el archivo fue alterado.", exception);
                }
                throw exception;
            }

            Path extracted = stagingDirectory.resolve("content");
            Files.createDirectories(extracted);
            BackupManifest manifest = extractAndValidate(plaintext, extracted);
            Files.deleteIfExists(plaintext);
            return new ValidatedBackup(extracted, manifest, sha256(encryptedArchive));
        } catch (BackupException exception) {
            throw exception;
        } catch (GeneralSecurityException | IOException exception) {
            throw new BackupException("La contraseña es incorrecta o el archivo de copia está dañado.", exception);
        } finally {
            java.util.Arrays.fill(passwordChars, '\0');
            if (key != null) java.util.Arrays.fill(key, (byte) 0);
        }
    }

    public String schemaVersion(Path databaseFile) {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile)) {
            if (!tableExists(connection, "flyway_schema_history")) {
                throw new BackupException("La copia no contiene el historial de migraciones esperado.");
            }
            try (var statement = connection.createStatement();
                    ResultSet result = statement.executeQuery(
                            "SELECT version FROM flyway_schema_history WHERE success = 1 "
                                    + "ORDER BY installed_rank DESC LIMIT 1")) {
                if (!result.next()) throw new BackupException("La copia no contiene una versión de esquema válida.");
                String version = result.getString(1);
                int numericVersion;
                try {
                    numericVersion = Integer.parseInt(version);
                } catch (NumberFormatException exception) {
                    throw new BackupException("La versión del esquema de la copia no es compatible.", exception);
                }
                if (numericVersion < 10 || numericVersion > 12) {
                    throw new BackupException("La versión del esquema de la copia no es compatible con esta aplicación.");
                }
                return version;
            }
        } catch (SQLException exception) {
            throw new BackupException("No fue posible validar la versión del esquema de la copia.", exception);
        }
    }

    public String currentSchemaVersion() {
        try (Connection connection = dataSource.getConnection();
                var statement = connection.createStatement();
                ResultSet result = statement.executeQuery(
                        "SELECT version FROM flyway_schema_history WHERE success = 1 "
                                + "ORDER BY installed_rank DESC LIMIT 1")) {
            if (!result.next()) throw new BackupException("La base de datos no tiene una versión de esquema válida.");
            return result.getString(1);
        } catch (SQLException exception) {
            throw new BackupException("No fue posible consultar la versión del esquema actual.", exception);
        }
    }

    public void validateDatabaseAndMedia(Path databaseFile, Path mediaRoot, String expectedSchemaVersion) {
        String actualVersion = schemaVersion(databaseFile);
        if (!actualVersion.equals(expectedSchemaVersion)) {
            throw new BackupException("La versión declarada no coincide con la base de datos de la copia.");
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile)) {
            try (var statement = connection.createStatement();
                    ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next() || !"ok".equalsIgnoreCase(result.getString(1))) {
                    throw new BackupException("La base de datos de la copia no superó la verificación de integridad.");
                }
            }
            try (var statement = connection.createStatement();
                    ResultSet result = statement.executeQuery("PRAGMA foreign_key_check")) {
                if (result.next()) throw new BackupException("La copia contiene relaciones de datos inválidas.");
            }
            verifyMediaReferences(connection, mediaRoot);
        } catch (SQLException exception) {
            throw new BackupException("No fue posible validar la base de datos de la copia.", exception);
        }
    }

    public String sha256(Path file) {
        try (InputStream input = new BufferedInputStream(Files.newInputStream(file))) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (GeneralSecurityException | IOException exception) {
            throw new BackupException("No fue posible verificar la copia.", exception);
        }
    }

    public void validatePassword(String password) {
        char[] chars = passwordChars(password);
        java.util.Arrays.fill(chars, '\0');
    }

    public Path importedFile(String id) {
        requireId(id);
        return backupDirectory.resolve("imports").resolve(id + ".rse").normalize();
    }

    public long saveImportedFile(String id, InputStream input) {
        Path destination = importedFile(id);
        Path temporary = destination.resolveSibling(destination.getFileName() + ".partial");
        try {
            Files.createDirectories(destination.getParent());
            long bytes;
            try (OutputStream output = new BufferedOutputStream(Files.newOutputStream(
                    temporary, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))) {
                bytes = copyLimited(input, output, MAX_ARCHIVE_BYTES);
            }
            if (bytes < 1) throw invalidBackup();
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
            return bytes;
        } catch (Exception exception) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            if (exception instanceof BackupException backupException) throw backupException;
            throw new BackupException("No fue posible guardar el archivo seleccionado para restaurar.", exception);
        }
    }

    public Path exportFilePath(String id) {
        return exportFile(id);
    }

    public Path exportFile(String id) {
        requireId(id);
        return backupDirectory.resolve("exports").resolve(id + ".rse").normalize();
    }

    public Path restoreStagingDirectory(String id) {
        requireId(id);
        return backupDirectory.resolve("restore-staging").resolve(id).normalize();
    }

    public ValidatedBackup validateLocalArchive(Path archive, Path stagingDirectory) {
        try {
            if (!Files.isRegularFile(archive, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(archive)
                    || !Files.isReadable(archive)
                    || Files.size(archive) < 1
                    || Files.size(archive) > MAX_ARCHIVE_BYTES) {
                throw invalidBackup();
            }
            Files.createDirectories(stagingDirectory);
            Path extracted = stagingDirectory.resolve("content");
            Files.createDirectories(extracted);
            BackupManifest manifest = extractAndValidate(archive, extracted);
            return new ValidatedBackup(extracted, manifest, sha256(archive));
        } catch (BackupException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new BackupException("La copia local no es válida, está dañada o ya no está disponible.", exception);
        }
    }

    private void snapshotDatabase(Path target) {
        try {
            Files.createDirectories(target.getParent());
            try (Connection connection = dataSource.getConnection()) {
                SQLiteConnection sqlite = connection.unwrap(SQLiteConnection.class);
                int result = sqlite.getDatabase().backup("main", target.toString(), null);
                if (result != 0) throw new SQLException("SQLite Online Backup API devolvió " + result);
            }
            try (Connection copy = DriverManager.getConnection("jdbc:sqlite:" + target);
                    var statement = copy.createStatement();
                    ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next() || !"ok".equalsIgnoreCase(result.getString(1))) {
                    throw new BackupException("La copia de SQLite no superó la verificación de integridad.");
                }
            }
        } catch (SQLException | IOException exception) {
            throw new BackupException("No fue posible crear una copia consistente de SQLite.", exception);
        }
    }

    private void copyMediaSnapshot(Path target) throws IOException {
        Files.createDirectories(mediaDirectory);
        Files.createDirectories(target);
        Path sourceRoot = mediaDirectory.toRealPath();
        try (var paths = Files.walk(sourceRoot)) {
            for (Path source : paths.toList()) {
                if (source.equals(sourceRoot)) continue;
                if (Files.isSymbolicLink(source)) {
                    throw new BackupException("El directorio de archivos contiene un enlace simbólico no permitido.");
                }
                Path relative = sourceRoot.relativize(source);
                Path destination = target.resolve(relative).normalize();
                if (!destination.startsWith(target)) throw invalidBackup();
                if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectories(destination);
                } else if (Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
                    if (Files.size(source) > MAX_ARCHIVE_BYTES) throw invalidBackup();
                    Files.createDirectories(destination.getParent());
                    Files.copy(source, destination, StandardCopyOption.COPY_ATTRIBUTES);
                } else {
                    throw new BackupException("El directorio de archivos contiene un elemento no compatible.");
                }
            }
        }
    }

    private Map<String, ManifestFile> manifestFiles(Path work) throws IOException {
        Map<String, ManifestFile> files = new java.util.TreeMap<>();
        long totalBytes = 0;
        try (var paths = Files.walk(work)) {
            for (Path file : paths.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).toList()) {
                String relative = work.relativize(file).toString().replace('\\', '/');
                if (MANIFEST_ENTRY.equals(relative)) continue;
                long size = Files.size(file);
                totalBytes = Math.addExact(totalBytes, size);
                if (totalBytes > MAX_ARCHIVE_BYTES || files.size() >= MAX_ENTRIES) throw invalidBackup();
                files.put(relative, new ManifestFile(size, sha256(file)));
            }
        } catch (ArithmeticException exception) {
            throw invalidBackup();
        }
        return files;
    }

    private void writeArchive(Path work, BackupManifest manifest, Path output) throws IOException {
        Files.createDirectories(output.getParent());
        try (OutputStream file = new BufferedOutputStream(Files.newOutputStream(
                        output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE));
                ZipOutputStream zip = new ZipOutputStream(file, StandardCharsets.UTF_8)) {
            putEntry(zip, MANIFEST_ENTRY, objectMapper.writeValueAsBytes(manifest));
            for (String name : manifest.files().keySet()) {
                zip.putNextEntry(new ZipEntry(name));
                try (InputStream input = new BufferedInputStream(Files.newInputStream(work.resolve(name)))) {
                    input.transferTo(zip);
                }
                zip.closeEntry();
            }
        }
    }

    private BackupManifest extractAndValidate(Path archive, Path output) throws IOException {
        Set<String> entries = new HashSet<>();
        long totalBytes = 0;
        int count = 0;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(archive)),
                StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > MAX_ENTRIES + 1 || entry.isDirectory()) throw invalidBackup();
                String name = safeEntryName(entry.getName());
                if (!entries.add(name)) throw invalidBackup();
                if (!MANIFEST_ENTRY.equals(name)
                        && !DATABASE_ENTRY.equals(name)
                        && !name.startsWith("media/")) throw invalidBackup();
                Path destination = output.resolve(name).normalize();
                if (!destination.startsWith(output)) throw invalidBackup();
                Files.createDirectories(destination.getParent());
                long written;
                try (OutputStream outputFile = Files.newOutputStream(
                        destination, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                    written = copyLimited(zip, outputFile, MAX_ARCHIVE_BYTES - totalBytes);
                }
                totalBytes = Math.addExact(totalBytes, written);
                zip.closeEntry();
                if (totalBytes > MAX_ARCHIVE_BYTES) throw invalidBackup();
            }
        } catch (ArithmeticException exception) {
            throw invalidBackup();
        }

        Path manifestFile = output.resolve(MANIFEST_ENTRY);
        if (!entries.contains(MANIFEST_ENTRY) || !Files.isRegularFile(manifestFile)) throw invalidBackup();
        BackupManifest manifest = objectMapper.readValue(manifestFile.toFile(), BackupManifest.class);
        if (manifest == null
                || manifest.formatVersion() != FORMAT_VERSION
                || manifest.schemaVersion() == null
                || manifest.createdAt() == null
                || manifest.files() == null
                || !manifest.files().containsKey(DATABASE_ENTRY)
                || !entries.equals(expectedEntries(manifest))) {
            throw new BackupException("La versión o el contenido declarado en la copia no es válido.");
        }
        for (Map.Entry<String, ManifestFile> item : manifest.files().entrySet()) {
            String name = safeEntryName(item.getKey());
            Path file = output.resolve(name).normalize();
            ManifestFile metadata = item.getValue();
            if (!entries.contains(name) || !Files.isRegularFile(file)
                    || metadata == null
                    || metadata.sha256() == null
                    || !metadata.sha256().matches("[0-9a-f]{64}")
                    || Files.size(file) != metadata.size()
                    || !MessageDigest.isEqual(
                            sha256(file).getBytes(StandardCharsets.US_ASCII),
                            metadata.sha256().getBytes(StandardCharsets.US_ASCII))) {
                throw new BackupException("La copia está incompleta o uno de sus archivos fue alterado.");
            }
        }
        Path media = output.resolve("media");
        Files.createDirectories(media);
        validateDatabaseAndMedia(output.resolve(DATABASE_ENTRY), media, manifest.schemaVersion());
        return manifest;
    }

    private CryptoEnvelope readHeader(Path encryptedArchive) throws IOException {
        try (InputStream input = new BufferedInputStream(Files.newInputStream(encryptedArchive))) {
            byte[] magic = input.readNBytes(MAGIC.length);
            if (!java.util.Arrays.equals(magic, MAGIC)) throw invalidBackup();
            byte[] lengthBytes = input.readNBytes(Integer.BYTES);
            if (lengthBytes.length != Integer.BYTES) throw invalidBackup();
            int metadataLength = ByteBuffer.wrap(lengthBytes).getInt();
            if (metadataLength <= 0 || metadataLength > MAX_HEADER_BYTES) throw invalidBackup();
            byte[] metadata = input.readNBytes(metadataLength);
            if (metadata.length != metadataLength) throw invalidBackup();
            CryptoHeader header = objectMapper.readValue(metadata, CryptoHeader.class);
            if (header == null
                    || header.salt() == null
                    || header.nonce() == null
                    || header.formatVersion() != FORMAT_VERSION
                    || !"AES-256-GCM".equals(header.cipher())
                    || !"Argon2id".equals(header.kdf())
                    || header.memoryKiB() != ARGON_MEMORY_KIB
                    || header.iterations() != ARGON_ITERATIONS
                    || header.parallelism() != ARGON_PARALLELISM
                    || header.keyLength() != KEY_BYTES) {
                throw new BackupException("La versión o los parámetros de cifrado no son compatibles.");
            }
            byte[] salt = Base64.getDecoder().decode(header.salt());
            byte[] nonce = Base64.getDecoder().decode(header.nonce());
            if (salt.length != SALT_BYTES || nonce.length != NONCE_BYTES) throw invalidBackup();
            byte[] headerBytes = ByteBuffer.allocate(MAGIC.length + Integer.BYTES + metadataLength)
                    .put(MAGIC).putInt(metadataLength).put(metadata).array();
            return new CryptoEnvelope(header, salt, nonce, headerBytes);
        } catch (IllegalArgumentException exception) {
            throw new BackupException("El encabezado de la copia cifrada no es válido.", exception);
        }
    }

    private void verifyMediaReferences(Path databaseFile, Path mediaRoot) {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile)) {
            verifyMediaReferences(connection, mediaRoot);
        } catch (SQLException exception) {
            throw new BackupException("No fue posible verificar los archivos asociados a la copia.", exception);
        }
    }

    private void verifyMediaReferences(Connection connection, Path mediaRoot) throws SQLException {
        verifyReferences(connection, mediaRoot, "SELECT logo_relative_path FROM store_profile "
                + "WHERE logo_relative_path IS NOT NULL");
        if (tableExists(connection, "product_image")) {
            verifyReferences(connection, mediaRoot, "SELECT relative_path FROM product_image");
        }
    }

    private void verifyReferences(Connection connection, Path mediaRoot, String sql) throws SQLException {
        Path normalizedRoot = mediaRoot.toAbsolutePath().normalize();
        try (var statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) {
                String relative = result.getString(1);
                if (relative == null || relative.isBlank() || relative.indexOf('\0') >= 0) throw invalidBackup();
                Path path = normalizedRoot.resolve(relative.replace('\\', '/')).normalize();
                if (!path.startsWith(normalizedRoot)
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                        || Files.isSymbolicLink(path)) {
                    throw new BackupException("Falta un logo o una imagen de producto necesaria para restaurar la copia.");
                }
                Path realRoot = normalizedRoot.toRealPath();
                Path realPath = path.toRealPath();
                if (!realPath.startsWith(realRoot)) throw invalidBackup();
            }
        } catch (IOException exception) {
            throw new BackupException("No fue posible verificar el logo o las imágenes de producto.", exception);
        }
    }

    private Set<String> expectedEntries(BackupManifest manifest) {
        Set<String> expected = new HashSet<>(manifest.files().keySet());
        expected.add(MANIFEST_ENTRY);
        return expected;
    }

    private static boolean tableExists(Connection connection, String table) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?")) {
            statement.setString(1, table);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private byte[] deriveKey(char[] password, byte[] salt, int memoryKiB, int iterations, int parallelism) {
        Argon2Parameters parameters = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(salt)
                .withMemoryAsKB(memoryKiB)
                .withIterations(iterations)
                .withParallelism(parallelism)
                .build();
        byte[] key = new byte[KEY_BYTES];
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(parameters);
        generator.generateBytes(password, key);
        return key;
    }

    private static char[] passwordChars(String password) {
        if (password == null || password.length() < MAX_PASSWORD_MIN_LENGTH
                || password.length() > MAX_PASSWORD_LENGTH || password.isBlank()
                || password.codePoints().anyMatch(Character::isISOControl)) {
            throw new BackupException("La contraseña debe tener entre 12 y 256 caracteres y no contener controles.");
        }
        return password.toCharArray();
    }

    private byte[] randomBytes(int size) {
        byte[] bytes = new byte[size];
        secureRandom.nextBytes(bytes);
        return bytes;
    }

    private static String safeEntryName(String name) {
        if (name == null || name.isBlank() || name.contains("\\") || name.startsWith("/")
                || name.indexOf('\0') >= 0 || name.matches("^[A-Za-z]:.*")) {
            throw invalidBackup();
        }
        Path path = Path.of(name).normalize();
        if (path.isAbsolute() || path.startsWith("..") || !path.toString().replace('\\', '/').equals(name)) {
            throw invalidBackup();
        }
        return name;
    }

    private static long copyLimited(InputStream input, OutputStream output, long maxBytes) throws IOException {
        if (maxBytes < 0) throw invalidBackup();
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            total = Math.addExact(total, count);
            if (total > maxBytes) throw invalidBackup();
            output.write(buffer, 0, count);
        }
        return total;
    }

    private static void putEntry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static void deleteTree(Path path) {
        if (path == null || !Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return;
        try (var paths = Files.walk(path)) {
            for (Path item : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(item);
            }
        } catch (IOException exception) {
            throw new BackupException("No fue posible limpiar los archivos temporales de la copia.", exception);
        }
    }

    private static Path databasePath(String jdbcUrl) {
        String prefix = "jdbc:sqlite:";
        if (jdbcUrl == null || !jdbcUrl.startsWith(prefix)) {
            throw new IllegalArgumentException("La URL de SQLite del respaldo no es válida.");
        }
        String location = jdbcUrl.substring(prefix.length());
        if (location.isBlank() || location.equals(":memory:") || location.startsWith("file::memory:")) {
            throw new IllegalArgumentException("El respaldo requiere una base SQLite persistente.");
        }
        return Path.of(location).toAbsolutePath().normalize();
    }

    private static void requireId(String id) {
        if (id == null || !id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new BackupException("El identificador de copia no es válido.");
        }
    }

    private static boolean containsAuthenticationFailure(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof AEADBadTagException) return true;
        }
        return false;
    }

    private static BackupException invalidBackup() {
        return new BackupException("El archivo de copia está dañado o tiene un formato no permitido.");
    }

    public record ManifestFile(long size, String sha256) {
    }

    public record BackupManifest(
            int formatVersion,
            String appVersion,
            String schemaVersion,
            Instant createdAt,
            Map<String, ManifestFile> files) {
    }

    public record CryptoHeader(
            int formatVersion,
            String cipher,
            String kdf,
            String salt,
            String nonce,
            int memoryKiB,
            int iterations,
            int parallelism,
            int keyLength) {
    }

    public record ValidatedBackup(Path contentDirectory, BackupManifest manifest, String checksum) {
        public Path databaseFile() {
            return contentDirectory.resolve(DATABASE_ENTRY);
        }

        public Path mediaDirectory() {
            return contentDirectory.resolve("media");
        }
    }

    private record CryptoEnvelope(CryptoHeader header, byte[] salt, byte[] nonce, byte[] headerBytes) {
    }
}

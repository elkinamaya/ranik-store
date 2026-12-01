package co.ranikstore.storeconfig.persistence;

import co.ranikstore.storeconfig.service.InvalidStoreProfileDataException;
import co.ranikstore.storeconfig.service.StoreLogoNotFoundException;
import co.ranikstore.storeconfig.service.StoreLogoStorageException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

@Component
public class StoreLogoStorage {

    public static final int MAX_FILE_BYTES = 2 * 1024 * 1024;
    private static final long MAX_IMAGE_PIXELS = 16_000_000;
    private static final Pattern FILE_NAME =
            Pattern.compile("store-logo-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg)");
    private final Path directory;

    public StoreLogoStorage(
            @Value("${ranik.store-profile.media-directory:${user.home}/.ranik-store/store-media}")
                    String mediaDirectory) {
        this.directory = Path.of(mediaDirectory).toAbsolutePath().normalize();
    }

    public String store(byte[] bytes, MediaType contentType) {
        String extension = validate(bytes, contentType);
        String fileName = "store-logo-" + UUID.randomUUID() + "." + extension;
        Path target = resolve(fileName);
        try {
            Files.createDirectories(directory);
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return fileName;
        } catch (IOException exception) {
            throw new StoreLogoStorageException("No fue posible guardar el logo del negocio.", exception);
        }
    }

    public StoredLogo read(String relativePath) {
        Path path = resolve(relativePath);
        try {
            long size = Files.size(path);
            if (size <= 0 || size > MAX_FILE_BYTES) {
                throw new IOException("El archivo guardado no cumple el tamaño permitido.");
            }
            String mediaType = relativePath.endsWith(".png") ? MediaType.IMAGE_PNG_VALUE : MediaType.IMAGE_JPEG_VALUE;
            return new StoredLogo(Files.readAllBytes(path), mediaType);
        } catch (IOException exception) {
            throw new StoreLogoStorageException("No fue posible leer el logo del negocio.", exception);
        }
    }

    public void delete(String relativePath) {
        if (relativePath == null) return;
        try {
            Files.deleteIfExists(resolve(relativePath));
        } catch (IOException exception) {
            throw new StoreLogoStorageException("No fue posible limpiar un archivo de logo reemplazado.", exception);
        }
    }

    private String validate(byte[] bytes, MediaType contentType) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_FILE_BYTES) {
            throw new InvalidStoreProfileDataException("El logo debe tener un tamaño entre 1 byte y 2 MB.");
        }
        String extension;
        if (MediaType.IMAGE_PNG.equals(contentType)) {
            extension = "png";
            if (bytes.length < 8
                    || (bytes[0] & 0xff) != 0x89
                    || bytes[1] != 0x50
                    || bytes[2] != 0x4e
                    || bytes[3] != 0x47
                    || bytes[4] != 0x0d
                    || bytes[5] != 0x0a
                    || bytes[6] != 0x1a
                    || bytes[7] != 0x0a) {
                throw invalidLogo();
            }
        } else if (MediaType.IMAGE_JPEG.equals(contentType)) {
            extension = "jpg";
            if (bytes.length < 3
                    || (bytes[0] & 0xff) != 0xff
                    || (bytes[1] & 0xff) != 0xd8
                    || (bytes[2] & 0xff) != 0xff) {
                throw invalidLogo();
            }
        } else {
            throw invalidLogo();
        }

        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) throw invalidLogo();
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw invalidLogo();
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!(extension.equals(format) || (extension.equals("jpg") && format.equals("jpeg")))) {
                    throw invalidLogo();
                }
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > MAX_IMAGE_PIXELS
                        || reader.read(0) == null) {
                    throw invalidLogo();
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException exception) {
            throw invalidLogo();
        }
        return extension;
    }

    private Path resolve(String relativePath) {
        if (relativePath == null || !FILE_NAME.matcher(relativePath).matches()) {
            throw new StoreLogoStorageException("La ruta interna del logo no es válida.", null);
        }
        Path path = directory.resolve(relativePath).normalize();
        if (!path.startsWith(directory)) {
            throw new StoreLogoStorageException("La ruta interna del logo no es válida.", null);
        }
        return path;
    }

    private InvalidStoreProfileDataException invalidLogo() {
        return new InvalidStoreProfileDataException("Selecciona una imagen PNG o JPEG válida.");
    }

    public record StoredLogo(byte[] bytes, String contentType) {
    }
}

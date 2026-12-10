package lv.skolas.edienkarte;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.SQLException;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MenuPhotoService {
    private static final long FILE_LIMIT = 5 * 1024 * 1024;
    private static final int MAX_SOURCE_EDGE = 8000;
    private static final long MAX_SOURCE_PIXELS = 16_000_000;
    private static final int MAX_STORED_EDGE = 1200;

    private final MenuRepository repository;

    public MenuPhotoService(MenuRepository repository) {
        this.repository = repository;
    }

    public MenuRepository.DishPhoto find(long id) throws SQLException {
        return repository.findPhoto(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ēdiena foto nav atrasts."));
    }

    public void save(long id, MultipartFile upload) throws SQLException {
        if (!repository.savePhoto(id, readPhoto(upload))) {
            throw dishNotFound();
        }
    }

    public void remove(long id) throws SQLException {
        if (!repository.deletePhoto(id)) {
            throw dishNotFound();
        }
    }

    private MenuRepository.DishPhoto readPhoto(MultipartFile upload) {
        if (upload.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Izvēlieties ēdiena fotoattēlu.");
        }
        if (upload.getSize() > FILE_LIMIT) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Fotoattēla izmērs nedrīkst pārsniegt 5 MB.");
        }

        // Формат определяем по самому файлу, а размеры ограничиваем до декодирования.
        try (var file = upload.getInputStream(); var stream = new MemoryCacheImageInputStream(file)) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw invalidPhoto();
            }
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                boolean png = "png".equalsIgnoreCase(format);
                if (!png && !"jpeg".equalsIgnoreCase(format)) {
                    throw invalidPhoto();
                }
                reader.setInput(stream, true, true);
                reader.addIIOReadWarningListener((source, warning) -> {
                    throw invalidPhoto();
                });
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                int maxEdge = Math.max(width, height);
                if (width < 1 || height < 1 || maxEdge > MAX_SOURCE_EDGE || (long) width * height > MAX_SOURCE_PIXELS) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fotoattēla izšķirtspēja ir pārāk liela.");
                }

                var parameters = reader.getDefaultReadParam();
                int sample = Math.max(1, maxEdge / MAX_STORED_EDGE);
                parameters.setSourceSubsampling(sample, sample, 0, 0);
                var image = reader.read(0, parameters);
                return encodePhoto(image, png);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException error) {
            throw invalidPhoto();
        }
    }

    private MenuRepository.DishPhoto encodePhoto(BufferedImage source, boolean png) throws IOException {
        // Новое изображение сохраняет пиксели и прозрачность PNG без метаданных исходного файла.
        double scale = Math.min(1.0, (double) MAX_STORED_EDGE / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        int imageType = png && source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        var image = new BufferedImage(width, height, imageType);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }

        var bytes = new ByteArrayOutputStream();
        try (var output = new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(image, png ? "png" : "jpeg", output)) {
                throw new IOException("Недоступен кодировщик изображения");
            }
        }
        return new MenuRepository.DishPhoto(png ? "image/png" : "image/jpeg", bytes.toByteArray());
    }

    private ResponseStatusException invalidPhoto() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Augšupielādējiet derīgu JPEG vai PNG fotoattēlu.");
    }

    private ResponseStatusException dishNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Ēdiens nav atrasts.");
    }
}

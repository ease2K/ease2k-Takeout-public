package com.ease2k.service;

import com.ease2k.constant.MessageConstant;
import com.ease2k.exception.BaseException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

@Service
@Slf4j
public class   ImageStorageService {

    public static final String PUBLIC_PATH = "/uploads/";
    private static final int MAX_IMAGE_SIDE = 4096;
    private static final long MAX_IMAGE_PIXELS = 12_000_000L;

    private final Path publicDirectory;
    private final Path stagingDirectory;
    private final URI publicBaseUrl;

    public ImageStorageService(@Value("${ease2k.upload.directory}") String directory,
                               @Value("${ease2k.upload.public-base-url}") URI publicBaseUrl) {
        Path root = Path.of(directory).toAbsolutePath().normalize();
        this.publicDirectory = root.resolve("public");
        this.stagingDirectory = root.resolve("staging");
        this.publicBaseUrl = publicBaseUrl;
        if (publicBaseUrl.getHost() == null
                || !("http".equalsIgnoreCase(publicBaseUrl.getScheme())
                || "https".equalsIgnoreCase(publicBaseUrl.getScheme()))
                || publicBaseUrl.getUserInfo() != null) {
            throw new IllegalArgumentException("图片访问地址必须是有效的 HTTP 或 HTTPS 地址");
        }
    }

    public String getResourceLocation() {
        String location = publicDirectory.toUri().toASCIIString();
        return location.endsWith("/") ? location : location + "/";
    }

    public String save(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BaseException("请选择要上传的图片");
        }

        String extension = validateImage(file);
        String filename = UUID.randomUUID() + extension;
        try {
            Files.createDirectories(publicDirectory);
            Files.createDirectories(stagingDirectory);
            Path stagedFile = Files.createTempFile(stagingDirectory, "image-", ".part");
            try {
                try (InputStream input = file.getInputStream()) {
                    Files.copy(input, stagedFile, StandardCopyOption.REPLACE_EXISTING);
                }
                Files.move(stagedFile, publicDirectory.resolve(filename), StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(stagedFile);
            }
        } catch (IOException ex) {
            log.error("保存上传图片失败", ex);
            throw new BaseException(MessageConstant.UPLOAD_FAILED);
        }

        return publicBaseUrl.resolve(PUBLIC_PATH + filename).toASCIIString();
    }

    private String validateImage(MultipartFile file) {
        try (InputStream input = file.getInputStream();
             MemoryCacheImageInputStream imageInput = new MemoryCacheImageInputStream(input)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInput);
            if (!readers.hasNext()) {
                throw new BaseException("请选择 JPEG 或 PNG 图片");
            }

            ImageReader reader = readers.next();
            try {
                String extension = switch (reader.getFormatName().toUpperCase(Locale.ROOT)) {
                    case "JPEG" -> ".jpg";
                    case "PNG" -> ".png";
                    default -> throw new BaseException("请选择 JPEG 或 PNG 图片");
                };
                reader.setInput(imageInput, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > MAX_IMAGE_SIDE || height > MAX_IMAGE_SIDE
                        || (long) width * height > MAX_IMAGE_PIXELS) {
                    throw new BaseException("图片单边不能超过 4096 像素，总像素不能超过 1200 万");
                }
                reader.read(0);
                return extension;
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw new BaseException("图片无法读取，请更换后重试");
        }
    }
}

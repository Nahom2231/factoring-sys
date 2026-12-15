package com.fiep.factoring_sys.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Service
public class DocumentStorageService {

    private static final long MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024;

    private final Path uploadRoot;

    public DocumentStorageService(
            @Value("${fiep.uploads.directory:uploads}") String uploadDirectory) {
        this.uploadRoot = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    public record StoredDocument(String path, String sha256) {
    }

    public String store(MultipartFile file) {
        return storeWithHash(file).path();
    }

    public StoredDocument storeWithHash(MultipartFile file) {
        byte[] content = validateAndRead(file);
        String extension = detectExtension(content);
        if (extension == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only PDF, JPEG, and PNG files are supported.");
        }

        try {
            String sha256 = sha256Hex(content);
            Files.createDirectories(uploadRoot);
            String fileName = UUID.randomUUID() + extension;
            Path target = uploadRoot.resolve(fileName).normalize();
            if (!target.startsWith(uploadRoot)) {
                throw new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Unable to store the uploaded document.");
            }

            Files.write(
                    target,
                    content,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE);
            return new StoredDocument("uploads/" + fileName, sha256);
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to store the uploaded document.",
                    exception);
        }
    }

    public String computeSha256(MultipartFile file) {
        byte[] content = validateAndRead(file);
        if (detectExtension(content) == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only PDF, JPEG, and PNG files are supported.");
        }
        return sha256Hex(content);
    }

    public Resource load(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "No document has been uploaded.");
        }

        String normalized = storedPath.replace('\\', '/').trim();
        Path fileNameOnly = Path.of(normalized).getFileName();
        if (fileNameOnly == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Document file was not found.");
        }

        Path candidate = uploadRoot.resolve(fileNameOnly).normalize();
        if (!candidate.startsWith(uploadRoot) || !Files.exists(candidate)) {
            Path directPath = Path.of(normalized).toAbsolutePath().normalize();
            if (!directPath.startsWith(uploadRoot) || !Files.exists(directPath)) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Document file is no longer available on the server.");
            }
            candidate = directPath;
        }

        try {
            Resource resource = new UrlResource(candidate.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Document file could not be read.");
            }
            return resource;
        } catch (MalformedURLException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read stored document.",
                    exception);
        }
    }

    public MediaType detectMediaType(String storedPath) {
        if (storedPath == null) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        String lower = storedPath.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) {
            return MediaType.APPLICATION_PDF;
        }
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return MediaType.IMAGE_JPEG;
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    private byte[] validateAndRead(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Choose a non-empty PDF, JPEG, or PNG file.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Uploaded files must be 10 MB or smaller.");
        }
        try {
            byte[] content = file.getBytes();
            if (content.length > MAX_FILE_SIZE_BYTES) {
                throw new ResponseStatusException(
                        HttpStatus.PAYLOAD_TOO_LARGE,
                        "Uploaded files must be 10 MB or smaller.");
            }
            return content;
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read the uploaded document.",
                    exception);
        }
    }

    private String sha256Hex(byte[] content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private String detectExtension(byte[] content) {
        if (content.length >= 5
                && content[0] == '%'
                && content[1] == 'P'
                && content[2] == 'D'
                && content[3] == 'F'
                && content[4] == '-') {
            return ".pdf";
        }
        if (content.length >= 8
                && (content[0] & 0xff) == 0x89
                && content[1] == 'P'
                && content[2] == 'N'
                && content[3] == 'G'
                && content[4] == 0x0d
                && content[5] == 0x0a
                && content[6] == 0x1a
                && content[7] == 0x0a) {
            return ".png";
        }
        if (content.length >= 3
                && (content[0] & 0xff) == 0xff
                && (content[1] & 0xff) == 0xd8
                && (content[2] & 0xff) == 0xff) {
            return ".jpg";
        }
        return null;
    }
}

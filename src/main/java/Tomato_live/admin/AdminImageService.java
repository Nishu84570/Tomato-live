package Tomato_live.admin;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import java.net.URI;

import java.util.Base64;
import java.util.Iterator;
import java.util.Locale;

@Service
public class AdminImageService {

    private static final String JPEG_PREFIX =
            "data:image/jpeg;base64,";

    private static final int MAX_IMAGE_BYTES =
            128 * 1024;

    private static final int MAX_DIMENSION =
            512;

    private static final int MAX_URL_LENGTH =
            2048;


    // ==========================================
    // VALIDATE IMAGE OR HTTPS URL
    // ==========================================

    public String validateImage(String image) {

        if (image == null || image.isBlank()) {

            throw invalidImage();
        }

        String value = image.strip();

        if (value.startsWith(JPEG_PREFIX)) {

            return validateUploadedImage(value);
        }

        return validateImageUrl(value);
    }


    // ==========================================
    // OPTIONAL PROFILE IMAGE
    // ==========================================

    public String validateOptionalImage(String image) {

        if (image == null || image.isBlank()) {

            return null;
        }

        return validateImage(image);
    }


    // ==========================================
    // VALIDATE HTTPS IMAGE URL
    // ==========================================

    private String validateImageUrl(String value) {

        if (value.length() > MAX_URL_LENGTH) {

            throw invalidUrl();
        }

        try {

            URI uri = URI.create(value);

            if (
                    !"https".equalsIgnoreCase(uri.getScheme())

                    || uri.getHost() == null

                    || uri.getUserInfo() != null
            ) {

                throw invalidUrl();
            }

            String host = uri.getHost()
                    .toLowerCase(Locale.ROOT);

            if (
                    !host.contains(".")

                    || host.equals("localhost")

                    || host.endsWith(".localhost")

                    || host.endsWith(".local")

                    || host.endsWith(".internal")

                    || host.matches("[0-9.]+")
            ) {

                throw invalidUrl();
            }

            if (
                    uri.getPort() != -1

                    && uri.getPort() != 443
            ) {

                throw invalidUrl();
            }

            // URL is stored only.
            // Backend never downloads remote images.

            return uri.toASCIIString();

        } catch (IllegalArgumentException exception) {

            throw invalidUrl();
        }
    }


    // ==========================================
    // VALIDATE UPLOADED IMAGE
    // ==========================================

    private String validateUploadedImage(String image) {

        if (image.length() > 180000) {

            throw invalidImage();
        }

        byte[] bytes;

        try {

            bytes = Base64.getDecoder().decode(

                    image.substring(
                            JPEG_PREFIX.length()
                    )
            );

        } catch (IllegalArgumentException exception) {

            throw invalidImage();
        }


        if (
                bytes.length == 0

                || bytes.length > MAX_IMAGE_BYTES
        ) {

            throw invalidImage();
        }


        try (

                ByteArrayInputStream input =
                        new ByteArrayInputStream(bytes);

                ImageInputStream imageInput =
                        ImageIO.createImageInputStream(input);

                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()

        ) {

            if (imageInput == null) {

                throw invalidImage();
            }


            Iterator<ImageReader> readers =
                    ImageIO.getImageReaders(imageInput);

            if (!readers.hasNext()) {

                throw invalidImage();
            }


            ImageReader reader = readers.next();

            try {

                reader.setInput(
                        imageInput,
                        true,
                        true
                );


                if (
                        !"JPEG".equalsIgnoreCase(
                                reader.getFormatName()
                        )
                ) {

                    throw invalidImage();
                }


                int width = reader.getWidth(0);

                int height = reader.getHeight(0);


                if (

                        width < 1

                        || height < 1

                        || width > MAX_DIMENSION

                        || height > MAX_DIMENSION
                ) {

                    throw invalidImage();
                }


                BufferedImage decoded =
                        reader.read(0);


                if (decoded == null) {

                    throw invalidImage();
                }


                BufferedImage normalized =
                        new BufferedImage(

                                width,

                                height,

                                BufferedImage.TYPE_INT_RGB
                        );


                Graphics2D graphics =
                        normalized.createGraphics();


                try {

                    graphics.setColor(Color.WHITE);

                    graphics.fillRect(
                            0,
                            0,
                            width,
                            height
                    );

                    graphics.drawImage(

                            decoded,

                            0,

                            0,

                            null
                    );

                } finally {

                    graphics.dispose();
                }


                boolean written =
                        ImageIO.write(

                                normalized,

                                "jpg",

                                output
                        );


                if (
                        !written

                        || output.size() > MAX_IMAGE_BYTES
                ) {

                    throw invalidImage();
                }


                return JPEG_PREFIX

                        + Base64.getEncoder()
                                .encodeToString(
                                        output.toByteArray()
                                );

            } finally {

                reader.dispose();
            }

        } catch (IOException exception) {

            throw invalidImage();
        }
    }


    private ResponseStatusException invalidImage() {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                "Invalid or oversized image."
        );
    }


    private ResponseStatusException invalidUrl() {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                "Enter a valid public HTTPS image URL."
        );
    }
}
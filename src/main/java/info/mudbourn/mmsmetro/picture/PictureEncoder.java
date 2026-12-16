package info.mudbourn.mmsmetro.picture;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

final class PictureEncoder {

    private static final int MAX_SIDE = 1600;
    private static final float QUALITY = 0.9F;

    private static final int JPEG_START = 0xFFD8;
    private static final int JPEG_SCAN = 0xFFDA;
    private static final int EXIF_MARKER = 0xFFE1;
    private static final int EXIF_HEADER = 0x45786966;
    private static final int EXIF_HEADER_LENGTH = 6;
    private static final int EXIF_ENTRY_LENGTH = 12;
    private static final int EXIF_ORIENTATION = 0x0112;

    private PictureEncoder() {
    }

    static byte[] encode(Path file) throws IOException {
        try (ImageInputStream input = new MemoryCacheImageInputStream(Files.newInputStream(file))) {
            int orientation = orientation(input);
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("not a PNG or JPEG picture");
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(input);

                return write(read(reader, orientation));
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage read(ImageReader reader, int orientation) throws IOException {
        int longest = Math.max(reader.getWidth(0), reader.getHeight(0));
        int step = Math.max(1, longest / (2 * MAX_SIDE));

        ImageReadParam param = reader.getDefaultReadParam();
        param.setSourceSubsampling(
            step,
            step,
            0,
            0
        );

        BufferedImage source = reader.read(0, param);
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(sourceWidth, sourceHeight));
        int width = Math.max(1, (int) Math.round(sourceWidth * scale));
        int height = Math.max(1, (int) Math.round(sourceHeight * scale));
        boolean sideways = orientation >= 5;

        BufferedImage picture = new BufferedImage(
            sideways ? height : width,
            sideways ? width : height,
            BufferedImage.TYPE_INT_RGB
        );
        Graphics2D graphics = picture.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.transform(upright(orientation, width, height));
        graphics.drawImage(
            source,
            0,
            0,
            width,
            height,
            null
        );
        graphics.dispose();

        return picture;
    }

    private static byte[] write(BufferedImage picture) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(QUALITY);

            writer.setOutput(output);
            writer.write(
                null,
                new IIOImage(
                    picture,
                    null,
                    null
                ),
                param
            );
        } finally {
            writer.dispose();
        }

        return bytes.toByteArray();
    }

    private static AffineTransform upright(int orientation, int width, int height) {
        return switch (orientation) {
            case 2 -> new AffineTransform(
                -1,
                0,
                0,
                1,
                width,
                0
            );
            case 3 -> new AffineTransform(
                -1,
                0,
                0,
                -1,
                width,
                height
            );
            case 4 -> new AffineTransform(
                1,
                0,
                0,
                -1,
                0,
                height
            );
            case 5 -> new AffineTransform(
                0,
                1,
                1,
                0,
                0,
                0
            );
            case 6 -> new AffineTransform(
                0,
                1,
                -1,
                0,
                height,
                0
            );
            case 7 -> new AffineTransform(
                0,
                -1,
                -1,
                0,
                height,
                width
            );
            case 8 -> new AffineTransform(
                0,
                -1,
                1,
                0,
                0,
                width
            );
            default -> new AffineTransform();
        };
    }

    private static int orientation(ImageInputStream input) throws IOException {
        input.mark();

        try {
            if (input.readUnsignedShort() != JPEG_START) {
                return 1;
            }

            int marker = input.readUnsignedShort();
            while (marker > 0xFF00 && marker != JPEG_SCAN) {
                byte[] segment = new byte[input.readUnsignedShort() - 2];
                input.readFully(segment);

                if (marker == EXIF_MARKER
                    && segment.length > EXIF_HEADER_LENGTH
                    && ByteBuffer.wrap(segment).getInt() == EXIF_HEADER) {
                    return orientation(ByteBuffer.wrap(segment, EXIF_HEADER_LENGTH, segment.length - EXIF_HEADER_LENGTH).slice());
                }

                marker = input.readUnsignedShort();
            }
        } catch (EOFException | RuntimeException e) {
            return 1;
        } finally {
            input.reset();
        }

        return 1;
    }

    private static int orientation(ByteBuffer exif) {
        exif.order(exif.get(0) == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);

        int directory = exif.getInt(4);
        int entries = Short.toUnsignedInt(exif.getShort(directory));
        for (int i = 0; i < entries; i++) {
            int entry = directory + 2 + i * EXIF_ENTRY_LENGTH;
            if (Short.toUnsignedInt(exif.getShort(entry)) == EXIF_ORIENTATION) {
                return exif.getShort(entry + 8);
            }
        }

        return 1;
    }
}

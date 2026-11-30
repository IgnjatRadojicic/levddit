package com.levi9.reddit.post.entity;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;

/**
 * Real, decodable images for tests, built in memory, plus the metadata a phone would add to them. Uploads are
 * decoded since issue 135, so a few magic bytes no longer pass as an image.
 */
public final class TestImages {
    /** The camera make written into {@link #withExif} metadata; must not survive an upload. */
    public static final String CAMERA_MAKE = "SpyPhone";

    private TestImages() {
    }

    public static byte[] png(int width, int height) {
        return write(solid(width, height, BufferedImage.TYPE_INT_RGB), "png");
    }

    public static byte[] jpeg(int width, int height) {
        return write(solid(width, height, BufferedImage.TYPE_3BYTE_BGR), "jpeg");
    }

    /** Four coloured quadrants, to see where each corner ends up: red, blue on top; green, yellow below. */
    public static byte[] quadrantsJpeg(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = image.createGraphics();
        int halfW = width / 2;
        int halfH = height / 2;
        g.setColor(Color.RED);
        g.fillRect(0, 0, halfW, halfH);
        g.setColor(Color.BLUE);
        g.fillRect(halfW, 0, width - halfW, halfH);
        g.setColor(Color.GREEN);
        g.fillRect(0, halfH, halfW, height - halfH);
        g.setColor(Color.YELLOW);
        g.fillRect(halfW, halfH, width - halfW, height - halfH);
        g.dispose();
        return write(image, "jpeg");
    }

    /** A PNG whose top-left pixel is fully transparent. */
    public static byte[] pngWithTransparentCorner(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, 0xFF336699);
            }
        }
        image.setRGB(0, 0, 0x00000000);
        return write(image, "png");
    }

    public static BufferedImage decode(byte[] content) {
        try {
            return ImageIO.read(new ByteArrayInputStream(content));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Adds what a phone writes into a photo: an EXIF block (APP1 segment) with the camera make, the given
     * orientation and a GPS latitude. Placed after the JFIF header that ImageIO writes.
     */
    public static byte[] withExif(byte[] jpeg, int orientation) {
        byte[] tiff = exifTiff(orientation);
        ByteBuffer segment = ByteBuffer.allocate(4 + 6 + tiff.length);
        segment.put((byte) 0xFF).put((byte) 0xE1).putShort((short) (2 + 6 + tiff.length));
        segment.put("Exif\0\0".getBytes(StandardCharsets.US_ASCII)).put(tiff);
        int app0Length = ((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF);
        return insert(jpeg, 4 + app0Length, segment.array());
    }

    /** Adds a PNG text chunk ({@code tEXt}) right after the header chunk, as image editors do. */
    public static byte[] withPngText(byte[] png, String keyword, String text) {
        byte[] data = (keyword + "\0" + text).getBytes(StandardCharsets.ISO_8859_1);
        return insert(png, 33, chunk("tEXt", data)); // 8 bytes signature + 25 bytes IHDR chunk
    }

    /** Rewrites a PNG's header to declare other dimensions; the pixel data no longer matches, which is the point. */
    public static byte[] withPngDimensions(byte[] png, int width, int height) {
        return withPngHeader(png, width, height, png[24], png[25]);
    }

    /**
     * Rewrites a PNG's header: dimensions, bit depth and colour type (6 is RGBA). Only the header is meant to be
     * read; decoding the pixels would fail.
     */
    public static byte[] withPngHeader(byte[] png, int width, int height, int bitDepth, int colourType) {
        byte[] ihdrData = new byte[13];
        System.arraycopy(png, 16, ihdrData, 0, 13);
        ByteBuffer.wrap(ihdrData).putInt(0, width).putInt(4, height).put(8, (byte) bitDepth).put(9, (byte) colourType);
        byte[] result = png.clone();
        System.arraycopy(chunk("IHDR", ihdrData), 0, result, 8, 25);
        return result;
    }

    public static boolean contains(byte[] haystack, String needle) {
        return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
    }

    private static BufferedImage solid(int width, int height, int type) {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(0x33, 0x66, 0x99));
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    private static byte[] write(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(image, format, out)) {
                throw new IllegalStateException("No ImageIO writer for " + format);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * A big-endian TIFF structure as EXIF uses it: IFD0 with Make, Orientation and a pointer to a GPS IFD that
     * holds latitude 44° 49' N.
     */
    private static byte[] exifTiff(int orientation) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            byte[] make = (CAMERA_MAKE + "\0").getBytes(StandardCharsets.US_ASCII);
            int ifd0 = 8;
            int makeOffset = ifd0 + 2 + 3 * 12 + 4;
            int gpsIfd = makeOffset + make.length + (make.length % 2); // word aligned
            int latitudeOffset = gpsIfd + 2 + 2 * 12 + 4;

            out.writeBytes("MM");
            out.writeShort(42);
            out.writeInt(ifd0);
            // IFD0: tag, type, count, value or offset
            out.writeShort(3);
            entry(out, 0x010F, 2, make.length, makeOffset);              // Make, ASCII
            out.writeShort(0x0112);                                       // Orientation, SHORT, value inline
            out.writeShort(3);
            out.writeInt(1);
            out.writeShort(orientation);
            out.writeShort(0);
            entry(out, 0x8825, 4, 1, gpsIfd);                            // GPS IFD pointer, LONG
            out.writeInt(0);                                              // no next IFD
            out.write(make);
            if (make.length % 2 != 0) {
                out.writeByte(0);
            }
            // GPS IFD
            out.writeShort(2);
            out.writeShort(0x0001);                                       // GPSLatitudeRef, ASCII "N", inline
            out.writeShort(2);
            out.writeInt(2);
            out.writeBytes("N\0\0\0");
            entry(out, 0x0002, 5, 3, latitudeOffset);                    // GPSLatitude, 3 RATIONALs
            out.writeInt(0);
            for (int value : new int[] {44, 49, 0}) {
                out.writeInt(value);
                out.writeInt(1);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void entry(DataOutputStream out, int tag, int type, int count, int valueOrOffset)
            throws IOException {
        out.writeShort(tag);
        out.writeShort(type);
        out.writeInt(count);
        out.writeInt(valueOrOffset);
    }

    private static byte[] chunk(String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        return ByteBuffer.allocate(12 + data.length)
                .putInt(data.length).put(typeBytes).put(data).putInt((int) crc.getValue())
                .array();
    }

    private static byte[] insert(byte[] original, int at, byte[] extra) {
        byte[] result = new byte[original.length + extra.length];
        System.arraycopy(original, 0, result, 0, at);
        System.arraycopy(extra, 0, result, at, extra.length);
        System.arraycopy(original, at, result, at + extra.length, original.length - at);
        return result;
    }
}

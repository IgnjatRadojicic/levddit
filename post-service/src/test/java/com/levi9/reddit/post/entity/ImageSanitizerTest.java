package com.levi9.reddit.post.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.GpsDirectory;
import com.levi9.reddit.post.exception.ImageDimensionsTooLargeException;
import com.levi9.reddit.post.exception.UnsupportedImageTypeException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ImageSanitizerTest {

    @Test
    void reencode_jpegWithGpsAndCamera_comesOutWithoutAnyExif() throws Exception {
        byte[] upload = TestImages.withExif(TestImages.jpeg(16, 12), 1);
        assertThat(metadataOf(upload).getFirstDirectoryOfType(GpsDirectory.class))
                .as("the fixture really carries a GPS position").isNotNull();

        byte[] stored = ImageSanitizer.reencode(upload, ImageType.JPEG, 1);

        Metadata metadata = metadataOf(stored);
        assertThat(metadata.getFirstDirectoryOfType(GpsDirectory.class)).isNull();
        assertThat(metadata.getFirstDirectoryOfType(ExifIFD0Directory.class)).isNull();
        assertThat(TestImages.contains(stored, TestImages.CAMERA_MAKE)).isFalse();
        assertThat(TestImages.contains(stored, "Exif")).isFalse();
        assertThat(ImageType.detect(stored)).contains(ImageType.JPEG);
        BufferedImage image = TestImages.decode(stored);
        assertThat(image.getWidth()).isEqualTo(16);
        assertThat(image.getHeight()).isEqualTo(12);
    }

    @Test
    void reencode_pngWithTextChunk_comesOutWithoutIt() {
        byte[] upload = TestImages.withPngText(TestImages.png(16, 12), "Location", "Home address");
        assertThat(TestImages.contains(upload, "Home address")).as("fixture").isTrue();

        byte[] stored = ImageSanitizer.reencode(upload, ImageType.PNG, 1);

        assertThat(TestImages.contains(stored, "Home address")).isFalse();
        assertThat(TestImages.contains(stored, "tEXt")).isFalse();
        assertThat(ImageType.detect(stored)).contains(ImageType.PNG);
        assertThat(TestImages.decode(stored).getWidth()).isEqualTo(16);
    }

    @Test
    void reencode_pngWithTransparency_keepsIt() {
        byte[] stored = ImageSanitizer.reencode(TestImages.pngWithTransparentCorner(4, 4), ImageType.PNG, 1);

        BufferedImage image = TestImages.decode(stored);
        assertThat(image.getRGB(0, 0) >>> 24).as("alpha of the transparent pixel").isZero();
        assertThat(image.getRGB(1, 1)).isEqualTo(0xFF336699);
    }

    /**
     * The stored picture is 40 x 20 with red, blue on top and green, yellow below. Each EXIF orientation says how
     * to turn it for display; after re-encoding, the pixels must already be turned that way.
     */
    @ParameterizedTest(name = "orientation {0}")
    @CsvSource({
            // orientation, width, height, top-left, top-right, bottom-left, bottom-right
            "1, 40, 20, R, B, G, Y",
            "2, 40, 20, B, R, Y, G",
            "3, 40, 20, Y, G, B, R",
            "4, 40, 20, G, Y, R, B",
            "5, 20, 40, R, G, B, Y",
            "6, 20, 40, G, R, Y, B",
            "7, 20, 40, Y, B, G, R",
            "8, 20, 40, B, Y, R, G"})
    void reencode_turnsThePhotoUprightByItsExifOrientation(
            int orientation, int width, int height, char topLeft, char topRight, char bottomLeft, char bottomRight) {
        byte[] upload = TestImages.withExif(TestImages.quadrantsJpeg(40, 20), orientation);

        BufferedImage image = TestImages.decode(ImageSanitizer.reencode(upload, ImageType.JPEG, 1));

        assertThat(image.getWidth()).isEqualTo(width);
        assertThat(image.getHeight()).isEqualTo(height);
        int inset = 3; // away from the edges between quadrants, where JPEG blurs colours
        assertThat(colourAt(image, inset, inset)).isEqualTo(topLeft);
        assertThat(colourAt(image, width - 1 - inset, inset)).isEqualTo(topRight);
        assertThat(colourAt(image, inset, height - 1 - inset)).isEqualTo(bottomLeft);
        assertThat(colourAt(image, width - 1 - inset, height - 1 - inset)).isEqualTo(bottomRight);
    }

    @Test
    void reencode_invalidOrientationValue_keepsThePhotoAsStored() {
        byte[] upload = TestImages.withExif(TestImages.quadrantsJpeg(40, 20), 99);

        BufferedImage image = TestImages.decode(ImageSanitizer.reencode(upload, ImageType.JPEG, 1));

        assertThat(image.getWidth()).isEqualTo(40);
        assertThat(colourAt(image, 3, 3)).isEqualTo('R');
    }

    @Test
    void reencode_onlyTheMagicBytes_isRejected() {
        byte[] pngMagicThenGarbage = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0x0D, 'I', 'H'};
        byte[] jpegMagicThenGarbage = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F'};

        assertThatThrownBy(() -> ImageSanitizer.reencode(pngMagicThenGarbage, ImageType.PNG, 2))
                .isInstanceOf(UnsupportedImageTypeException.class)
                .hasMessageContaining("Image 2");
        assertThatThrownBy(() -> ImageSanitizer.reencode(jpegMagicThenGarbage, ImageType.JPEG, 1))
                .isInstanceOf(UnsupportedImageTypeException.class);
    }

    @Test
    void reencode_truncatedFile_isRejected() {
        byte[] png = TestImages.png(64, 64);
        byte[] truncated = Arrays.copyOf(png, png.length / 2);

        assertThatThrownBy(() -> ImageSanitizer.reencode(truncated, ImageType.PNG, 1))
                .isInstanceOf(UnsupportedImageTypeException.class);
    }

    @Test
    void reencode_moreThanMaxPixels_isRejectedBeforeDecoding() {
        // 6000 x 4001 is just over 24 MP; the file itself is tiny, so only the header check can catch it
        byte[] justOver = TestImages.withPngDimensions(TestImages.png(1, 1), 6000, 4001);
        byte[] bomb = TestImages.withPngDimensions(TestImages.png(1, 1), 50_000, 50_000);

        assertThatThrownBy(() -> ImageSanitizer.reencode(justOver, ImageType.PNG, 3))
                .isInstanceOf(ImageDimensionsTooLargeException.class)
                .hasMessage("Image 3 has more than 24 megapixels");
        assertThatThrownBy(() -> ImageSanitizer.reencode(bomb, ImageType.PNG, 1))
                .isInstanceOf(ImageDimensionsTooLargeException.class);
    }

    private static Metadata metadataOf(byte[] content) throws Exception {
        return ImageMetadataReader.readMetadata(new ByteArrayInputStream(content), content.length);
    }

    /** The nearest of the four quadrant colours: R, B, G or Y. */
    private static char colourAt(BufferedImage image, int x, int y) {
        int rgb = image.getRGB(x, y);
        boolean red = ((rgb >> 16) & 0xFF) > 128;
        boolean green = ((rgb >> 8) & 0xFF) > 128;
        boolean blue = (rgb & 0xFF) > 128;
        if (red && green) {
            return 'Y';
        }
        if (red) {
            return 'R';
        }
        if (green) {
            return 'G';
        }
        return blue ? 'B' : '?';
    }
}

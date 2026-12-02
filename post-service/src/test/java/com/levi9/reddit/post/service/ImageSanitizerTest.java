package com.levi9.reddit.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.GpsDirectory;
import com.levi9.reddit.post.entity.ImageType;
import com.levi9.reddit.post.entity.ImageUpload;
import com.levi9.reddit.post.entity.TestImages;
import com.levi9.reddit.post.exception.ImageDimensionsTooLargeException;
import com.levi9.reddit.post.exception.UnsupportedImageTypeException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ImageSanitizerTest {

    private final ImageSanitizer sanitizer = new ImageSanitizer();

    @Test
    void reencode_jpegWithGpsAndCamera_comesOutWithoutAnyExif() throws Exception {
        byte[] upload = TestImages.withExif(TestImages.jpeg(16, 12), 1);
        assertThat(metadataOf(upload).getFirstDirectoryOfType(GpsDirectory.class))
                .as("the fixture really carries a GPS position").isNotNull();

        byte[] stored = sanitizer.reencode(upload, ImageType.JPEG, 1);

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

        byte[] stored = sanitizer.reencode(upload, ImageType.PNG, 1);

        assertThat(TestImages.contains(stored, "Home address")).isFalse();
        assertThat(TestImages.contains(stored, "tEXt")).isFalse();
        assertThat(ImageType.detect(stored)).contains(ImageType.PNG);
        assertThat(TestImages.decode(stored).getWidth()).isEqualTo(16);
    }

    @Test
    void reencode_pngWithTransparency_keepsIt() {
        byte[] stored = sanitizer.reencode(TestImages.pngWithTransparentCorner(4, 4), ImageType.PNG, 1);

        BufferedImage image = TestImages.decode(stored);
        assertThat(image.getRGB(0, 0) >>> 24).as("alpha of the transparent pixel").isZero();
        assertThat(image.getRGB(1, 1)).isEqualTo(0xFF336699);
    }

    @Test
    void preview_isBoundedWithoutUpscalingAndKeepsTransparency() {
        SanitizedImage large = sanitizer.process(TestImages.png(1920, 1200), ImageType.PNG, 1);
        BufferedImage preview = TestImages.decode(large.preview());
        assertThat(preview.getWidth()).isEqualTo(960);
        assertThat(preview.getHeight()).isEqualTo(600);
        assertThat(TestImages.decode(large.original()).getWidth()).isEqualTo(1920);

        SanitizedImage small = sanitizer.process(TestImages.pngWithTransparentCorner(4, 4), ImageType.PNG, 1);
        BufferedImage transparent = TestImages.decode(small.preview());
        assertThat(transparent.getWidth()).isEqualTo(4);
        assertThat(transparent.getHeight()).isEqualTo(4);
        assertThat(transparent.getRGB(0, 0) >>> 24).isZero();
    }

    @Test
    void preview_keepsTransparencyWhenScaled() {
        byte[] upload = TestImages.pngWithTransparentCorner(1200, 1200);
        BufferedImage preview = TestImages.decode(sanitizer.process(upload, ImageType.PNG, 1).preview());
        assertThat(preview.getWidth()).isEqualTo(960);
        assertThat(preview.getColorModel().hasAlpha()).isTrue();
        assertThat(preview.getRGB(0, 0) >>> 24).isLessThan(255);
    }

    @Test
    void preview_appliesOrientationBeforeResizing() {
        byte[] upload = TestImages.withExif(TestImages.jpeg(1200, 600), 6);
        BufferedImage preview = TestImages.decode(sanitizer.process(upload, ImageType.JPEG, 1).preview());
        assertThat(preview.getWidth()).isEqualTo(480);
        assertThat(preview.getHeight()).isEqualTo(960);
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

        BufferedImage image = TestImages.decode(sanitizer.reencode(upload, ImageType.JPEG, 1));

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

        BufferedImage image = TestImages.decode(sanitizer.reencode(upload, ImageType.JPEG, 1));

        assertThat(image.getWidth()).isEqualTo(40);
        assertThat(colourAt(image, 3, 3)).isEqualTo('R');
    }

    @Test
    void reencode_onlyTheMagicBytes_isRejected() {
        byte[] pngMagicThenGarbage = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0x0D, 'I', 'H'};
        byte[] jpegMagicThenGarbage = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F'};

        assertThatThrownBy(() -> sanitizer.reencode(pngMagicThenGarbage, ImageType.PNG, 2))
                .isInstanceOf(UnsupportedImageTypeException.class)
                .hasMessageContaining("Image 2");
        assertThatThrownBy(() -> sanitizer.reencode(jpegMagicThenGarbage, ImageType.JPEG, 1))
                .isInstanceOf(UnsupportedImageTypeException.class);
    }

    @Test
    void reencode_truncatedFile_isRejected() {
        byte[] png = TestImages.png(64, 64);
        byte[] truncated = Arrays.copyOf(png, png.length / 2);

        assertThatThrownBy(() -> sanitizer.reencode(truncated, ImageType.PNG, 1))
                .isInstanceOf(UnsupportedImageTypeException.class);
    }

    @Test
    void reencode_moreThanMaxPixels_isRejectedBeforeDecoding() {
        // 6000 x 4001 is just over 24 MP; the file itself is tiny, so only the header check can catch it
        byte[] justOver = TestImages.withPngDimensions(TestImages.png(1, 1), 6000, 4001);
        byte[] bomb = TestImages.withPngDimensions(TestImages.png(1, 1), 50_000, 50_000);

        assertThatThrownBy(() -> sanitizer.reencode(justOver, ImageType.PNG, 3))
                .isInstanceOf(ImageDimensionsTooLargeException.class)
                .hasMessage("Image 3 has too many pixels to process");
        assertThatThrownBy(() -> sanitizer.reencode(bomb, ImageType.PNG, 1))
                .isInstanceOf(ImageDimensionsTooLargeException.class);
    }

    @Test
    void reencode_sixteenBitImageOverTheMemoryBudget_isRejectedBeforeDecoding() {
        // 4500 x 4500 is under the pixel cap, but 16-bit RGBA takes 8 bytes a pixel: about 155 MB decoded
        byte[] deep = TestImages.withPngHeader(TestImages.png(1, 1), 4500, 4500, 16, 6);
        // the same size at 8 bits a channel fits (about 77 MB), so it gets past the check and fails on the
        // made-up pixel data instead
        byte[] shallow = TestImages.withPngHeader(TestImages.png(1, 1), 4500, 4500, 8, 6);

        assertThatThrownBy(() -> sanitizer.reencode(deep, ImageType.PNG, 1))
                .isInstanceOf(ImageDimensionsTooLargeException.class);
        assertThatThrownBy(() -> sanitizer.reencode(shallow, ImageType.PNG, 1))
                .isInstanceOf(UnsupportedImageTypeException.class);
    }

    /** A permit that leaked on a rejected image would block every later upload once all are gone. */
    @Test
    void rejectedImages_giveTheirPermitBack() {
        byte[] garbage = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0x0D, 'I', 'H'};
        byte[] bomb = TestImages.withPngDimensions(TestImages.png(1, 1), 50_000, 50_000);

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            for (int i = 0; i < ImageSanitizer.MAX_CONCURRENT + 1; i++) {
                assertThatThrownBy(() -> sanitizer.reencode(garbage, ImageType.PNG, 1))
                        .isInstanceOf(UnsupportedImageTypeException.class);
                assertThatThrownBy(() -> sanitizer.reencode(bomb, ImageType.PNG, 1))
                        .isInstanceOf(ImageDimensionsTooLargeException.class);
            }
            assertThat(sanitizer.reencode(TestImages.png(4, 4), ImageType.PNG, 1)).isNotEmpty();
        });
    }

    @Test
    void sanitize_keepsOrderAndTypes_andNamesTheFailingPosition() {
        List<SanitizedImage> clean = sanitizer.sanitize(List.of(
                new ImageUpload(TestImages.png(4, 4), ImageType.PNG),
                new ImageUpload(TestImages.withExif(TestImages.jpeg(4, 4), 1), ImageType.JPEG)));

        assertThat(clean).extracting(SanitizedImage::type).containsExactly(ImageType.PNG, ImageType.JPEG);
        assertThat(TestImages.contains(clean.get(1).original(), TestImages.CAMERA_MAKE)).isFalse();

        byte[] truncated = Arrays.copyOf(TestImages.png(64, 64), 40);
        assertThatThrownBy(() -> sanitizer.sanitize(List.of(
                        new ImageUpload(TestImages.png(4, 4), ImageType.PNG),
                        new ImageUpload(truncated, ImageType.PNG))))
                .isInstanceOf(UnsupportedImageTypeException.class)
                .hasMessageContaining("Image 2");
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

package org.geysermc.hydraulic.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import team.unnamed.creative.base.Writable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Utility class for images.
 */
public class ImageUtil {
    /**
     * Reads an image from the given data.
     *
     * @param data the image data, EG a texture
     * @return the image, or null if it couldn't be read
     */
    @Nullable
    public static BufferedImage read(@NotNull Writable data) {
        try {
            return ImageIO.read(new ByteArrayInputStream(data.toByteArray()));
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Works out how the given image uses transparency.
     * <p>
     * An image only counts as translucent if at least a quarter of its visible pixels
     * are semi-transparent, so a few anti-aliased edges don't make a cutout texture translucent.
     *
     * @param data the image data, EG a texture
     * @return the transparency of the image
     */
    @NotNull
    public static Transparency transparency(@NotNull Writable data) {
        BufferedImage image = read(data);
        if (image == null || !image.getColorModel().hasAlpha()) {
            return Transparency.OPAQUE;
        }

        int visible = 0;
        int semiTransparent = 0;
        boolean transparent = false;
        // One bulk read instead of getRGB per pixel, which looks up the colour model every call
        int width = image.getWidth();
        for (int argb : image.getRGB(0, 0, width, image.getHeight(), null, 0, width)) {
            int alpha = argb >>> 24;
            if (alpha == 0) {
                transparent = true;
                continue;
            }

            visible++;
            if (alpha < 255) {
                semiTransparent++;
            }
        }

        if (semiTransparent > 0 && semiTransparent * 4 >= visible) {
            return Transparency.TRANSLUCENT;
        }

        return transparent || semiTransparent > 0 ? Transparency.CUTOUT : Transparency.OPAQUE;
    }

    public enum Transparency {
        /**
         * Every pixel is fully opaque.
         */
        OPAQUE,
        /**
         * Pixels are either fully opaque or fully transparent, EG leaves or plants.
         */
        CUTOUT,
        /**
         * Pixels are semi-transparent, EG stained glass or ice.
         */
        TRANSLUCENT
    }
}

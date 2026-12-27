package vantaCore.application.file.domain.vo;

import java.util.Locale;
import java.util.Set;

/**
 * Raster image types that are safe to accept for publicly served images (USER_AVATAR/EDITOR_IMAGE)
 * and to serve inline. Deliberately an allowlist rather than "image/*": the content type is
 * client-supplied, and types like image/svg+xml can carry script that runs in our origin when the
 * file URL is opened directly.
 */
public final class InlineImageContentType {

    private static final Set<String> ALLOWED = Set.of(
        "image/png",
        "image/jpeg",
        "image/gif",
        "image/webp",
        "image/avif"
    );

    private InlineImageContentType() {
    }

    public static boolean isAllowed(String contentType) {
        if (contentType == null) {
            return false;
        }

        String essence = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);

        return ALLOWED.contains(essence);
    }
}

package com.cmein.exif;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What one photo is carrying, read with {@link ExifInterface} from the platform.
 *
 * <p>Nothing here is a guess. A row appears only when the tag is actually in
 * the file, so an empty group means the photo really does not carry that.
 */
final class ExifReport {

    /** One labelled value, as it will be shown. */
    static final class Fact {
        final String label;
        final String value;
        /** Digits go in a monospaced face so they do not jump as they change. */
        final boolean mono;

        Fact(String label, String value, boolean mono) {
            this.label = label;
            this.value = value;
            this.mono = mono;
        }
    }

    /** A set of facts that answer one question about the photo. */
    static final class Group {
        final String title;
        final int icon;
        /** True when this group is about the person rather than the picture. */
        final boolean personal;
        final List<Fact> facts = new ArrayList<Fact>();

        Group(String title, int icon, boolean personal) {
            this.title = title;
            this.icon = icon;
            this.personal = personal;
        }
    }

    /**
     * The lens and body tags that only androidx names. Passing the EXIF tag
     * name straight through costs nothing: a platform build that does not know
     * the tag answers null, and one that learns it starts showing the row.
     */
    private static final String TAG_LENS_MAKE = "LensMake";
    private static final String TAG_LENS_MODEL = "LensModel";
    private static final String TAG_LENS_SERIAL = "LensSerialNumber";
    private static final String TAG_BODY_SERIAL = "BodySerialNumber";
    private static final String TAG_OWNER_NAME = "CameraOwnerName";

    /**
     * Every tag this app looks for, which is what the count on screen means.
     *
     * <p>Four tags are deliberately missing: ImageWidth, ImageLength,
     * Orientation and LightSource. The platform reports all four for a JPEG
     * that has no EXIF block whatsoever, the first two read out of the
     * start-of-frame marker and the other two as defaults. A copy with every
     * trace of metadata stripped out of it still answers those four, as a
     * byte-level look at one confirms, so counting them would mean a clean file
     * reading as "4 tags" and the check in {@link Scrubber} never passing.
     */
    private static final String[] ALL_TAGS = {
            ExifInterface.TAG_APERTURE_VALUE, ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_BITS_PER_SAMPLE, ExifInterface.TAG_BRIGHTNESS_VALUE,
            ExifInterface.TAG_CFA_PATTERN, ExifInterface.TAG_COLOR_SPACE,
            ExifInterface.TAG_COMPONENTS_CONFIGURATION,
            ExifInterface.TAG_COMPRESSED_BITS_PER_PIXEL, ExifInterface.TAG_COMPRESSION,
            ExifInterface.TAG_CONTRAST, ExifInterface.TAG_COPYRIGHT,
            ExifInterface.TAG_CUSTOM_RENDERED, ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DEVICE_SETTING_DESCRIPTION,
            ExifInterface.TAG_DIGITAL_ZOOM_RATIO, ExifInterface.TAG_EXIF_VERSION,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE, ExifInterface.TAG_EXPOSURE_INDEX,
            ExifInterface.TAG_EXPOSURE_MODE, ExifInterface.TAG_EXPOSURE_PROGRAM,
            ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_FILE_SOURCE,
            ExifInterface.TAG_FLASH, ExifInterface.TAG_FLASHPIX_VERSION,
            ExifInterface.TAG_FLASH_ENERGY, ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_FOCAL_PLANE_RESOLUTION_UNIT,
            ExifInterface.TAG_FOCAL_PLANE_X_RESOLUTION,
            ExifInterface.TAG_FOCAL_PLANE_Y_RESOLUTION, ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_GAIN_CONTROL, ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_AREA_INFORMATION,
            ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_DEST_BEARING,
            ExifInterface.TAG_GPS_DEST_BEARING_REF, ExifInterface.TAG_GPS_DEST_DISTANCE,
            ExifInterface.TAG_GPS_DEST_DISTANCE_REF, ExifInterface.TAG_GPS_DEST_LATITUDE,
            ExifInterface.TAG_GPS_DEST_LATITUDE_REF, ExifInterface.TAG_GPS_DEST_LONGITUDE,
            ExifInterface.TAG_GPS_DEST_LONGITUDE_REF, ExifInterface.TAG_GPS_DIFFERENTIAL,
            ExifInterface.TAG_GPS_DOP, ExifInterface.TAG_GPS_IMG_DIRECTION,
            ExifInterface.TAG_GPS_IMG_DIRECTION_REF, ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_MAP_DATUM,
            ExifInterface.TAG_GPS_MEASURE_MODE, ExifInterface.TAG_GPS_PROCESSING_METHOD,
            ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_SPEED,
            ExifInterface.TAG_GPS_SPEED_REF, ExifInterface.TAG_GPS_STATUS,
            ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_TRACK,
            ExifInterface.TAG_GPS_TRACK_REF, ExifInterface.TAG_GPS_VERSION_ID,
            ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_IMAGE_UNIQUE_ID,
            ExifInterface.TAG_INTEROPERABILITY_INDEX, ExifInterface.TAG_ISO_SPEED_RATINGS,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MAKER_NOTE, ExifInterface.TAG_MAX_APERTURE_VALUE,
            ExifInterface.TAG_METERING_MODE, ExifInterface.TAG_MODEL,
            ExifInterface.TAG_OECF, ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_OFFSET_TIME_DIGITIZED, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_PHOTOMETRIC_INTERPRETATION,
            ExifInterface.TAG_PIXEL_X_DIMENSION, ExifInterface.TAG_PIXEL_Y_DIMENSION,
            ExifInterface.TAG_PLANAR_CONFIGURATION, ExifInterface.TAG_PRIMARY_CHROMATICITIES,
            ExifInterface.TAG_REFERENCE_BLACK_WHITE, ExifInterface.TAG_RELATED_SOUND_FILE,
            ExifInterface.TAG_RESOLUTION_UNIT, ExifInterface.TAG_ROWS_PER_STRIP,
            ExifInterface.TAG_SAMPLES_PER_PIXEL, ExifInterface.TAG_SATURATION,
            ExifInterface.TAG_SCENE_CAPTURE_TYPE, ExifInterface.TAG_SCENE_TYPE,
            ExifInterface.TAG_SENSING_METHOD, ExifInterface.TAG_SHARPNESS,
            ExifInterface.TAG_SHUTTER_SPEED_VALUE, ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_SPATIAL_FREQUENCY_RESPONSE,
            ExifInterface.TAG_SPECTRAL_SENSITIVITY, ExifInterface.TAG_SUBJECT_AREA,
            ExifInterface.TAG_SUBJECT_DISTANCE, ExifInterface.TAG_SUBJECT_DISTANCE_RANGE,
            ExifInterface.TAG_SUBJECT_LOCATION, ExifInterface.TAG_SUBSEC_TIME,
            ExifInterface.TAG_SUBSEC_TIME_DIGITIZED, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            ExifInterface.TAG_THUMBNAIL_IMAGE_LENGTH, ExifInterface.TAG_THUMBNAIL_IMAGE_WIDTH,
            ExifInterface.TAG_THUMBNAIL_ORIENTATION, ExifInterface.TAG_TRANSFER_FUNCTION,
            ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_WHITE_POINT, ExifInterface.TAG_XMP,
            ExifInterface.TAG_X_RESOLUTION, ExifInterface.TAG_Y_CB_CR_COEFFICIENTS,
            ExifInterface.TAG_Y_CB_CR_POSITIONING, ExifInterface.TAG_Y_CB_CR_SUB_SAMPLING,
            ExifInterface.TAG_Y_RESOLUTION,
            TAG_LENS_MAKE, TAG_LENS_MODEL, TAG_LENS_SERIAL, TAG_BODY_SERIAL, TAG_OWNER_NAME,
    };

    final List<Group> groups = new ArrayList<Group>();
    final String displayName;
    final long bytes;
    final String kind;
    final int width, height;
    /** Decimal degrees, or null when there is no position to show. */
    final double[] position;
    /**
     * True when the file holds a position but Android handed it over as zeros.
     *
     * <p>Under scoped storage the system redacts the GPS tags of a photo in
     * shared storage for any app that has not been granted
     * ACCESS_MEDIA_LOCATION, which is a runtime location permission. This app
     * asks for no permissions at all, so it gets the zeros. The coordinates are
     * still in the file, which is exactly why the copy is worth writing.
     */
    final boolean positionHidden;
    /** The moment the shutter opened, as the file states it, or null. */
    final String takenAt;
    /** Make and model together, or null. */
    final String device;
    /** How many of the tags above are present. */
    final int tagCount;

    private ExifReport(Context ctx, Uri uri) throws IOException {
        displayName = nameOf(ctx, uri);
        bytes = sizeOf(ctx, uri);

        ExifInterface exif = openExif(ctx, uri);
        int found = 0;
        for (String tag : ALL_TAGS) {
            if (exif.getAttribute(tag) != null) {
                found++;
            }
        }
        tagCount = found;

        double[] read = positionOf(exif);
        // Null Island, to six decimal places, in a photograph: that is the
        // system blanking the tags, not a boat in the Atlantic.
        positionHidden = read != null && read[0] == 0 && read[1] == 0;
        position = positionHidden ? null : read;
        takenAt = first(exif, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME);
        device = join(exif.getAttribute(ExifInterface.TAG_MAKE),
                exif.getAttribute(ExifInterface.TAG_MODEL));

        int[] pixels = dimensions(ctx, uri, exif);
        width = pixels[0];
        height = pixels[1];
        kind = pixels[2] == 1 ? "JPEG" : pixels[2] == 2 ? "PNG" : "Image";

        addLocation(exif);
        addTime(exif);
        addDevice(exif);
        addCamera(exif);
        addOther(exif);
    }

    static ExifReport read(Context ctx, Uri uri) throws IOException {
        return new ExifReport(ctx, uri);
    }

    /**
     * The first tag of the ones above that is present, or null when none is.
     * Used to check a written copy before anyone is told it came out clean.
     */
    static String firstTagPresent(ExifInterface exif) {
        for (String tag : ALL_TAGS) {
            if (exif.getAttribute(tag) != null) {
                return tag;
            }
        }
        return null;
    }

    /** True when the file carries something that points at a person or a place. */
    boolean carriesPersonalData() {
        for (Group group : groups) {
            if (group.personal && !group.facts.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** The position as it is shown: six decimals, which is about house level. */
    String positionLine() {
        if (position == null) {
            return null;
        }
        return String.format(Locale.US, "%.6f, %.6f", position[0], position[1]);
    }

    // --- the groups ----------------------------------------------------------

    private void addLocation(ExifInterface exif) {
        Group g = new Group("Where it was taken", R.drawable.ic_location, true);
        if (positionHidden) {
            // Every number in the GPS block comes back as a zero, so showing
            // the rest of them would just be five more lies in a row.
            g.facts.add(new Fact("Coordinates", "In the file, hidden from this app", false));
            g.facts.add(new Fact("Tags", "GPS tags are present and will be removed", false));
            groups.add(g);
            return;
        }
        if (position != null) {
            g.facts.add(new Fact("Latitude", String.format(Locale.US, "%.6f", position[0]), true));
            g.facts.add(new Fact("Longitude", String.format(Locale.US, "%.6f", position[1]), true));
        }
        double altitude = exif.getAltitude(Double.NaN);
        if (!Double.isNaN(altitude)) {
            g.facts.add(new Fact("Altitude",
                    String.format(Locale.US, "%.1f m", altitude), true));
        }
        String gpsDate = exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP);
        String gpsTime = exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP);
        if (gpsDate != null || gpsTime != null) {
            g.facts.add(new Fact("Satellite clock (UTC)",
                    join(gpsDate, gpsTime), true));
        }
        add(g, "Facing", degrees(exif, ExifInterface.TAG_GPS_IMG_DIRECTION), true);
        add(g, "Speed", exif.getAttribute(ExifInterface.TAG_GPS_SPEED) == null ? null
                : String.format(Locale.US, "%.1f km/h",
                exif.getAttributeDouble(ExifInterface.TAG_GPS_SPEED, 0)), true);
        add(g, "Positioning", exif.getAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD), false);
        groups.add(g);
    }

    private void addTime(ExifInterface exif) {
        Group g = new Group("When it was taken", R.drawable.ic_clock, true);
        add(g, "Taken", takenAt, true);
        add(g, "Time zone", exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL), true);
        add(g, "Digitised", exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED), true);
        String modified = exif.getAttribute(ExifInterface.TAG_DATETIME);
        if (modified != null && !modified.equals(takenAt)) {
            g.facts.add(new Fact("File date", modified, true));
        }
        groups.add(g);
    }

    private void addDevice(ExifInterface exif) {
        Group g = new Group("Which device took it", R.drawable.ic_device, true);
        add(g, "Make", exif.getAttribute(ExifInterface.TAG_MAKE), false);
        add(g, "Model", exif.getAttribute(ExifInterface.TAG_MODEL), false);
        add(g, "Lens", join(exif.getAttribute(TAG_LENS_MAKE),
                exif.getAttribute(TAG_LENS_MODEL)), false);
        add(g, "Software", exif.getAttribute(ExifInterface.TAG_SOFTWARE), false);
        add(g, "Camera serial", exif.getAttribute(TAG_BODY_SERIAL), true);
        add(g, "Lens serial", exif.getAttribute(TAG_LENS_SERIAL), true);
        add(g, "Owner name", exif.getAttribute(TAG_OWNER_NAME), false);
        groups.add(g);
    }

    private void addCamera(ExifInterface exif) {
        Group g = new Group("Camera settings", R.drawable.ic_camera, false);
        if (width > 0 && height > 0) {
            g.facts.add(new Fact("Pixels", width + " x " + height, true));
        }
        add(g, "Aperture", exif.getAttribute(ExifInterface.TAG_F_NUMBER) == null ? null
                : String.format(Locale.US, "f/%.1f",
                exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0)), true);
        add(g, "Shutter", shutter(exif), true);
        add(g, "ISO", exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS), true);
        add(g, "Focal length", exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH) == null ? null
                : String.format(Locale.US, "%.1f mm",
                exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0)), true);
        add(g, "Flash", flash(exif), false);
        add(g, "White balance", exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE) == null ? null
                : exif.getAttributeInt(ExifInterface.TAG_WHITE_BALANCE, 0) == 0
                ? "Automatic" : "Set by hand", false);
        // The platform answers this one even for a file with nothing in it, so
        // on a file that is already clean it would be the only row left and
        // would read as a leftover. It is not: it is a property of the pixels.
        if (tagCount > 0) {
            add(g, "Rotation", orientation(exif), false);
        }
        groups.add(g);
    }

    private void addOther(ExifInterface exif) {
        Group g = new Group("Other tags", R.drawable.ic_tag, true);
        add(g, "Photographer", exif.getAttribute(ExifInterface.TAG_ARTIST), false);
        add(g, "Copyright", exif.getAttribute(ExifInterface.TAG_COPYRIGHT), false);
        add(g, "Description", exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION), false);
        add(g, "Comment", exif.getAttribute(ExifInterface.TAG_USER_COMMENT), false);
        add(g, "Image id", exif.getAttribute(ExifInterface.TAG_IMAGE_UNIQUE_ID), true);
        if (exif.getAttribute(ExifInterface.TAG_MAKER_NOTE) != null) {
            g.facts.add(new Fact("Maker note", "Present, format is the maker's own", false));
        }
        if (exif.hasThumbnail()) {
            g.facts.add(new Fact("Thumbnail", "A second, smaller copy of the picture", false));
        }
        groups.add(g);
    }

    // --- reading -------------------------------------------------------------

    /**
     * Decimal degrees, worked out from the degree, minute and second rationals
     * the file actually holds.
     *
     * <p>The platform's own {@code getLatLong(float[])} is the fallback, not
     * the first choice: a float carries about seven significant digits, which
     * is already shaky at the sixth decimal place of a two-digit latitude, and
     * a coordinate shown to six places should be the one in the file.
     */
    private static double[] positionOf(ExifInterface exif) {
        Double lat = degreesOf(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE),
                exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF), "S");
        Double lon = degreesOf(exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE),
                exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF), "W");
        if (lat != null && lon != null) {
            return new double[]{lat, lon};
        }
        float[] rough = new float[2];
        if (exif.getLatLong(rough)) {
            return new double[]{rough[0], rough[1]};
        }
        return null;
    }

    /** "32/1,4/1,2892/100" with a reference letter, as decimal degrees. */
    private static Double degreesOf(String value, String ref, String negative) {
        if (value == null || ref == null) {
            return null;
        }
        String[] parts = value.split(",");
        if (parts.length != 3) {
            return null;
        }
        double total = 0;
        double scale = 1;
        for (String part : parts) {
            double piece = rational(part);
            if (Double.isNaN(piece)) {
                return null;
            }
            total += piece / scale;
            scale *= 60;
        }
        return negative.equalsIgnoreCase(ref.trim()) ? -total : total;
    }

    /** One EXIF rational, "4512/100", as a number. */
    private static double rational(String text) {
        String[] halves = text.trim().split("/");
        try {
            if (halves.length == 1) {
                return Double.parseDouble(halves[0]);
            }
            double denominator = Double.parseDouble(halves[1]);
            return denominator == 0 ? 0 : Double.parseDouble(halves[0]) / denominator;
        } catch (NumberFormatException notANumber) {
            return Double.NaN;
        }
    }

    private static ExifInterface openExif(Context ctx, Uri uri) throws IOException {
        InputStream in = open(ctx, uri);
        try {
            return new ExifInterface(in);
        } finally {
            close(in);
        }
    }

    /** Width, height, and 1 for JPEG, 2 for PNG, 0 for anything else. */
    private static int[] dimensions(Context ctx, Uri uri, ExifInterface exif) {
        int w = exif.getAttributeInt(ExifInterface.TAG_PIXEL_X_DIMENSION, 0);
        int h = exif.getAttributeInt(ExifInterface.TAG_PIXEL_Y_DIMENSION, 0);
        if (w <= 0 || h <= 0) {
            w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0);
            h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0);
        }
        int type = 0;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try {
            InputStream in = open(ctx, uri);
            try {
                BitmapFactory.decodeStream(in, null, bounds);
            } finally {
                close(in);
            }
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                // The decoder is the authority on the real pixel count. A tag can
                // disagree with the pixels, and some cameras write a stale one.
                w = bounds.outWidth;
                h = bounds.outHeight;
            }
            if (bounds.outMimeType != null) {
                if (bounds.outMimeType.endsWith("jpeg")) {
                    type = 1;
                } else if (bounds.outMimeType.endsWith("png")) {
                    type = 2;
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Keep whatever the tags said.
        }
        return new int[]{w, h, type};
    }

    private static String nameOf(Context ctx, Uri uri) {
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme())) {
            return uri.getLastPathSegment();
        }
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst() && !c.isNull(0)) {
                return c.getString(0);
            }
        } catch (RuntimeException ignored) {
            // Some providers answer nothing useful. A fallback name is fine.
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return "photo.jpg";
    }

    private static long sizeOf(Context ctx, Uri uri) {
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme()) && uri.getPath() != null) {
            return new java.io.File(uri.getPath()).length();
        }
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri,
                    new String[]{OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst() && !c.isNull(0)) {
                return c.getLong(0);
            }
        } catch (RuntimeException ignored) {
            // Size is nice to have, not needed.
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return 0L;
    }

    static InputStream open(Context ctx, Uri uri) throws IOException {
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new IOException("cannot open " + uri);
        }
        return in;
    }

    private static void close(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // Nothing useful to do about a failed close on a read.
        }
    }

    // --- formatting ----------------------------------------------------------

    private static void add(Group g, String label, String value, boolean mono) {
        if (value != null && value.trim().length() > 0) {
            g.facts.add(new Fact(label, value.trim(), mono));
        }
    }

    private static String first(ExifInterface exif, String... tags) {
        for (String tag : tags) {
            String value = exif.getAttribute(tag);
            if (value != null && value.trim().length() > 0) {
                return value.trim();
            }
        }
        return null;
    }

    private static String join(String a, String b) {
        if (a == null || a.trim().isEmpty()) {
            return b == null || b.trim().isEmpty() ? null : b.trim();
        }
        if (b == null || b.trim().isEmpty()) {
            return a.trim();
        }
        String left = a.trim(), right = b.trim();
        // "Apple" + "Apple iPhone 15" should not read "Apple Apple iPhone 15".
        return right.toLowerCase(Locale.US).startsWith(left.toLowerCase(Locale.US))
                ? right : left + " " + right;
    }

    private static String degrees(ExifInterface exif, String tag) {
        if (exif.getAttribute(tag) == null) {
            return null;
        }
        return String.format(Locale.US, "%.0f degrees", exif.getAttributeDouble(tag, 0));
    }

    private static String shutter(ExifInterface exif) {
        if (exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME) == null) {
            return null;
        }
        double seconds = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0);
        if (seconds <= 0) {
            return null;
        }
        if (seconds >= 1) {
            return String.format(Locale.US, "%.1f s", seconds);
        }
        return "1/" + Math.round(1 / seconds) + " s";
    }

    private static String flash(ExifInterface exif) {
        if (exif.getAttribute(ExifInterface.TAG_FLASH) == null) {
            return null;
        }
        return (exif.getAttributeInt(ExifInterface.TAG_FLASH, 0) & 1) == 1
                ? "Fired" : "Did not fire";
    }

    private static String orientation(ExifInterface exif) {
        if (exif.getAttribute(ExifInterface.TAG_ORIENTATION) == null) {
            return null;
        }
        switch (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL)) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                return "Quarter turn right";
            case ExifInterface.ORIENTATION_ROTATE_180:
                return "Upside down";
            case ExifInterface.ORIENTATION_ROTATE_270:
                return "Quarter turn left";
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
            case ExifInterface.ORIENTATION_TRANSPOSE:
            case ExifInterface.ORIENTATION_TRANSVERSE:
                return "Mirrored";
            default:
                return "Upright";
        }
    }

    /** A file size in the units a person reads, not bytes. */
    static String sizeText(long bytes) {
        if (bytes <= 0) {
            return null;
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        }
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}

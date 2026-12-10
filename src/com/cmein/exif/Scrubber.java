package com.cmein.exif;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Writes a copy of a photo with the metadata left out.
 *
 * <p>Two ways were tried. Nulling every tag through
 * {@link ExifInterface#setAttribute} and saving leaves the EXIF block in place
 * and only empties the tags this app happens to name, so maker notes, XMP and
 * anything unnamed survive. Copying the JPEG segment by segment and simply not
 * writing the metadata segments removes all of it, and because the compressed
 * pixel data is copied byte for byte, the picture is not re-encoded and loses
 * no quality at all. That is what this does.
 *
 * <p>PNG is handled the same way at the chunk level. Anything else, HEIC for
 * instance, has no such structure here, so it is decoded and written out as a
 * fresh JPEG; that one does re-encode, and the result says so.
 */
final class Scrubber {

    /** What came out, and the proof that it is clean. */
    static final class Result {
        final File file;
        final String kind;
        /** True when the pixels were copied untouched rather than re-encoded. */
        final boolean lossless;
        /** Tags in the original that are not in the copy. */
        final int removed;

        Result(File file, String kind, boolean lossless, int removed) {
            this.file = file;
            this.kind = kind;
            this.lossless = lossless;
            this.removed = removed;
        }
    }

    private static final int JPEG_QUALITY = 95;

    private Scrubber() {
    }

    static Result clean(Context ctx, Uri source, ExifReport report) throws IOException {
        File out = new File(CleanFilesProvider.dir(ctx), cleanName(report));
        if (out.exists() && !out.delete()) {
            throw new IOException("cannot replace " + out.getName());
        }

        boolean lossless = true;
        String kind;
        OutputStream sink = new FileOutputStream(out);
        try {
            InputStream in = ExifReport.open(ctx, source);
            try {
                if ("JPEG".equals(report.kind)) {
                    copyJpegWithoutMetadata(in, sink);
                    kind = "JPEG";
                } else if ("PNG".equals(report.kind)) {
                    copyPngWithoutMetadata(in, sink);
                    kind = "PNG";
                } else {
                    lossless = false;
                    kind = "JPEG";
                    reEncode(in, sink);
                }
            } finally {
                closeQuietly(in);
            }
        } finally {
            sink.close();
        }

        verify(out, report);
        return new Result(out, kind, lossless, report.tagCount);
    }

    // --- JPEG ----------------------------------------------------------------

    /**
     * Copies a JPEG segment by segment. The frame, the quantisation and Huffman
     * tables and the scan data are written through untouched; EXIF, XMP, IPTC,
     * maker notes, comments and anything appended after the end of image are
     * not written at all.
     */
    private static void copyJpegWithoutMetadata(InputStream rawIn, OutputStream rawOut)
            throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(rawIn, 1 << 16));
        BufferedOutputStream out = new BufferedOutputStream(rawOut, 1 << 16);

        if (in.read() != 0xFF || in.read() != 0xD8) {
            throw new IOException("not a JPEG");
        }
        out.write(0xFF);
        out.write(0xD8);

        int marker = nextMarker(in);
        while (marker != -1) {
            if (marker == 0xD9) {
                out.write(0xFF);
                out.write(0xD9);
                break;
            }
            // Markers that stand alone, with no length and no payload.
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                out.write(0xFF);
                out.write(marker);
                marker = nextMarker(in);
                continue;
            }

            int length = in.readUnsignedShort();
            if (length < 2) {
                throw new IOException("bad segment length " + length);
            }
            byte[] payload = new byte[length - 2];
            in.readFully(payload);

            if (isMetadata(marker, payload)) {
                marker = nextMarker(in);
                continue;
            }

            out.write(0xFF);
            out.write(marker);
            out.write(length >> 8);
            out.write(length & 0xFF);
            out.write(payload);

            marker = marker == 0xDA ? copyScan(in, out) : nextMarker(in);
        }
        out.flush();
    }

    /**
     * True for the segments that hold metadata rather than picture.
     *
     * <p>APP0 is the JFIF header and APP2 the colour profile; APP14 tells some
     * decoders how Adobe wrote the colour channels. Those three change how the
     * picture looks, so they stay. Every other APPn segment is metadata: APP1
     * is EXIF and XMP, APP13 is IPTC, the rest are maker containers.
     */
    private static boolean isMetadata(int marker, byte[] payload) {
        if (marker == 0xFE) {
            return true;
        }
        if (marker < 0xE0 || marker > 0xEF) {
            return false;
        }
        if (marker == 0xE0) {
            return false;
        }
        if (marker == 0xE2 && startsWith(payload, "ICC_PROFILE")) {
            return false;
        }
        return marker != 0xEE || !startsWith(payload, "Adobe");
    }

    /**
     * Copies entropy-coded scan data straight through. Inside a scan a 0xFF
     * byte is always followed by 0x00 or by a restart marker, so the first real
     * marker found ends the scan: either the end of image, or the next segment
     * of a progressive file.
     *
     * @return the marker the scan ended at, or -1 at the end of the image.
     */
    private static int copyScan(DataInputStream in, OutputStream out) throws IOException {
        while (true) {
            int b = in.read();
            if (b == -1) {
                return -1;
            }
            if (b != 0xFF) {
                out.write(b);
                continue;
            }
            // Fill bytes are legal before a marker, so step over any run of them.
            int next = in.read();
            while (next == 0xFF) {
                next = in.read();
            }
            if (next == -1) {
                return -1;
            }
            if (next == 0x00 || (next >= 0xD0 && next <= 0xD7)) {
                out.write(0xFF);
                out.write(next);
                continue;
            }
            if (next == 0xD9) {
                out.write(0xFF);
                out.write(0xD9);
                // Anything after the end of image is a trailer, not picture.
                // Samsung and Google append whole video clips there.
                return -1;
            }
            return next;
        }
    }

    /** Reads forward to the next marker byte, skipping fill. */
    private static int nextMarker(DataInputStream in) throws IOException {
        int b = in.read();
        while (b != -1 && b != 0xFF) {
            b = in.read();
        }
        if (b == -1) {
            return -1;
        }
        int marker = in.read();
        while (marker == 0xFF) {
            marker = in.read();
        }
        return marker;
    }

    // --- PNG -----------------------------------------------------------------

    private static final byte[] PNG_SIGNATURE = {
            (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    /**
     * The chunks that decide what the picture looks like, in the order the
     * specification gives them. Everything else, eXIf, tEXt, iTXt, zTXt, tIME
     * and any private chunk, is metadata and is not copied.
     */
    private static final String[] PNG_KEEP = {
            "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB",
            "iCCP", "sBIT", "pHYs", "bKGD", "hIST", "acTL", "fcTL", "fdAT",
    };

    private static void copyPngWithoutMetadata(InputStream rawIn, OutputStream rawOut)
            throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(rawIn, 1 << 16));
        DataOutputStream out = new DataOutputStream(
                new BufferedOutputStream(rawOut, 1 << 16));

        byte[] signature = new byte[PNG_SIGNATURE.length];
        in.readFully(signature);
        for (int i = 0; i < signature.length; i++) {
            if (signature[i] != PNG_SIGNATURE[i]) {
                throw new IOException("not a PNG");
            }
        }
        out.write(signature);

        while (true) {
            int length;
            try {
                length = in.readInt();
            } catch (IOException endOfFile) {
                break;
            }
            if (length < 0) {
                throw new IOException("chunk too long");
            }
            byte[] type = new byte[4];
            in.readFully(type);
            byte[] data = new byte[length];
            in.readFully(data);
            byte[] crc = new byte[4];
            in.readFully(crc);

            String name = new String(type, "US-ASCII");
            if (keepPngChunk(name)) {
                out.writeInt(length);
                out.write(type);
                out.write(data);
                out.write(crc);
            }
            if ("IEND".equals(name)) {
                break;
            }
        }
        out.flush();
    }

    private static boolean keepPngChunk(String name) {
        for (String keep : PNG_KEEP) {
            if (keep.equals(name)) {
                return true;
            }
        }
        return false;
    }

    // --- anything else -------------------------------------------------------

    /** HEIC, WebP and the rest: decode the pixels and write a fresh JPEG. */
    private static void reEncode(InputStream in, OutputStream out) throws IOException {
        Bitmap bitmap = BitmapFactory.decodeStream(in);
        if (bitmap == null) {
            throw new IOException("this file is not an image this phone can read");
        }
        try {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                throw new IOException("could not write the copy");
            }
        } finally {
            bitmap.recycle();
        }
    }

    // --- checking our own work -----------------------------------------------

    /**
     * Reads the copy back before anyone is told it is clean: no tag of the ones
     * this app knows, no position, and the picture still decodes at its full
     * size. A copy that fails any of those is deleted rather than handed over.
     */
    private static void verify(File file, ExifReport report) throws IOException {
        try {
            String left = firstRemainingTag(file);
            if (left != null) {
                throw new IOException("the copy still carries " + left);
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in = new FileInputStream(file);
            try {
                BitmapFactory.decodeStream(in, null, bounds);
            } finally {
                closeQuietly(in);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw new IOException("the copy is not a readable image");
            }
            if (report.width > 0 && report.height > 0
                    && bounds.outWidth * bounds.outHeight
                    != report.width * report.height) {
                throw new IOException("the copy is " + bounds.outWidth + " x "
                        + bounds.outHeight + ", not " + report.width + " x " + report.height);
            }
        } catch (IOException failed) {
            // Never leave a copy behind that could not be checked.
            file.delete();
            throw failed;
        }
    }

    /** The name of the first tag still in the file, or null when there are none. */
    static String firstRemainingTag(File file) throws IOException {
        InputStream in = new FileInputStream(file);
        try {
            ExifInterface exif = new ExifInterface(in);
            if (exif.getLatLong(new float[2])) {
                return "a position";
            }
            if (exif.hasThumbnail()) {
                return "a thumbnail";
            }
            return ExifReport.firstTagPresent(exif);
        } finally {
            closeQuietly(in);
        }
    }

    // --- names ---------------------------------------------------------------

    /** The copy is named after the original, so it is obvious which is which. */
    private static String cleanName(ExifReport report) {
        String name = report.displayName == null ? "photo.jpg" : report.displayName;
        name = name.replace('/', '-').replace('\\', '-').replace("..", "-");
        String base = name;
        String extension = "JPEG".equals(report.kind) ? ".jpg"
                : "PNG".equals(report.kind) ? ".png" : ".jpg";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            String given = name.substring(dot).toLowerCase(Locale.US);
            if (given.equals(extension) || (extension.equals(".jpg") && given.equals(".jpeg"))) {
                extension = given;
            }
        }
        if (base.length() > 48) {
            base = base.substring(0, 48);
        }
        return base + "-no-exif" + extension;
    }

    private static boolean startsWith(byte[] payload, String text) {
        if (payload.length < text.length()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (payload[i] != (byte) text.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // A failed close on a read stream tells us nothing we can act on.
        }
    }
}

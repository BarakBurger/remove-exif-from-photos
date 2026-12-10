package com.cmein.exif;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsetsController;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The whole app: pick a photo, read what it is carrying, write a copy without
 * it. One screen, read top to bottom, rebuilt from {@link Design} pieces every
 * time the state changes.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_PICK = 21;
    private static final int REQUEST_SAVE = 22;
    private static final int PREVIEW_EDGE = 480;
    private static final String STATE_URI = "picked";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private Design d;
    private LinearLayout root;

    private Uri picked;
    private ExifReport report;
    private Bitmap preview;
    private Scrubber.Result cleaned;
    private boolean busy;
    private String problem;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        d = new Design(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(d.background);
        // Clip at the padding, which is the inset: content stops at the status
        // bar instead of sliding under it and colliding with the clock.
        scroll.setClipToPadding(true);

        root = d.column();
        root.setPadding(d.dp(Design.XL), d.dp(Design.XL), d.dp(Design.XL), d.dp(Design.XXL));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        dressSystemBars();
        // The insets go on the scroller, not on the column inside it, so that
        // content scrolls up to the status bar and stops rather than sliding
        // underneath it. The background still runs edge to edge behind both
        // bars, which is all Android 16 leaves an app any say over.
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(
                    insets.getSystemWindowInsetLeft(),
                    insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),
                    insets.getSystemWindowInsetBottom());
            return insets;
        });

        render();

        Uri shared = sharedPhoto(getIntent());
        if (shared != null) {
            load(shared);
        } else if (state != null && state.getString(STATE_URI) != null) {
            // Coming back from a theme change: read the same photo again.
            load(Uri.parse(state.getString(STATE_URI)));
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        Uri shared = sharedPhoto(intent);
        if (shared != null) {
            load(shared);
        }
    }

    /** A photo another app sent here, through the share sheet or Open with. */
    private Uri sharedPhoto(Intent intent) {
        if (intent == null) {
            return null;
        }
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            return intent.getParcelableExtra(Intent.EXTRA_STREAM);
        }
        if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            return intent.getData();
        }
        return null;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (picked != null) {
            out.putString(STATE_URI, picked.toString());
        }
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    /**
     * From Android 16, an app targeting API 36 is always drawn edge to edge and
     * the status and navigation bar colours are ignored, so the page background
     * shows through them. All that is left to set is whether the bar icons are
     * drawn dark, which they must be over the light theme.
     */
    private void dressSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) {
                int lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                bars.setSystemBarsAppearance(d.dark ? 0 : lightBars, lightBars);
            }
            return;
        }
        getWindow().setStatusBarColor(d.background);
        getWindow().setNavigationBarColor(d.background);
        if (!d.dark) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                            | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    // --- the screen ----------------------------------------------------------

    private void render() {
        root.removeAllViews();

        addHeader();
        if (problem != null) {
            addProblem();
        }
        if (busy) {
            addBusy();
        }
        if (report == null) {
            if (!busy) {
                root.addView(d.primaryButton("Choose a photo", this::pick), d.fill(Design.XL));
                addExplainer();
            }
        } else {
            addFileCard();
            addVerdict();
            addFacts();
            addActions();
        }
        addSmallPrint();
    }

    private void addHeader() {
        root.addView(d.display("Free EXIF Remover"), Design.fill());
        TextView lead = d.body("See what a photo is carrying, then write a copy without it.");
        root.addView(lead, d.fill(Design.SM));
    }

    private void addExplainer() {
        LinearLayout card = d.card();
        card.addView(d.overline("What a photo carries"), Design.fill());
        card.addView(d.body("A phone writes more than pixels into a photo file. Usually that "
                + "includes the coordinates of the spot you were standing in, the minute the "
                + "shutter opened, and the model of the phone and its lens."), d.fill(Design.SM));
        card.addView(d.body("Dating apps and social networks normally strip that when you "
                + "upload. A file sent straight to someone, in a chat, by email, or as a cloud "
                + "link, arrives exactly as it came off the camera."), d.fill(Design.MD));
        card.addView(d.body("You can also share a photo here from any other app, which is the "
                + "one way this app gets to show you the coordinates themselves."),
                d.fill(Design.MD));
        root.addView(card, d.fill(Design.XL));
    }

    private void addBusy() {
        LinearLayout card = d.card();
        LinearLayout row = d.row();
        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminate(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(d.dp(24), d.dp(24));
        lp.rightMargin = d.dp(Design.MD);
        row.addView(spinner, lp);
        row.addView(d.title(cleaned == null && report == null ? "Reading the photo"
                : "Writing the clean copy"), Design.grow());
        card.addView(row, Design.fill());
        root.addView(card, d.fill(Design.XL));
    }

    private void addProblem() {
        LinearLayout card = d.card(d.alertWash, d.alert);
        LinearLayout row = d.row();
        row.addView(d.icon(R.drawable.ic_alert, d.alert, 20),
                new LinearLayout.LayoutParams(d.dp(20), d.dp(20)));
        TextView head = d.title("That did not work");
        head.setTextColor(d.alert);
        LinearLayout.LayoutParams lp = Design.grow();
        lp.leftMargin = d.dp(Design.SM);
        row.addView(head, lp);
        card.addView(row, Design.fill());
        TextView detail = d.body(problem);
        detail.setTextColor(d.ink);
        card.addView(detail, d.fill(Design.SM));
        root.addView(card, d.fill(Design.XL));
    }

    private void addFileCard() {
        LinearLayout card = d.card();
        LinearLayout row = d.row();
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(d.shape(d.surfaceSunken, d.border, 12));
        thumb.setClipToOutline(true);
        if (preview != null) {
            thumb.setImageBitmap(preview);
            thumb.setContentDescription("The photo you chose, " + report.displayName);
        } else {
            thumb.setImageResource(R.drawable.ic_image);
            thumb.setImageTintList(android.content.res.ColorStateList.valueOf(d.faint));
            thumb.setContentDescription("No preview available for " + report.displayName);
        }
        LinearLayout.LayoutParams thumbLp = new LinearLayout.LayoutParams(d.dp(72), d.dp(72));
        thumbLp.rightMargin = d.dp(Design.LG);
        row.addView(thumb, thumbLp);

        LinearLayout text = d.column();
        TextView name = d.title(report.displayName);
        name.setMaxLines(2);
        text.addView(name, Design.fill());
        text.addView(d.caption(fileLine()), d.fill(Design.XS));
        row.addView(text, Design.grow());

        card.addView(row, Design.fill());
        root.addView(card, d.fill(Design.XL));
    }

    private String fileLine() {
        StringBuilder line = new StringBuilder(report.kind);
        String size = ExifReport.sizeText(report.bytes);
        if (size != null) {
            line.append(", ").append(size);
        }
        if (report.width > 0 && report.height > 0) {
            line.append(", ").append(report.width).append(" x ").append(report.height);
        }
        line.append(", ").append(report.tagCount)
                .append(report.tagCount == 1 ? " tag" : " tags");
        return line.toString();
    }

    /**
     * The one urgent question, answered first: is this photo giving away where
     * you were. In words and with an icon, never with colour alone.
     */
    private void addVerdict() {
        boolean located = report.position != null || report.positionHidden;
        boolean personal = report.carriesPersonalData();
        int tone = personal ? d.alert : d.ok;
        int wash = personal ? d.alertWash : d.okWash;

        LinearLayout card = d.card(wash, tone);
        LinearLayout row = d.row();
        row.addView(d.icon(personal ? R.drawable.ic_alert : R.drawable.ic_shield_check, tone, 22),
                new LinearLayout.LayoutParams(d.dp(22), d.dp(22)));
        TextView head = d.section(located ? "This photo has a location in it"
                : personal ? "No location, but it is not anonymous"
                : "Nothing personal in this one");
        head.setTextColor(tone);
        LinearLayout.LayoutParams headLp = Design.grow();
        headLp.leftMargin = d.dp(Design.MD);
        row.addView(head, headLp);
        card.addView(row, Design.fill());

        if (report.positionHidden) {
            TextView note = d.body("Android will not show this app the numbers. A photo in your "
                    + "gallery has its coordinates blanked out for any app that asks for no "
                    + "location permission, and this one asks for none.");
            note.setTextColor(d.ink);
            card.addView(note, d.fill(Design.MD));
            TextView rest = d.body("They are still in the file. Send that file to someone and "
                    + "their phone reads the real position. The clean copy has no GPS tags "
                    + "at all.");
            rest.setTextColor(d.ink);
            card.addView(rest, d.fill(Design.MD));
        } else if (located) {
            TextView coordinates = d.mono(report.positionLine(), Design.TITLE, d.ink);
            coordinates.setBackground(d.shape(d.surface, d.border, 12));
            coordinates.setPadding(d.dp(Design.MD), d.dp(Design.MD),
                    d.dp(Design.MD), d.dp(Design.MD));
            coordinates.setContentDescription("Coordinates in the photo: " + report.positionLine());
            card.addView(coordinates, d.fill(Design.MD));
            TextView note = d.body("Six decimal places is a few metres. If the photo was taken "
                    + "at home, that is your front door.");
            note.setTextColor(d.ink);
            card.addView(note, d.fill(Design.MD));
        } else if (personal) {
            TextView note = d.body("There are no coordinates in this file, but it still "
                    + "carries details of when it was taken or what took it.");
            note.setTextColor(d.ink);
            card.addView(note, d.fill(Design.MD));
        } else {
            TextView note = d.body("No position, no date, no device name. Something has already "
                    + "stripped this file, or the camera never wrote any of it.");
            note.setTextColor(d.ink);
            card.addView(note, d.fill(Design.MD));
        }
        root.addView(card, d.fill(Design.XL));
    }

    private void addFacts() {
        LinearLayout holder = d.column();
        for (ExifReport.Group group : report.groups) {
            if (group.facts.isEmpty()) {
                continue;
            }
            LinearLayout card = d.card();
            LinearLayout head = d.row();
            head.addView(d.icon(group.icon, group.personal ? d.primary : d.faint, 18),
                    new LinearLayout.LayoutParams(d.dp(18), d.dp(18)));
            LinearLayout.LayoutParams titleLp = Design.grow();
            titleLp.leftMargin = d.dp(Design.SM);
            head.addView(d.overline(group.title), titleLp);
            card.addView(head, Design.fill());

            boolean firstRow = true;
            for (ExifReport.Fact fact : group.facts) {
                card.addView(factRow(fact), d.fill(firstRow ? Design.MD : Design.SM));
                firstRow = false;
            }
            holder.addView(card, d.fill(Design.MD));
        }
        root.addView(holder, d.fill(Design.XS));
        reveal(holder);
    }

    private View factRow(ExifReport.Fact fact) {
        LinearLayout row = d.row();
        row.setGravity(Gravity.TOP);
        TextView label = d.caption(fact.label);
        label.setTextColor(d.faint);
        LinearLayout.LayoutParams labelLp =
                new LinearLayout.LayoutParams(d.dp(108), ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.rightMargin = d.dp(Design.MD);
        row.addView(label, labelLp);

        TextView value = fact.mono
                ? d.mono(fact.value, Design.CAPTION + 1, d.ink)
                : d.caption(fact.value);
        value.setTextColor(d.ink);
        row.addView(value, Design.grow());
        return row;
    }

    private void addActions() {
        if (cleaned == null) {
            root.addView(d.primaryButton(report.tagCount == 0
                            ? "Write a copy anyway" : "Remove the metadata", this::strip),
                    d.fill(Design.XL));
            root.addView(d.outlineButton("Choose another photo", this::pick), d.fill(Design.MD));
            return;
        }

        LinearLayout card = d.card(d.okWash, d.ok);
        LinearLayout row = d.row();
        row.addView(d.icon(R.drawable.ic_shield_check, d.ok, 22),
                new LinearLayout.LayoutParams(d.dp(22), d.dp(22)));
        TextView head = d.section("The copy is clean");
        head.setTextColor(d.ok);
        LinearLayout.LayoutParams headLp = Design.grow();
        headLp.leftMargin = d.dp(Design.MD);
        row.addView(head, headLp);
        card.addView(row, Design.fill());

        TextView note = d.body("Read back after writing: no position, no date, no device name. "
                + cleaned.removed + (cleaned.removed == 1 ? " tag removed." : " tags removed.")
                + (cleaned.lossless
                ? " The picture itself was copied across untouched, so nothing was re-encoded."
                : " This format had to be re-encoded as a JPEG."));
        note.setTextColor(d.ink);
        card.addView(note, d.fill(Design.MD));

        TextView file = d.mono(cleaned.file.getName() + "\n"
                + ExifReport.sizeText(cleaned.file.length()), Design.CAPTION, d.ink);
        file.setBackground(d.shape(d.surface, d.border, 12));
        file.setPadding(d.dp(Design.MD), d.dp(Design.MD), d.dp(Design.MD), d.dp(Design.MD));
        card.addView(file, d.fill(Design.MD));
        root.addView(card, d.fill(Design.XL));

        root.addView(d.primaryButton("Share the clean copy", this::share), d.fill(Design.LG));
        root.addView(d.tonalButton("Save it to my files", this::saveCopy), d.fill(Design.MD));
        root.addView(d.outlineButton("Choose another photo", this::pick), d.fill(Design.MD));
    }

    private void addSmallPrint() {
        LinearLayout block = d.column();
        block.addView(d.caption("No permissions, no account, no network. The photo is read on "
                + "this phone and the copy is written on this phone."), Design.fill());

        TextView credit = d.caption("A free app by CMeIn, cmein.com");
        credit.setTextColor(d.primary);
        credit.setMinHeight(d.dp(Design.TOUCH));
        credit.setGravity(Gravity.CENTER_VERTICAL);
        credit.setBackground(d.pressable(d.shape(0x00000000, 0x00000000, 12), d.primary));
        credit.setClickable(true);
        credit.setFocusable(true);
        credit.setContentDescription("Open cmein.com in your browser");
        credit.setOnClickListener(v -> openSite());
        block.addView(credit, d.fill(Design.SM));

        root.addView(block, d.fill(Design.XXL));
    }

    /** One short entrance, and none at all when the system says no animation. */
    private void reveal(View view) {
        if (!d.motionAllowed()) {
            return;
        }
        view.setAlpha(0f);
        view.setTranslationY(d.dp(10));
        view.animate().alpha(1f).translationY(0f).setDuration(180).start();
    }

    // --- choosing a photo ----------------------------------------------------

    /**
     * The system photo picker. It hands over one photo and nothing else, which
     * is why this app needs no permission to read the gallery.
     */
    private void pick() {
        Intent intent;
        if (Build.VERSION.SDK_INT >= 33) {
            intent = new Intent(MediaStore.ACTION_PICK_IMAGES);
            intent.setType("image/*");
        } else {
            intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
        }
        try {
            startActivityForResult(intent, REQUEST_PICK);
        } catch (ActivityNotFoundException e) {
            fail("This phone has no photo picker to open.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        if (requestCode == REQUEST_PICK && data.getData() != null) {
            load(data.getData());
        } else if (requestCode == REQUEST_SAVE && data.getData() != null) {
            writeTo(data.getData());
        }
    }

    private void load(Uri uri) {
        picked = uri;
        report = null;
        cleaned = null;
        problem = null;
        if (preview != null) {
            preview.recycle();
            preview = null;
        }
        busy = true;
        render();

        worker.execute(() -> {
            try {
                ExifReport read = ExifReport.read(this, uri);
                Bitmap thumbnail = thumbnail(uri);
                ui.post(() -> {
                    busy = false;
                    report = read;
                    preview = thumbnail;
                    render();
                });
            } catch (IOException | RuntimeException e) {
                ui.post(() -> {
                    busy = false;
                    fail("That photo could not be read. " + reason(e));
                });
            }
        });
    }

    /** A small upright copy for the preview, decoded at a size that fits. */
    private Bitmap thumbnail(Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = ExifReport.open(this, uri);
        try {
            BitmapFactory.decodeStream(in, null, bounds);
        } finally {
            in.close();
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= PREVIEW_EDGE
                || bounds.outHeight / (sample * 2) >= PREVIEW_EDGE) {
            sample *= 2;
        }
        options.inSampleSize = sample;
        Bitmap decoded;
        in = ExifReport.open(this, uri);
        try {
            decoded = BitmapFactory.decodeStream(in, null, options);
        } finally {
            in.close();
        }
        if (decoded == null) {
            return null;
        }
        return upright(uri, decoded);
    }

    private Bitmap upright(Uri uri, Bitmap bitmap) {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try {
            InputStream in = ExifReport.open(this, uri);
            try {
                orientation = new ExifInterface(in).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            } finally {
                in.close();
            }
        } catch (IOException | RuntimeException ignored) {
            // No orientation tag: the pixels are already the right way up.
        }
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.setRotate(90);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.setRotate(180);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.setRotate(270);
                break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.setScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.setScale(1, -1);
                break;
            default:
                return bitmap;
        }
        Bitmap turned = Bitmap.createBitmap(bitmap, 0, 0,
                bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (turned != bitmap) {
            bitmap.recycle();
        }
        return turned;
    }

    // --- writing the clean copy ----------------------------------------------

    private void strip() {
        if (picked == null || report == null || busy) {
            return;
        }
        final Uri source = picked;
        final ExifReport of = report;
        busy = true;
        problem = null;
        render();

        worker.execute(() -> {
            try {
                Scrubber.Result result = Scrubber.clean(this, source, of);
                ui.post(() -> {
                    busy = false;
                    cleaned = result;
                    render();
                });
            } catch (IOException | RuntimeException e) {
                ui.post(() -> {
                    busy = false;
                    fail("The clean copy was not written. " + reason(e));
                });
            }
        });
    }

    private void share() {
        if (cleaned == null) {
            return;
        }
        Uri uri = CleanFilesProvider.uriFor(cleaned.file);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("PNG".equals(cleaned.kind) ? "image/png" : "image/jpeg");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.setClipData(ClipData.newRawUri(cleaned.file.getName(), uri));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(intent, "Share the clean copy"));
        } catch (ActivityNotFoundException e) {
            fail("Nothing on this phone can share a photo.");
        }
    }

    /**
     * Saving goes through the system file picker, so the person chooses where
     * it lands and this app still needs no storage permission.
     */
    private void saveCopy() {
        if (cleaned == null) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("PNG".equals(cleaned.kind) ? "image/png" : "image/jpeg");
        intent.putExtra(Intent.EXTRA_TITLE, cleaned.file.getName());
        try {
            startActivityForResult(intent, REQUEST_SAVE);
        } catch (ActivityNotFoundException e) {
            fail("This phone has no file manager to save with.");
        }
    }

    private void writeTo(Uri destination) {
        if (cleaned == null) {
            return;
        }
        final File source = cleaned.file;
        worker.execute(() -> {
            try {
                OutputStream out = getContentResolver().openOutputStream(destination);
                if (out == null) {
                    throw new IOException("cannot write to the place you chose");
                }
                try {
                    InputStream in = new FileInputStream(source);
                    try {
                        byte[] buffer = new byte[1 << 16];
                        int read;
                        while ((read = in.read(buffer)) > 0) {
                            out.write(buffer, 0, read);
                        }
                    } finally {
                        in.close();
                    }
                } finally {
                    out.close();
                }
                ui.post(() -> {
                    problem = null;
                    render();
                });
            } catch (IOException | RuntimeException e) {
                ui.post(() -> fail("The copy was not saved. " + reason(e)));
            }
        });
    }

    private void openSite() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://cmein.com"));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            fail("No browser on this phone to open cmein.com.");
        }
    }

    // --- problems ------------------------------------------------------------

    /** Errors are stated where the action was, with what to do about it. */
    private void fail(String message) {
        problem = message;
        render();
    }

    private static String reason(Throwable e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return "Try another photo.";
        }
        return message.trim() + ".";
    }
}

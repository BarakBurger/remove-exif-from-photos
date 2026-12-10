package com.cmein.exif;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The design system: one place for colour, spacing, type and the shapes of the
 * controls, so the screen is built from the same pieces throughout instead of
 * from ad hoc views.
 *
 * <p>Swiss-minimal. A light surface on a quiet background, one navy for
 * structure, one green reserved for "this copy is clean", one red reserved for
 * "this photo is carrying something". Light and dark are one pair, designed
 * together. Nothing is said with colour alone: every state carries an icon and
 * a word as well.
 */
final class Design {

    // --- spacing, on a 4dp rhythm --------------------------------------------
    static final int XS = 4, SM = 8, MD = 12, LG = 16, XL = 24, XXL = 32;

    // --- type scale, in sp so it follows the system text size ----------------
    static final float OVERLINE = 11.5f, CAPTION = 13f, BODY = 15f,
            TITLE = 17f, SECTION = 21f, DISPLAY = 29f;

    // --- corner radii --------------------------------------------------------
    private static final int CARD_RADIUS = 18, CONTROL_RADIUS = 14;

    /** Minimum height of anything you can press. */
    static final int TOUCH = 56;

    final Context ctx;
    final boolean dark;

    /** Page background, the card surface above it, and the hairline between them. */
    final int background, surface, surfaceSunken, border;
    /** Text: full strength, quieter, and quieter still. */
    final int ink, muted, faint;
    /** Navy for structure, green for a clean result, red for something found. */
    final int primary, onPrimary, primaryWash, ok, okWash, alert, alertWash;

    Design(Context ctx) {
        this.ctx = ctx;
        this.dark = (ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            background = 0xFF0B1118;
            surface = 0xFF141D27;
            surfaceSunken = 0xFF0F1821;
            border = 0xFF26323F;
            ink = 0xFFE9EEF4;
            muted = 0xFFA3B3C2;
            faint = 0xFF8A99A8;
            primary = 0xFF8FB4E3;
            onPrimary = 0xFF0B1118;
            primaryWash = 0xFF1B2735;
            ok = 0xFF4ADE9E;
            okWash = 0xFF102A22;
            alert = 0xFFFF9D92;
            alertWash = 0xFF2E1715;
        } else {
            background = 0xFFF5F7FA;
            surface = 0xFFFFFFFF;
            surfaceSunken = 0xFFEEF1F5;
            border = 0xFFE1E6EC;
            ink = 0xFF0F172A;
            muted = 0xFF53657A;
            faint = 0xFF68788A;
            primary = 0xFF1E3A5F;
            onPrimary = 0xFFFFFFFF;
            primaryWash = 0xFFE8EEF6;
            ok = 0xFF0C6B4F;
            okWash = 0xFFE3F4ED;
            alert = 0xFF9F2B1F;
            alertWash = 0xFFFBE9E7;
        }
    }

    int dp(float n) {
        return Math.round(n * ctx.getResources().getDisplayMetrics().density);
    }

    /**
     * True when the person has not turned animations off system wide. The one
     * animation here is skipped otherwise and the end state applied directly.
     */
    boolean motionAllowed() {
        return Settings.Global.getFloat(ctx.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
    }

    // --- text ----------------------------------------------------------------

    private TextView base(float size, int color, int weight) {
        TextView v = new TextView(ctx);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL), weight);
        v.setLineSpacing(dp(2.5f), 1f);
        return v;
    }

    /** A small all-caps label that names a section without shouting. */
    TextView overline(String text) {
        TextView v = base(OVERLINE, faint, Typeface.BOLD);
        v.setText(text.toUpperCase());
        v.setLetterSpacing(0.14f);
        return v;
    }

    TextView display(String text) {
        TextView v = base(DISPLAY, ink, Typeface.BOLD);
        v.setText(text);
        v.setLineSpacing(0, 1.05f);
        return v;
    }

    TextView section(String text) {
        TextView v = base(SECTION, ink, Typeface.BOLD);
        v.setText(text);
        return v;
    }

    TextView title(String text) {
        TextView v = base(TITLE, ink, Typeface.BOLD);
        v.setText(text);
        return v;
    }

    TextView body(String text) {
        TextView v = base(BODY, muted, Typeface.NORMAL);
        v.setText(text);
        return v;
    }

    TextView caption(String text) {
        TextView v = base(CAPTION, muted, Typeface.NORMAL);
        v.setText(text);
        return v;
    }

    /**
     * Anything made of digits, in a monospaced face: coordinates, timestamps,
     * sizes. Six decimals of latitude jitter badly in a proportional font.
     */
    TextView mono(String text, float size, int color) {
        TextView v = base(size, color, Typeface.NORMAL);
        v.setTypeface(Typeface.MONOSPACE);
        v.setText(text);
        v.setLetterSpacing(0.01f);
        return v;
    }

    // --- shapes --------------------------------------------------------------

    GradientDrawable shape(int fill, int strokeColor, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        if (strokeColor != Color.TRANSPARENT) {
            g.setStroke(Math.max(1, dp(1)), strokeColor);
        }
        return g;
    }

    /** A pressed state you can see, on any surface, without moving the layout. */
    Drawable pressable(Drawable face, int tint) {
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(tint, dark ? 60 : 36)),
                face, null);
    }

    static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    // --- containers ----------------------------------------------------------

    LinearLayout column() {
        LinearLayout v = new LinearLayout(ctx);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    LinearLayout row() {
        LinearLayout v = new LinearLayout(ctx);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    /** A card: the surface colour, a hairline border, generous padding. */
    LinearLayout card(int fill, int stroke) {
        LinearLayout v = column();
        v.setBackground(shape(fill, stroke, CARD_RADIUS));
        v.setPadding(dp(LG), dp(LG), dp(LG), dp(LG));
        return v;
    }

    LinearLayout card() {
        return card(surface, border);
    }

    ImageView icon(int drawable, int tint, int size) {
        ImageView v = new ImageView(ctx);
        v.setImageResource(drawable);
        v.setImageTintList(ColorStateList.valueOf(tint));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        // Decorative: every icon here sits beside the words it illustrates.
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    // --- controls ------------------------------------------------------------

    /**
     * The one filled action on the screen. Everything else is quieter than
     * this, so there is never a question about what the screen is for.
     */
    TextView primaryButton(String label, Runnable click) {
        return buttonFace(label, onPrimary, primary, Color.TRANSPARENT, onPrimary, click);
    }

    /** A supporting action: tinted, not filled, clearly below the primary one. */
    TextView tonalButton(String label, Runnable click) {
        return buttonFace(label, primary, primaryWash, Color.TRANSPARENT, primary, click);
    }

    /** The quietest of the three: an outline, for a step taken now and then. */
    TextView outlineButton(String label, Runnable click) {
        return buttonFace(label, ink, Color.TRANSPARENT, border, ink, click);
    }

    private TextView buttonFace(String label, int textColor, int fill, int stroke,
                                int ripple, Runnable click) {
        TextView v = base(BODY, textColor, Typeface.BOLD);
        v.setText(label);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(TOUCH));
        v.setPadding(dp(LG), dp(LG), dp(LG), dp(LG));
        v.setBackground(pressable(shape(fill, stroke, CONTROL_RADIUS), ripple));
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(w -> click.run());
        return v;
    }

    /** Disabled: visibly out of reach and genuinely not clickable. */
    void setEnabled(View v, boolean enabled) {
        v.setEnabled(enabled);
        v.setClickable(enabled);
        v.setAlpha(enabled ? 1f : 0.38f);
    }

    // --- layout helpers ------------------------------------------------------

    static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    LinearLayout.LayoutParams fill(int topMargin) {
        LinearLayout.LayoutParams lp = fill();
        lp.topMargin = dp(topMargin);
        return lp;
    }

    /** A view that takes the leftover width of a row. */
    static LinearLayout.LayoutParams grow() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    void space(ViewGroup into, int height) {
        View v = new View(ctx);
        into.addView(v, new LinearLayout.LayoutParams(1, dp(height)));
    }
}

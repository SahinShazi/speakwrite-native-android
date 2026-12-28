package com.speakwrite.sahinshazi;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Theme + widget helpers. Colours = final CSS variables (2026 redesign overrides at end of stylesheet). */
public class Ui {
    public final Context ctx;
    public final boolean dark;
    public final int BG, SURFACE, SURFACE2, TEXT, MUTED, BORDER, BORDER_LIGHT,
        PRIMARY, PRIMARY_LIGHT, PRIMARY_SOFT, SUCCESS, ERRORC, WARN, AI, MICRED, ONPRIMARY, FIELD,
        GLASS, GLASS_LINE;
    public final Typeface fReg, fMed, fSemi, fBold;

    public Ui(Context c, boolean dark) {
        ctx = c; this.dark = dark;
        if (!dark) {
            BG = 0xFFF5F5F7; SURFACE = 0xFFFFFFFF; SURFACE2 = 0xFFF4F4F6; FIELD = 0xFFF4F4F6;
            TEXT = 0xFF111114; MUTED = 0xFF6B6B76; BORDER = 0xFFE6E6EB; BORDER_LIGHT = 0xFFEFEFF2;
            PRIMARY = 0xFF4F46E5; PRIMARY_LIGHT = 0xFF6366F1; PRIMARY_SOFT = 0xFFEEF0FF;
            GLASS = 0xC8FFFFFF; GLASS_LINE = 0xF2FFFFFF;
        } else {
            BG = 0xFF121212; SURFACE = 0xFF1E1E1E; SURFACE2 = 0xFF262626; FIELD = 0xFF262626;
            TEXT = 0xFFE6E6E6; MUTED = 0xFFABABAB; BORDER = 0xFF343434; BORDER_LIGHT = 0xFF2A2A2A;
            PRIMARY = 0xFFA5B4FC; PRIMARY_LIGHT = 0xFFA5B4FC; PRIMARY_SOFT = 0xFF2B2D42;
            GLASS = 0xC8242428; GLASS_LINE = 0x1FFFFFFF;
        }
        SUCCESS = 0xFF16A34A; ERRORC = 0xFFDC2626; WARN = 0xFFD97706; AI = 0xFF7C3AED;
        MICRED = 0xFFE5484D; ONPRIMARY = 0xFFF5F5F5;
        fReg = Typeface.createFromAsset(c.getAssets(), "fonts/HindSiliguri-Regular.ttf");
        fMed = Typeface.createFromAsset(c.getAssets(), "fonts/HindSiliguri-Medium.ttf");
        fSemi = Typeface.createFromAsset(c.getAssets(), "fonts/HindSiliguri-SemiBold.ttf");
        fBold = Typeface.createFromAsset(c.getAssets(), "fonts/HindSiliguri-Bold.ttf");
    }

    public int dp(float v) { return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f); }
    public int sp(float v) { return (int) (v * ctx.getResources().getDisplayMetrics().scaledDensity + 0.5f); }

    public GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(radiusDp));
        g.setColor(color);
        return g;
    }
    /** Rounded outline so elevation shadow + clipping follow the pill shape (no square corners). */
    public void roundOutline(View v, float radiusDp) {
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radiusDp));
            }
        });
        v.setClipToOutline(true);
    }
    public GradientDrawable roundStroke(int color, float radiusDp, int strokeColor) {
        return roundStroke(color, radiusDp, strokeColor, 1f);
    }
    public GradientDrawable roundStroke(int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = round(color, radiusDp);
        g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }
    public GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL); g.setColor(color);
        return g;
    }
    public GradientDrawable ovalStroke(int color, int stroke) {
        GradientDrawable g = oval(color); g.setStroke(dp(1.5f), stroke); return g;
    }
    public Drawable bgGradient() {
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            dark ? new int[]{0xFF121212, 0xFF0D1527} : new int[]{0xFFEEF0FF, 0xFFF5F5F7, 0xFFF5F5F7});
        g.setCornerRadius(0);
        return g;
    }
    public Drawable sheetBg() {
        // rounded top corners only
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        float r = dp(26);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        g.setColor(SURFACE);
        return g;
    }

    // ---------- layout params ----------
    public LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }
    public LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }
    public LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, int l, int t, int r, int b) {
        p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p;
    }
    public LinearLayout.LayoutParams matchW(int h) { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h); }
    public LinearLayout.LayoutParams matchW(int h, float weight) { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h, weight); }
    public FrameLayout.LayoutParams flp(int w, int h) { return new FrameLayout.LayoutParams(w, h); }
    public FrameLayout.LayoutParams flp(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }

    static ViewGroup.LayoutParams wrapH(ViewGroup.LayoutParams p, int h) { p.height = h; return p; }

    // ---------- text ----------
    public TextView txt(String s, float sizeSp, int color, Typeface tf) {
        TextView t = new TextView(ctx);
        t.setText(s); t.setTextSize(sizeSp); t.setTextColor(color); t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }
    public TextView label(String s) {
        TextView t = txt(s, 13, TEXT, fSemi);
        return t;
    }

    // ---------- inputs ----------
    public EditText input(String hint, int type) {
        EditText e = new EditText(ctx);
        e.setHint(hint);
        e.setHintTextColor(dark ? 0xFF909090 : 0xFF94A3B8);
        e.setTextColor(TEXT);
        e.setTextSize(14.5f);
        e.setTypeface(fReg);
        e.setBackground(roundStroke(FIELD, 13, BORDER, 1.5f));
        e.setPadding(dp(14), 0, dp(14), 0);
        e.setSingleLine(type != InputType.TYPE_CLASS_TEXT || type == InputType.TYPE_TEXT_VARIATION_PASSWORD
            || type == InputType.TYPE_CLASS_TEXT);
        if (type == InputType.TYPE_TEXT_VARIATION_PASSWORD) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        else e.setInputType(type);
        e.setHeight(dp(46));
        return e;
    }
    public EditText area(String hint, int lines, int minHdp) {
        EditText e = new EditText(ctx);
        e.setHint(hint); e.setHintTextColor(dark ? 0xFF909090 : 0xFF94A3B8);
        e.setTextColor(TEXT); e.setTextSize(14.5f); e.setTypeface(fReg);
        e.setLineSpacing(0, 1.35f);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setMinHeight(dp(minHdp));
        e.setMinLines(lines);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        return e;
    }

    // ---------- buttons ----------
    public TextView primaryBtn(String s) {
        TextView b = txt(s, 15, ONPRIMARY, fBold);
        b.setGravity(Gravity.CENTER); b.setBackground(round(0xFF4F46E5, 15));
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        b.setClickable(true); b.setFocusable(true);
        pressScale(b);
        return b;
    }
    public TextView secondaryBtn(String s) {
        TextView b = txt(s, 14, dark ? TEXT : PRIMARY, fSemi);
        b.setGravity(Gravity.CENTER);
        b.setBackground(roundStroke(dark ? SURFACE2 : PRIMARY_SOFT, 12, dark ? BORDER : 0xFFC7D2FE));
        b.setPadding(dp(12), dp(9), dp(12), dp(9));
        b.setClickable(true); b.setFocusable(true);
        pressScale(b);
        return b;
    }
    public TextView softBtn(String s) {
        TextView b = txt(s, 14, TEXT, fSemi);
        b.setGravity(Gravity.CENTER);
        b.setBackground(roundStroke(SURFACE2, 12, BORDER));
        b.setPadding(dp(12), dp(9), dp(12), dp(9));
        b.setClickable(true); b.setFocusable(true);
        pressScale(b);
        return b;
    }
    public TextView dangerPill(String s) {
        TextView b = txt(s, 12.5f, dark ? 0xFFFCA5A5 : ERRORC, fBold);
        b.setGravity(Gravity.CENTER);
        b.setBackground(roundStroke(dark ? 0xFF3A2224 : 0xFFFEE2E2, 999, dark ? 0xFF5C3034 : 0xFFFECACA));
        b.setPadding(dp(12), dp(6), dp(12), dp(6));
        b.setClickable(true);
        pressScale(b);
        return b;
    }
    public TextView ghostBtn(String s, int color) {
        TextView b = txt(s, 13, color, fSemi);
        b.setPadding(dp(8), dp(8), dp(8), dp(8));
        b.setClickable(true);
        return b;
    }

    // ---------- icons ----------
    public ImageView iconView(int resId, int tint, int sizeDp) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(resId);
        iv.setColorFilter(tint);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return iv;
    }
    /** round tool button (circle, border) */
    public ImageButton roundTool(int resId, int tint, int sizeDp) {
        ImageButton b = new ImageButton(ctx);
        b.setImageResource(resId);
        b.setColorFilter(tint);
        b.setScaleType(ImageButton.ScaleType.CENTER_INSIDE);
        b.setBackground(ovalStroke(SURFACE, BORDER));
        b.setPadding(dp(sizeDp * 0.22f), dp(sizeDp * 0.22f), dp(sizeDp * 0.22f), dp(sizeDp * 0.22f));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        b.setClickable(true); b.setFocusable(true);
        return b;
    }
    public ImageButton plainIcon(int resId, int tint, int sizeDp) {
        ImageButton b = new ImageButton(ctx);
        b.setImageResource(resId);
        b.setColorFilter(tint);
        b.setScaleType(ImageButton.ScaleType.CENTER_INSIDE);
        b.setBackground(round(0x00000000, 10));
        b.setPadding(dp(7), dp(7), dp(7), dp(7));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        b.setClickable(true); b.setFocusable(true);
        return b;
    }

    /** Card container: final CSS glass bg (--glass), 1px glass line, radius 26, padding 16 */
    public LinearLayout card() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(roundStroke(GLASS, 26, GLASS_LINE));
        l.setPadding(dp(16), dp(16), dp(16), dp(16));
        return l;
    }
    public View dashedDivider() {
        return new View(ctx) {
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                super.onDraw(canvas);
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                p.setColor(BORDER);
                p.setStrokeWidth(dp(1));
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(6), dp(4)}, 0));
                float y = getHeight() / 2f;
                canvas.drawLine(0, y, getWidth(), y, p);
            }
        };
    }
    /** 46x26 switch like .switch-slider (checked #2563EB) */
    public static class Toggle extends FrameLayout {
        final Ui ui;
        final View thumb;
        boolean checked = false;
        public interface Listener { void onToggle(boolean v); }
        Listener listener;
        public Toggle(Ui ui) {
            super(ui.ctx); this.ui = ui;
            setLayoutParams(new LinearLayout.LayoutParams(ui.dp(46), ui.dp(26)));
            setBackground(ui.round(0xFFCBD5E1, 999));
            thumb = new View(ui.ctx);
            thumb.setBackground(ui.oval(0xFFFFFFFF));
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(ui.dp(18), ui.dp(18));
            tp.leftMargin = ui.dp(4); tp.topMargin = ui.dp(4);
            addView(thumb, tp);
            setClickable(true);
            setOnClickListener(v -> {
                checked = !checked;
                apply(true);
                if (listener != null) listener.onToggle(checked);
            });
        }
        public void setOnToggle(Listener l) { listener = l; }
        public boolean isChecked() { return checked; }
        public void setCheckedSilent(boolean v) { checked = v; apply(false); }
        void apply(boolean animate) {
            setBackground(ui.round(checked ? 0xFF2563EB : (ui.dark ? 0xFF334155 : 0xFFCBD5E1), 999));
            final int from = ((FrameLayout.LayoutParams) thumb.getLayoutParams()).leftMargin;
            final int to = checked ? ui.dp(24) : ui.dp(4);
            if (!animate || from == to) {
                FrameLayout.LayoutParams tp = (FrameLayout.LayoutParams) thumb.getLayoutParams();
                tp.leftMargin = to; thumb.setLayoutParams(tp);
                return;
            }
            ValueAnimator va = ValueAnimator.ofInt(from, to);
            va.setDuration(180);
            va.addUpdateListener(a -> {
                FrameLayout.LayoutParams tp = (FrameLayout.LayoutParams) thumb.getLayoutParams();
                tp.leftMargin = (Integer) a.getAnimatedValue();
                thumb.setLayoutParams(tp);
            });
            va.start();
        }
    }
    /** conic-gradient processing ring (transparent 25% -> sky -> indigo -> pink), rotated by animator */
    public static class ProcessingRing extends View {
        final Ui ui;
        android.graphics.Paint paint;
        android.graphics.SweepGradient shader;
        public ProcessingRing(Ui ui) {
            super(ui.ctx); this.ui = ui;
            paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(ui.dp(4));
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            shader = new android.graphics.SweepGradient(w / 2f, h / 2f,
                new int[]{0x00000000, 0x00000000, 0xFF38BDF8, 0xFF818CF8, 0xFFE879F9, 0x00000000},
                new float[]{0f, 0.25f, 0.45f, 0.7f, 0.95f, 1f});
            paint.setShader(shader);
        }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            float sw = paint.getStrokeWidth();
            float inset = sw / 2f + ui.dp(1);
            canvas.drawArc(inset, inset, getWidth() - inset, getHeight() - inset, -90f, 360f, false, paint);
        }
    }
    public View divider() {
        View v = new View(ctx);
        v.setBackgroundColor(BORDER_LIGHT);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }
    public void pressScale(View v) {
        v.setOnTouchListener((view, ev) -> {
            if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).start();
            else if (ev.getAction() == android.view.MotionEvent.ACTION_UP || ev.getAction() == android.view.MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
            return false;
        });
    }

    /** Segmented control with sliding highlight thumb (Original/Refine/Learner, BN/EN). */
    public static class Segmented extends FrameLayout {
        public final java.util.List<TextView> buttons = new java.util.ArrayList<>();
        final View thumb;
        final Ui ui;
        int active = 0;
        public int thumbColor = 0xFF4F46E5;
        public int activeTextColor = 0xFFF5F5F5;
        public void setThumbColor(int c) {
            thumbColor = c;
            thumb.setBackground(ui.round(c, 999));
            placeThumb(false);
        }
        public void setActiveTextColor(int c) {
            activeTextColor = c;
            for (int i = 0; i < buttons.size(); i++)
                buttons.get(i).setTextColor(i == active ? c : ui.MUTED);
        }
        public Segmented(Ui ui) {
            super(ui.ctx); this.ui = ui;
            setBackground(ui.roundStroke(ui.GLASS, 999, ui.GLASS_LINE));
            setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            thumb = new View(ui.ctx);
            thumb.setBackground(ui.round(thumbColor, 999));
            thumb.setVisibility(INVISIBLE);
            addView(thumb, new FrameLayout.LayoutParams(0, 0));
            LinearLayout row = new LinearLayout(ui.ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            addView(row, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            setClipChildren(false);
            getViewTreeObserver().addOnGlobalLayoutListener(this::placeThumb);
        }
        public void addButton(String label) {
            TextView t = new TextView(ui.ctx);
            t.setText(label); t.setTextSize(13); t.setTypeface(ui.fSemi);
            t.setGravity(Gravity.CENTER);
            t.setIncludeFontPadding(true); // Bengali/Latin descenders must not clip in fixed-height segments
            t.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
            t.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
            t.setClickable(true); t.setFocusable(true);
            t.setTextColor(ui.MUTED);
            final int idx = buttons.size();
            t.setOnClickListener(v -> setActive(idx, true));
            buttons.add(t);
            ((LinearLayout) getChildAt(1)).addView(t);
        }
        public void setActive(int idx, boolean animate) {
            active = idx;
            for (int i = 0; i < buttons.size(); i++)
                buttons.get(i).setTextColor(i == idx ? activeTextColor : ui.MUTED);
            placeThumb(animate);
            if (clickListener != null) clickListener.onSegment(idx);
        }
        public interface Click { void onSegment(int idx); }
        public Click clickListener;
        public void setClickListener(Click c) { clickListener = c; }
        boolean animatingThumb = false;
        void placeThumb() { if (!animatingThumb) placeThumb(false); }
        void placeThumb(boolean animate) {
            if (active < 0) { thumb.setVisibility(INVISIBLE); return; }
            if (buttons.isEmpty() || active >= buttons.size()) return;
            TextView b = buttons.get(active);
            // thumb & row are both children of the same padded content box, so offsets match directly
            int bl = b.getLeft(), bt = b.getTop(), bw = b.getWidth(), bh = b.getHeight();
            if (bw == 0) { thumb.setVisibility(INVISIBLE); return; }
            int x = bl, y = bt;
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) thumb.getLayoutParams();
            if (!animate || thumb.getVisibility() == INVISIBLE || p.width == 0) {
                p.width = bw; p.height = bh; p.leftMargin = x; p.topMargin = y;
                thumb.setLayoutParams(p); thumb.setVisibility(VISIBLE);
                thumb.setTranslationX(0);
                return;
            }
            final int fromX = p.leftMargin, fromW = p.width, fromY = p.topMargin, fromH = p.height;
            final int toX = x, toY = y, toW = bw, toH = bh;
            animatingThumb = true;
            ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
            va.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) { animatingThumb = false; placeThumb(false); }
                @Override public void onAnimationCancel(Animator a) { animatingThumb = false; }
            });
            va.setDuration(280);
            va.setInterpolator(new DecelerateInterpolator());
            va.addUpdateListener(a -> {
                float f = (Float) a.getAnimatedValue();
                FrameLayout.LayoutParams pp = (FrameLayout.LayoutParams) thumb.getLayoutParams();
                pp.leftMargin = (int) (fromX + (toX - fromX) * f);
                pp.topMargin = (int) (fromY + (toY - fromY) * f);
                pp.width = (int) (fromW + (toW - fromW) * f);
                pp.height = (int) (fromH + (toH - fromH) * f);
                thumb.setLayoutParams(pp);
            });
            va.start();
        }
        public TextView buttonAt(int i) { return buttons.get(i); }
    }

    public static String maskKey(String key) {
        if (key == null || key.isEmpty()) return "";
        return key.length() <= 10 ? "••••••" : key.substring(0, 6) + "••••••" + key.substring(key.length() - 4);
    }
    public static int argb(int a, int r, int g, int b) { return Color.argb(a, r, g, b); }
}

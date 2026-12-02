package org.telegram.ui.Components.blur3.drawable;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.NinePatchDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.utils.RadiiUtils;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.Blur3HashImpl;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.utils.NinePatchBuilder;
import org.telegram.utils.glass.GlassDrawable;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.source.GlassSourceBitmap;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.utils.glass.source.GlassSourceWrapped;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/** A tinted, rounded background with optional blur, shadow and top and bottom highlights. */
public class BlurredBackgroundDrawable extends GlassDrawable implements Theme.Colorable {
    private final GlassSource frostedSource;
    private final GlassSource staticSource;
    private GlassSource source;

    public BlurredBackgroundDrawable(@NonNull GlassSource source) {
        this(source, source);
    }

    public BlurredBackgroundDrawable(@NonNull GlassSource frostedSource, @NonNull GlassSource staticSource) {
        this.frostedSource = frostedSource;
        this.staticSource = staticSource;
        source = pickSource();

        boundProps.strokeWidthTop = dpf2(1);
        boundProps.strokeWidthBottom = dpf2(2 / 3f);

        shadowLayerRadius = dpf2(1);
        shadowLayerDx = 0;
        shadowLayerDy = dpf2(1 / 3f);
    }

    @Override
    public void getBoundsWithPaddingInset(@NonNull Rect rect) {
        rect.set(boundProps.boundsWithPadding);
    }

    private boolean clipToOutline = true;

    public BlurredBackgroundDrawable setClipToOutline(boolean clipToOutline) {
        this.clipToOutline = clipToOutline;
        if (renderNodeImpl != null) {
            renderNodeImpl.setClipToOutline(clipToOutline);
        }
        return this;
    }

    public BlurredBackgroundDrawable setPadding(int padding) {
        if (boundProps.padding != padding) {
            boundProps.padding = padding;
            boundProps.build();

            onBoundPropsChanged();
        }
        return this;
    }

    public BlurredBackgroundDrawable setHasPadding(boolean hasPadding) {
        boundProps.hasPadding = hasPadding;
        return this;
    }

    @Override
    public boolean getPadding(@NonNull Rect padding) {
        padding.set(boundProps.padding, boundProps.padding, boundProps.padding, boundProps.padding);
        return boundProps.hasPadding;
    }

    public BlurredBackgroundDrawable setRadius(float radius) {
        Arrays.fill(boundProps.radii, radius);
        boundProps.build();

        onBoundPropsChanged();
        return this;
    }

    public BlurredBackgroundDrawable setRadius(float topLeft, float topRight, float bottomRight, float bottomLeft) {
        boundProps.radii[0] = boundProps.radii[1] = topLeft;
        boundProps.radii[2] = boundProps.radii[3] = topRight;
        boundProps.radii[4] = boundProps.radii[5] = bottomRight;
        boundProps.radii[6] = boundProps.radii[7] = bottomLeft;
        boundProps.build();

        onBoundPropsChanged();
        return this;
    }

    public BlurredBackgroundDrawable setRadius(float topLeft, float topRight, float bottomRight, float bottomLeft, boolean forceBottomZero) {
        boundProps.radii[0] = boundProps.radii[1] = topLeft;
        boundProps.radii[2] = boundProps.radii[3] = topRight;
        boundProps.radii[4] = boundProps.radii[5] = forceBottomZero ? 0 : bottomRight;
        boundProps.radii[6] = boundProps.radii[7] = forceBottomZero ? 0 : bottomLeft;
        boundProps.build();

        onBoundPropsChanged();
        return this;
    }



    public Rect getPaddedBounds() {
        return boundProps.boundsWithPadding;
    }

    public Path getPath() {
        return boundProps.path;
    }

    @Override
    protected final void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        boundProps.bounds.set(bounds);
        boundProps.build();

        onBoundPropsChanged();
    }

    private void onBoundPropsChanged() {
        if (renderNodeImpl != null) {
            renderNodeImpl.onBoundPropsChanged();
        }
    }

    @Override
    protected void onSourceOffsetChange(float sourceOffsetX, float sourceOffsetY) {
        if (renderNodeImpl != null) {
            renderNodeImpl.invalidate();
        }
    }

    public GlassSource getSource() {
        return source;
    }

    public GlassSource getUnwrappedSource() {
        return unwrap(source);
    }

    private static GlassSource unwrap(GlassSource source) {
        while (source instanceof GlassSourceWrapped) {
            source = ((GlassSourceWrapped) source).getSource();
        }
        return source;
    }



    /* Colors */

    private BlurredBackgroundColorProvider colorProvider;
    private int shadowColor, backgroundColor, strokeColorTop, strokeColorBottom;
    public BlurredBackgroundColorProvider getColorProvider() {
        return colorProvider;
    }

    public BlurredBackgroundDrawable setColorProvider(BlurredBackgroundColorProvider colorProvider) {
        this.colorProvider = colorProvider;
        updateColors();

        if (colorProvider instanceof BlurredBackgroundProvider) {
            BlurredBackgroundProvider provider = (BlurredBackgroundProvider) colorProvider;
            setStrokeWidth(provider.getStrokeWidthTop(), provider.getStrokeWidthBottom());
            setShadowParams(provider.getShadowRadius(), provider.getShadowDx(), provider.getShadowDy());
        }
        return this;
    }

    private int outsetX, outsetY;

    public BlurredBackgroundDrawable setOutset(int dx, int dy) {
        this.outsetX = dx;
        this.outsetY = dy;

        return this;
    }

    public int getOutsetX() {
        return outsetX;
    }

    public int getOutsetY() {
        return outsetY;
    }

    private int themeGeneration = org.telegram.ui.ActionBar.ThemeBind.generation();

    /**
     * Called at the start of draw: drawables held in fields and drawn manually (not a view background) are not reached by
     * the theme dispatcher, so they refresh their colors themselves once per theme update.
     */
    private void checkThemeColors() {
        final int generation = org.telegram.ui.ActionBar.ThemeBind.generation();
        if (themeGeneration != generation) {
            themeGeneration = generation;
            try {
                updateColors();
            } catch (Exception e) {
                org.telegram.messenger.FileLog.e(e);
            }
        }
    }

    @Override
    public void updateColors() {
        themeGeneration = org.telegram.ui.ActionBar.ThemeBind.generation();
        if (colorProvider == null) return;
        if (colorProvider instanceof BlurredBackgroundColorProviderThemed) {
            ((BlurredBackgroundColorProviderThemed) colorProvider).updateColors();
        }

        backgroundColor = colorProvider.getBackgroundColor();
        shadowColor = colorProvider.getShadowColor();
        strokeColorTop = colorProvider.getStrokeColorTop();
        strokeColorBottom = colorProvider.getStrokeColorBottom();
        if (colorProvider instanceof BlurredBackgroundProvider) {
            final BlurredBackgroundProvider provider = (BlurredBackgroundProvider) colorProvider;
            setShadowParams(provider.getShadowRadius(), provider.getShadowDx(), provider.getShadowDy());
        }
        if (renderNodeImpl != null) {
            renderNodeImpl.onColorsChanged();
        }
    }



    /* Bound Props */

    private final Props boundProps = new Props();

    private static class Props {
        final Rect bounds = new Rect();
        final float[] radii = new float[8];
        int padding;
        boolean hasPadding;
        float strokeWidthTop;
        float strokeWidthBottom;

        final Path path = new Path();
        boolean radiiAreSame = true;
        final Rect boundsWithPadding = new Rect();
        final Path strokePathTop = new Path();
        final Path strokePathBottom = new Path();
        private final float[] tmpRadii = new float[8];

        void build() {
            radiiAreSame = RadiiUtils.radiiAreSame(radii);
            boundsWithPadding.set(bounds);
            boundsWithPadding.inset(padding, padding);

            path.rewind();
            path.addRoundRect(
                    boundsWithPadding.left, boundsWithPadding.top,
                    boundsWithPadding.right, boundsWithPadding.bottom,
                    radii, Path.Direction.CW);
            path.close();

            strokePathTop.rewind();
            strokePathBottom.rewind();
            if (boundsWithPadding.isEmpty()) {
                return;
            }
            final float radiusMax = Math.min(boundsWithPadding.width(), boundsWithPadding.height()) / 2f;

            Arrays.fill(tmpRadii, 0);
            tmpRadii[0] = radii[0]; tmpRadii[1] = radii[1]; tmpRadii[2] = radii[2]; tmpRadii[3] = radii[3];
            if (radiiAreSame && radii[0] > radiusMax) {
                tmpRadii[0] = tmpRadii[1] = tmpRadii[2] = tmpRadii[3] = radiusMax;
            }
            strokePathTop.addRoundRect(
                boundsWithPadding.left, boundsWithPadding.top, boundsWithPadding.right,
                Math.min(boundsWithPadding.top + radii[0], boundsWithPadding.bottom), tmpRadii, Path.Direction.CW);
            strokePathTop.addRoundRect(
                boundsWithPadding.left, boundsWithPadding.top + strokeWidthTop, boundsWithPadding.right,
                Math.min(boundsWithPadding.top + radii[0], boundsWithPadding.bottom), tmpRadii, Path.Direction.CCW);
            strokePathTop.close();

            Arrays.fill(tmpRadii, 0);
            tmpRadii[4] = radii[4]; tmpRadii[5] = radii[5]; tmpRadii[6] = radii[6]; tmpRadii[7] = radii[7];
            if (radiiAreSame && radii[0] > radiusMax) {
                tmpRadii[4] = tmpRadii[5] = tmpRadii[6] = tmpRadii[7] = radiusMax;
            }
            strokePathBottom.addRoundRect(
                boundsWithPadding.left, Math.max(boundsWithPadding.bottom - radii[4], boundsWithPadding.top),
                boundsWithPadding.right, boundsWithPadding.bottom, tmpRadii, Path.Direction.CW);
            strokePathBottom.addRoundRect(
                boundsWithPadding.left, Math.max(boundsWithPadding.bottom - radii[4], boundsWithPadding.top),
                boundsWithPadding.right, boundsWithPadding.bottom - strokeWidthBottom, tmpRadii, Path.Direction.CCW);
            strokePathBottom.close();
        }

        void drawShadows(Canvas canvas, Paint paint, boolean useInAppKeyboardOptimization) {
            if (useInAppKeyboardOptimization) {
                final float bottom = MathUtils.clamp(boundsWithPadding.top + radii[0] * 2,
                        boundsWithPadding.top, boundsWithPadding.bottom);

                canvas.save();
                canvas.clipRect(bounds.left, bounds.top, bounds.right, bottom);
                canvas.drawRoundRect(boundsWithPadding.left, boundsWithPadding.top,
                        boundsWithPadding.right, bottom, radii[0], radii[0], paint);
                canvas.restore();
            } else {
                draw(canvas, paint);
            }
        }

        void draw(Canvas canvas, Paint paint) {
            if (radiiAreSame) {
                canvas.drawRoundRect(
                    boundsWithPadding.left,
                    boundsWithPadding.top,
                    boundsWithPadding.right,
                    boundsWithPadding.bottom,
                    radii[0], radii[0], paint);
            } else {
                canvas.drawPath(path, paint);
            }
        }
    }



    /* Outline */

    private ViewOutlineProvider viewOutlineProvider;

    public ViewOutlineProvider getViewOutlineProvider() {
        if (viewOutlineProvider == null) {
            viewOutlineProvider = new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    BlurredBackgroundDrawable.this.getOutline(outline);
                }
            };
        }
        return viewOutlineProvider;
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        BlurredBackgroundDrawable.getOutline(outline, boundProps.boundsWithPadding, boundProps.radii);
    }

    private static Path tmpPath = new Path();
    private static void getOutline(Outline outline, Rect rect, float[] radii) {
        final boolean radiiAreSame = RadiiUtils.radiiAreSame(radii);
        if (radiiAreSame) {
            outline.setRoundRect(rect, Math.min(radii[0], Math.min(rect.width(), rect.height()) / 2f));
        } else {
            if (tmpPath == null) {
                tmpPath = new Path();
            } else {
                tmpPath.rewind();
            }
            tmpPath.addRoundRect(
                rect.left, rect.top,
                rect.right, rect.bottom,
                radii, Path.Direction.CW
            );
            outline.setConvexPath(tmpPath);
        }
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {

    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }



    /* Shadow and stroke params */

    private boolean inAppKeyboardOptimization;

    public void enableInAppKeyboardOptimization() {
        inAppKeyboardOptimization = true;
    }

    private float shadowLayerRadius;
    private float shadowLayerDx;
    private float shadowLayerDy;
    private float shadowAlpha = 1.0f;

    public void setShadowParams(float radius, float dx, float dy) {
        shadowLayerRadius = radius;
        shadowLayerDx = dx;
        shadowLayerDy = dy;
    }

    public void setShadowAlpha(float alpha) {
        shadowAlpha = alpha;
    }

    public void setStrokeWidth(float strokeWidthTop, float strokeWidthBottom) {
        if (boundProps.strokeWidthTop == strokeWidthTop && boundProps.strokeWidthBottom == strokeWidthBottom) {
            return;
        }
        boundProps.strokeWidthTop = strokeWidthTop;
        boundProps.strokeWidthBottom = strokeWidthBottom;
        boundProps.build();
        onBoundPropsChanged();
        invalidateSelf();
    }

    public static void drawStroke(
        Canvas canvas,
        float left, float top, float right, float bottom,
        float[] radii, float strokeWidth, boolean isTop,
        Paint paint
    ) {

        final boolean radiiAreSame = isTop ?
            radii[0] == radii[1] && radii[1] == radii[2] && radii[2] == radii[3]:
            radii[4] == radii[5] && radii[5] == radii[6] && radii[6] == radii[7];

        final float strokeHalf = strokeWidth / 2f;

        if (isTop) {
            // float topLeft, float topRight, float bottomRight, float bottomLeft

            if (radiiAreSame) {
                canvas.save();
                if (canvas.clipRect(left, top, right, MathUtils.clamp(top + radii[0] * 2, top, bottom))) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top + strokeHalf,
                            right + strokeHalf,
                            bottom + strokeHalf,
                            radii[0], radii[0],
                            paint
                    );
                }
                canvas.restore();
            } else {
                final float cx = (left + right) / 2f;
                canvas.save();
                if (canvas.clipRect(left, top, cx, MathUtils.clamp(top + radii[0] * 2, top, bottom))) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top + strokeHalf,
                            right + strokeHalf,
                            bottom + strokeHalf,
                            radii[0], radii[1],
                            paint
                    );
                }
                canvas.restore();
                canvas.save();
                if (canvas.clipRect(cx, top, right, MathUtils.clamp(top + radii[0] * 2, top, bottom))) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top + strokeHalf,
                            right + strokeHalf,
                            bottom + strokeHalf,
                            radii[2], radii[3],
                            paint
                    );
                }
                canvas.restore();
            }
        } else {
            if (radiiAreSame) {
                canvas.save();
                if (canvas.clipRect(left, MathUtils.clamp(bottom - radii[4] * 2, top, bottom), right, bottom)) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top - strokeHalf,
                            right + strokeHalf,
                            bottom - strokeHalf,
                            radii[4], radii[4],
                            paint
                    );
                }
                canvas.restore();
            } else {
                final float cx = (left + right) / 2f;
                canvas.save();
                if (canvas.clipRect(left, MathUtils.clamp(bottom - radii[4] * 2, top, bottom), cx, bottom)) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top - strokeHalf,
                            right + strokeHalf,
                            bottom - strokeHalf,
                            radii[6], radii[7],
                            paint
                    );
                }
                canvas.restore();
                canvas.save();
                if (canvas.clipRect(cx, MathUtils.clamp(bottom - radii[4] * 2, top, bottom), right, bottom)) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top - strokeHalf,
                            right + strokeHalf,
                            bottom - strokeHalf,
                            radii[4], radii[5],
                            paint
                    );
                }
                canvas.restore();
            }
        }
    }

    public static void drawStroke(Canvas canvas, RectF rect,
                                     float radii, float strokeWidth, boolean isTop, Paint paint) {
        drawStroke(canvas, rect.left, rect.top, rect.right, rect.bottom, radii, strokeWidth, isTop, paint);
    }

    public static void drawStroke(Canvas canvas, float left, float top, float right, float bottom,
                                     float radii, float strokeWidth, boolean isTop, Paint paint) {
        final float strokeHalf = strokeWidth / 2f;
        canvas.save();
        if (isTop) {
            if (canvas.clipRect(left - strokeHalf, top, right + strokeHalf, MathUtils.clamp(top + radii * 2, top, bottom))) {
                canvas.drawRoundRect(
                    left - strokeHalf,
                    top + strokeHalf,
                    right + strokeHalf,
                    bottom + strokeHalf,
                    radii, radii,
                    paint
                );
            }
        } else {
            if (canvas.clipRect(left - strokeHalf, MathUtils.clamp(bottom - radii * 2, top, bottom), right + strokeHalf, bottom)) {
                canvas.drawRoundRect(
                    left - strokeHalf,
                    top - strokeHalf,
                    right + strokeHalf,
                    bottom - strokeHalf,
                    radii, radii,
                    paint
                );
            }
        }
        canvas.restore();
    }



    private int glassSettingsGeneration = GlassEngine.getGlassSettingsGenerationId();

    private GlassSource pickSource() {
        if (!getGlassSettings().isBlurEnabled) {
            return staticSource;
        }
        return frostedSource;
    }

    @Override
    protected void onGlassSettingsChanged(GlassSettings glassSettings) {
        implInvalidated = true;
        // the tint depends on them too
        updateColors();
        invalidateSelf();
    }

    /** Drawables drawn by hand are not reached by the engine: they see a change of the settings when drawn. */
    private void checkGlassSettings() {
        final int generation = GlassEngine.getGlassSettingsGenerationId();
        if (glassSettingsGeneration != generation) {
            glassSettingsGeneration = generation;
            setGlassSettings(GlassEngine.getCurrentGlassSettings());
        }
    }



    /* Display list (the render node implementation records, the others draw directly) */

    @Override
    public boolean shouldHaveDisplayList() {
        return resolveImpl() == renderNodeImpl && renderNodeImpl != null;
    }

    @Override
    public void buildDisplayList() {
        updateDisplayList();
    }

    @Override
    public boolean hasDisplayList() {
        return resolveImpl() != renderNodeImpl || renderNodeImpl == null || renderNodeImpl.hasDisplayList();
    }

    public void updateDisplayList() {
        if (resolveImpl() == renderNodeImpl && renderNodeImpl != null) {
            renderNodeImpl.record();
        }
    }

    /** Records the glass again on its next draw, e.g. when what is behind it changed without a scroll. */
    public void invalidateDisplayList() {
        if (renderNodeImpl != null) {
            renderNodeImpl.invalidate();
        }
    }

    @Override
    protected void onAlphaChanged(int oldAlpha, int alpha) {
        if (renderNodeImpl != null) {
            renderNodeImpl.setAlpha(alpha / 255f);
        }
    }



    /* Drawing */

    private final Paint paintStrokeFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    @Override
    public void draw(@NonNull Canvas canvas) {
        checkThemeColors();
        checkGlassSettings();
        if (boundProps.boundsWithPadding.isEmpty()) {
            return;
        }

        Impl impl = resolveImpl();
        GlassSource drawn = source;
        if (impl == renderNodeImpl && !canvas.isHardwareAccelerated()) {
            // a capture into a bitmap: the source's own fallback, drawn as such a source is drawn
            drawn = softwareSource(getUnwrappedSource());
            impl = directImpl(drawn);
        }
        impl.draw(canvas, drawn);
        if (impl != renderNodeImpl && impl != canvasImpl) {
            drawStrokeInternalIfNeeded(canvas);
        }
    }

    private void drawStrokeInternalIfNeeded(Canvas canvas) {
        final int strokeColorTop = Theme.multAlpha(this.strokeColorTop, getAlpha() / 255f);
        final int strokeColorBottom = Theme.multAlpha(this.strokeColorBottom, getAlpha() / 255f);

        if (Color.alpha(strokeColorTop) > 0) {
            paintStrokeFill.setColor(strokeColorTop);
            canvas.drawPath(boundProps.strokePathTop, paintStrokeFill);
        }
        if (Color.alpha(strokeColorBottom) > 0) {
            paintStrokeFill.setColor(strokeColorBottom);
            canvas.drawPath(boundProps.strokePathBottom, paintStrokeFill);
        }
    }

    private static GlassSource softwareSource(GlassSource source) {
        source = unwrap(source);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && source instanceof GlassSourceRenderNode) {
            final GlassSource fallback = ((GlassSourceRenderNode) source).getFallbackSource();
            return fallback != null ? unwrap(fallback) : source;
        }
        return source;
    }

    private Impl impl;
    private boolean implInvalidated = true;
    private GlassSource resolvedFor;
    private boolean resolvedOpaque;

    private final ImplColor colorImpl = new ImplColor();
    private ImplBitmap bitmapImpl;
    private ImplCanvas canvasImpl;
    // typed as Impl: the render node one is only loaded on Android 10+
    private Impl renderNodeImpl;

    /**
     * The implementation for the source as it is now: a wrapped source may change, a tint may become opaque (the glass
     * without blur), or blur may be disabled.
     */
    private Impl resolveImpl() {
        if (implInvalidated) {
            final GlassSource picked = pickSource();
            if (source != picked) {
                source = picked;
                invalidateDisplayList();
            }
        }
        final GlassSource unwrapped = getUnwrappedSource();
        final boolean opaque = Color.alpha(backgroundColor) == 255;
        if (impl == null || implInvalidated || resolvedFor != unwrapped || resolvedOpaque != opaque) {
            implInvalidated = false;
            resolvedFor = unwrapped;
            resolvedOpaque = opaque;

            final Impl newImpl;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && source instanceof BlurredBackgroundDrawableViewFactory.DrawableOwner
                    && !(unwrapped instanceof GlassSourceColor) && !(unwrapped instanceof GlassSourceBitmap)) {
                // the source records into its drawables and tells them when to record again
                if (renderNodeImpl == null) {
                    renderNodeImpl = createRenderNodeImpl();
                }
                newImpl = renderNodeImpl;
            } else {
                newImpl = directImpl(unwrapped);
            }
            if (impl != newImpl && impl != null) {
                impl.discard();
            }
            impl = newImpl;
        }
        return impl;
    }

    /** The implementation drawing the source directly. */
    private Impl directImpl(GlassSource source) {
        source = unwrap(source);
        if (Color.alpha(backgroundColor) == 255 || source instanceof GlassSourceColor) {
            return colorImpl;
        }
        if (source instanceof GlassSourceBitmap) {
            if (bitmapImpl == null) {
                bitmapImpl = new ImplBitmap();
            }
            return bitmapImpl;
        }
        if (canvasImpl == null) {
            canvasImpl = new ImplCanvas();
        }
        return canvasImpl;
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private Impl createRenderNodeImpl() {
        final Impl impl = new ImplRenderNode();
        impl.setClipToOutline(clipToOutline);
        impl.setAlpha(getAlpha() / 255f);
        impl.onBoundPropsChanged();
        return impl;
    }

    private abstract static class Impl {
        abstract void draw(Canvas canvas, GlassSource source);

        void discard() {

        }

        /* The render node implementation's own */

        void setClipToOutline(boolean clipToOutline) {

        }

        void setAlpha(float alpha) {

        }

        void invalidate() {

        }

        boolean hasDisplayList() {
            return true;
        }

        void record() {

        }

        void onBoundPropsChanged() {

        }

        void onColorsChanged() {

        }
    }

    /** An opaque tint or a color source: the fill and the shadow as a nine-patch, baked once per color. */
    private final class ImplColor extends Impl {
        private final Blur3HashImpl hashBuilder = new Blur3HashImpl();
        private final Rect ninePatchPadding = new Rect();
        private NinePatchDrawable ninePatch;
        private long ninePatchHash;
        private final Bitmap[] ninePatchRef = new Bitmap[1];

        @Override
        void draw(Canvas canvas, GlassSource source) {
            final GlassSource unwrapped = unwrap(source);
            final int sourceColor = Color.alpha(backgroundColor) != 255 && unwrapped instanceof GlassSourceColor
                ? ((GlassSourceColor) unwrapped).getColor() : 0;
            drawFill(canvas, ColorUtils.compositeColors(backgroundColor, sourceColor));
        }

        /** The fill (may be transparent: the shadow alone) in the shape. */
        void drawFill(Canvas canvas, int fillColor) {
            final int effectiveShadowColor = Theme.multAlpha(shadowColor, shadowAlpha);
            if (Color.alpha(fillColor) == 0 && Color.alpha(effectiveShadowColor) == 0) {
                return;
            }
            final NinePatchDrawable ninePatch = check(fillColor, effectiveShadowColor);
            final Rect b = boundProps.boundsWithPadding;
            ninePatch.setBounds(
                b.left - ninePatchPadding.left,
                b.top - ninePatchPadding.top,
                b.right + ninePatchPadding.right,
                b.bottom + ninePatchPadding.bottom
            );
            ninePatch.setAlpha(getAlpha());
            ninePatch.draw(canvas);
        }

        /** The fill (may be transparent) with the shadow, for the current radii and shadow. */
        NinePatchDrawable check(int fillColor, int effectiveShadowColor) {
            hashBuilder.start();
            hashBuilder.add(fillColor);
            hashBuilder.add(effectiveShadowColor);
            hashBuilder.add(boundProps.radii);
            hashBuilder.addF(shadowLayerRadius);
            hashBuilder.addF(shadowLayerDx);
            hashBuilder.addF(shadowLayerDy);
            final long hash = hashBuilder.get();

            if (ninePatch == null || ninePatchHash != hash) {
                ninePatchHash = hash;
                final int colorHint = Color.alpha(fillColor) == 255 ? fillColor : NinePatchBuilder.NO_COLOR;
                ninePatch = NinePatchBuilder.createNinePatch(
                    ninePatchRef,
                    fillColor,
                    boundProps.radii,
                    shadowLayerRadius,
                    effectiveShadowColor,
                    shadowLayerDx,
                    shadowLayerDy,
                    colorHint
                );
                ninePatch.getPadding(ninePatchPadding);
            }
            return ninePatch;
        }
    }

    /** A bitmap source: its shader in the shape, over the shadow of a transparent nine-patch. */
    private final class ImplBitmap extends Impl {
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix shaderMatrix = new Matrix();
        private WeakReference<Bitmap> bitmapInShader = new WeakReference<>(null);
        private @Nullable BitmapShader bitmapShader;

        {
            bitmapPaint.setFilterBitmap(true);
        }

        @Override
        void draw(Canvas canvas, GlassSource s) {
            final GlassSourceBitmap source = (GlassSourceBitmap) unwrap(s);
            final int alpha = getAlpha();
            final Bitmap newBitmap = source.getBitmap();
            if (newBitmap != bitmapInShader.get()) {
                bitmapInShader = new WeakReference<>(newBitmap);
                if (newBitmap != null && !newBitmap.isRecycled()) {
                    bitmapShader = new BitmapShader(newBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    bitmapPaint.setShader(bitmapShader);
                } else {
                    bitmapShader = null;
                    bitmapPaint.setShader(null);
                }
            }

            if (Color.alpha(shadowColor) > 0) {
                colorImpl.drawFill(canvas, 0);
            }

            if (bitmapShader != null && newBitmap != null && !newBitmap.isRecycled() && alpha > 0) {
                shaderMatrix.set(source.getMatrix());
                shaderMatrix.postTranslate(-getSourceOffsetX(), -getSourceOffsetY());
                bitmapShader.setLocalMatrix(shaderMatrix);
                bitmapPaint.setAlpha(alpha);
                boundProps.draw(canvas, bitmapPaint);
            }

            final int backgroundColor = Theme.multAlpha(BlurredBackgroundDrawable.this.backgroundColor, alpha / 255f);
            if (Color.alpha(backgroundColor) > 0) {
                fillPaint.setColor(backgroundColor);
                boundProps.draw(canvas, fillPaint);
            }
        }
    }

    /** Any source: drawn into the shape on every draw, under the tint. */
    private final class ImplCanvas extends Impl {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        {
            shadowPaint.setColor(0);
        }

        @Override
        void draw(Canvas canvas, GlassSource source) {
            final int alpha = getAlpha();
            if (alpha == 0) {
                return;
            }

            final int backgroundColor = Theme.multAlpha(BlurredBackgroundDrawable.this.backgroundColor, alpha / 255f);
            if (Color.alpha(shadowColor) > 0 && alpha == 255 && shadowAlpha > 0) {
                shadowPaint.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, Theme.multAlpha(shadowColor, shadowAlpha));
                boundProps.drawShadows(canvas, shadowPaint, inAppKeyboardOptimization);
            }

            final Rect b = boundProps.boundsWithPadding;
            final float sL = b.left + getSourceOffsetX();
            final float sT = b.top + getSourceOffsetY();
            final float sR = b.right + getSourceOffsetX();
            final float sB = b.bottom + getSourceOffsetY();

            final boolean needSaveLayer = alpha != 255;
            if (needSaveLayer) {
                canvas.saveLayerAlpha(b.left, b.top, b.right, b.bottom, alpha);
            }

            canvas.save();
            canvas.clipPath(boundProps.path);
            canvas.translate(b.left, b.top);
            canvas.translate(-sL, -sT);
            source.draw(canvas, sL, sT, sR, sB);
            canvas.restore();

            if (Color.alpha(backgroundColor) > 0) {
                fillPaint.setColor(backgroundColor);
                boundProps.draw(canvas, fillPaint);
            }

            drawStrokeInternalIfNeeded(canvas);
            if (needSaveLayer) {
                canvas.restore();
            }
        }
    }

    /**
     * A source that keeps track of its drawables (Android 10+): recorded into a render node, recorded again when the
     * source, the bounds, the position or the colors change.
     */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    private final class ImplRenderNode extends Impl {
        private final Outline outline = new Outline();
        private final Rect outlineRect = new Rect();
        private final RenderNode renderNode = new RenderNode("BlurredNode");
        private final Paint paintShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint paintStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean invalidated = true;


        ImplRenderNode() {
            renderNode.setClipToOutline(true);
            renderNode.setClipToBounds(true);
            paintShadow.setColor(0);
            paintStroke.setStyle(Paint.Style.STROKE);
        }

        @Override
        void setClipToOutline(boolean clipToOutline) {
            renderNode.setClipToOutline(clipToOutline);
        }

        @Override
        void setAlpha(float alpha) {
            renderNode.setAlpha(alpha);
        }

        @Override
        void invalidate() {
            invalidated = true;
        }

        @Override
        boolean hasDisplayList() {
            return renderNode.hasDisplayList();
        }

        @Override
        void onBoundPropsChanged() {
            final Rect b = boundProps.boundsWithPadding;
            outlineRect.set(0, 0, b.width(), b.height());
            getOutline(outline, outlineRect, boundProps.radii);
            outline.setAlpha(1);

            if (!b.isEmpty()) {
                renderNode.setPosition(0, 0, b.width(), b.height());
                renderNode.setOutline(outline);
                invalidated = true;
            }
        }

        @Override
        void onColorsChanged() {
            invalidated = true;
        }

        @Override
        void record() {
            invalidated = false;
            final Rect b = boundProps.boundsWithPadding;
            final float sL = b.left + getSourceOffsetX();
            final float sT = b.top + getSourceOffsetY();
            final float sR = b.right + getSourceOffsetX();
            final float sB = b.bottom + getSourceOffsetY();

            final Canvas c = renderNode.beginRecording();
            if (Color.alpha(backgroundColor) < 255) {
                c.save();
                c.translate(-sL, -sT);
                source.draw(c, sL, sT, sR, sB);
                c.restore();
            }
            if (Color.alpha(backgroundColor) != 0) {
                c.drawColor(backgroundColor);
            }
            if (strokeColorTop != 0) {
                paintStroke.setColor(strokeColorTop);
                paintStroke.setStrokeWidth(boundProps.strokeWidthTop);
                drawStroke(c, 0, 0, b.width(), b.height(), boundProps.radii,
                        boundProps.strokeWidthTop, true, paintStroke);
            }
            if (strokeColorBottom != 0) {
                paintStroke.setColor(strokeColorBottom);
                paintStroke.setStrokeWidth(boundProps.strokeWidthBottom);
                drawStroke(c, 0, 0, b.width(), b.height(), boundProps.radii,
                        boundProps.strokeWidthBottom, false, paintStroke);
            }
            renderNode.endRecording();
        }

        @Override
        void draw(Canvas canvas, GlassSource source) {
            if (!renderNode.hasDisplayList() || invalidated) {
                record();
            }

            final int color = Theme.multAlpha(shadowColor, renderNode.getAlpha() * shadowAlpha);
            if (Color.alpha(color) != 0) {
                paintShadow.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, color);
                boundProps.drawShadows(canvas, paintShadow, inAppKeyboardOptimization);
            }

            final Rect b = boundProps.boundsWithPadding;
            canvas.save();
            canvas.translate(b.left, b.top);
            canvas.drawRenderNode(renderNode);
            canvas.restore();
        }

        @Override
        void discard() {
            renderNode.discardDisplayList();
            invalidated = true;
        }
    }
}

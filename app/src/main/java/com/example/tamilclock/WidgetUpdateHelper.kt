package com.example.tamilclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateFormat
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object WidgetUpdateHelper {

    private const val TAG = "WidgetUpdateHelper"

    const val ACTION_WIDGET_TRANSITION_TICK =
        "com.example.tamilclock.action.WIDGET_TRANSITION_TICK"
    private const val REQ_CODE_TRANSITION_ALARM = 4041
    private const val PRE_S_MAX_DIAL_PX = 512

    private val NEON_GREEN = Color.parseColor("#39FF14")
    private val TEAL_NEON = Color.parseColor("#00F5D4")

    private val SLOT_AUSPICIOUS_DARK = Color.parseColor("#69F0AE")
    private val SLOT_AUSPICIOUS_LIGHT = Color.parseColor("#1B5E20")
    private val SLOT_CAUTION_DARK = Color.parseColor("#FF5252")
    private val SLOT_CAUTION_LIGHT = Color.parseColor("#B71C1C")

    // Single shared 3-hand vector set across all widget sizes & analog faces
    private val COMMON_HOUR_HAND_RES = R.drawable.ic_clock_hand_tintable
    private val COMMON_MINUTE_HAND_RES = R.drawable.ic_clock_hand_minute
    private val COMMON_SECOND_HAND_RES = R.drawable.ic_clock_hand_second

    // -------------------------------------------------------------
    // COMMON HELPERS
    // -------------------------------------------------------------

    private fun getPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getTransitionPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WidgetProvider4x4::class.java).apply {
            action = ACTION_WIDGET_TRANSITION_TICK
            component = ComponentName(context, WidgetProvider4x4::class.java)
        }
        return PendingIntent.getBroadcast(
            context,
            REQ_CODE_TRANSITION_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun RemoteViews.findId(
        context: Context,
        idName: String
    ): Int {
        return context.resources.getIdentifier(
            idName,
            "id",
            context.packageName
        )
    }

    private fun RemoteViews.safeSetText(
        context: Context,
        idName: String,
        text: CharSequence
    ) {
        val id = findId(context, idName)
        if (id != 0) setTextViewText(id, text)
    }

    private fun RemoteViews.safeSetTextColor(
        context: Context,
        idName: String,
        color: Int
    ) {
        val id = findId(context, idName)
        if (id != 0) setTextColor(id, color)
    }

    private fun RemoteViews.safeSetVisibility(
        context: Context,
        idName: String,
        visibility: Int
    ) {
        val id = findId(context, idName)
        if (id != 0) setViewVisibility(id, visibility)
    }

    private fun RemoteViews.safeSetImageBitmap(
        context: Context,
        idName: String,
        bitmap: Bitmap
    ) {
        val id = findId(context, idName)
        if (id != 0) setImageViewBitmap(id, bitmap)
    }

    private fun cleanDbString(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed.isEmpty() || trimmed == "---") "" else trimmed
    }

    private fun cleanFestivalText(raw: String?): String {
        if (raw.isNullOrBlank() || raw.trim() == "---") return ""
        return raw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "---" }
            .joinToString(", ")
    }

    private fun joinNonBlankParts(parts: List<String?>, separator: String = ", "): String {
        return parts
            .map { cleanDbString(it) }
            .filter { it.isNotEmpty() }
            .joinToString(separator)
    }

    private fun compactTimingRange(raw: String): String {
        return raw
            .replace(Regex("\\s*-\\s*"), "-")
            .replace(Regex("\\s*,\\s*"), ",")
            .trim()
    }

    // -------------------------------------------------------------
    // WIDGET COLOURS
    // -------------------------------------------------------------

    data class WidgetColorPalette(
        val isLightWidget: Boolean,
        val primaryText: Int,
        val secondaryText: Int,
        val accentColor: Int
    )

    private fun resolveWidgetColors(
        themeConfig: ThemeManager.ThemeConfig
    ): WidgetColorPalette {
        val isLightCanvas =
            themeConfig.preset == ThemeManager.Preset.PORCELAIN_BLUE ||
            themeConfig.preset == ThemeManager.Preset.PORCELAIN_RED ||
            themeConfig.preset == ThemeManager.Preset.MIDNIGHT_GOLD

        return if (isLightCanvas) {
            WidgetColorPalette(
                isLightWidget = true,
                primaryText = themeConfig.accentColor,
                secondaryText = Color.parseColor("#424242"),
                accentColor = themeConfig.accentColor
            )
        } else {
            WidgetColorPalette(
                isLightWidget = false,
                primaryText = Color.WHITE,
                secondaryText = Color.parseColor("#E0E0E0"),
                accentColor = themeConfig.accentColor
            )
        }
    }

    private fun resolveHybridThemeColor(colors: WidgetColorPalette): Int {
        return if (colors.isLightWidget) colors.primaryText else TEAL_NEON
    }

    // -------------------------------------------------------------
    // BACKGROUND BITMAP
    // -------------------------------------------------------------

    @JvmOverloads
    fun createWidgetBackgroundBitmap(
        context: Context,
        widthPx: Int,
        heightPx: Int,
        themeConfig: ThemeManager.ThemeConfig =
            ThemeManager.getActiveTheme(context)
    ): Bitmap {
        val w = widthPx.coerceAtLeast(10)
        val h = heightPx.coerceAtLeast(10)

        val bitmap = Bitmap.createBitmap(
            w,
            h,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)

        val strokeWidth = 3.5f
        val inset = (strokeWidth / 2f + 1f).coerceAtLeast(4f)
        val cornerRadius = minOf(32f, minOf(w, h) * 0.2f)

        val rect = RectF(
            inset,
            inset,
            w - inset,
            h - inset
        )

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = themeConfig.resolvedBackgroundColor
            style = Paint.Style.FILL
        }

        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, bgPaint)

        if (themeConfig.isBorderEnabled) {
            val borderAlpha = (
                (themeConfig.opacityPercent / 100f)
                    .coerceAtLeast(0.4f) * 255f
                ).toInt().coerceIn(0, 255)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = themeConfig.accentColor
                alpha = borderAlpha
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth
            }

            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)
        }

        return bitmap
    }

    // -------------------------------------------------------------
    // AMOLED NEON PILL
    // -------------------------------------------------------------

    private fun createAmoledPillBitmap(
        widthPx: Int,
        heightPx: Int,
        fillColor: Int = Color.TRANSPARENT
    ): Bitmap {
        val w = widthPx.coerceAtLeast(10)
        val h = heightPx.coerceAtLeast(10)

        val bitmap = Bitmap.createBitmap(
            w,
            h,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)

        val strokeWidth = 2f
        val inset = 4f
        val cornerRadius = minOf(24f, minOf(w, h) * 0.25f)

        val rect = RectF(
            inset,
            inset,
            w - inset,
            h - inset
        )

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4439FF14")
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }

        if (Color.alpha(fillColor) > 0) {
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fill)
        }

        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, stroke)

        return bitmap
    }

    // -------------------------------------------------------------
    // DIAL & HAND FITTING HELPERS
    // -------------------------------------------------------------

    private fun createScaledDrawableBitmap(
        context: Context,
        drawableResId: Int,
        targetPx: Int,
        tintColor: Int? = null,
        tintMode: PorterDuff.Mode = PorterDuff.Mode.SRC_IN,
        backgroundColor: Int = Color.TRANSPARENT
    ): Bitmap? {
        val drawable = ContextCompat.getDrawable(
            context,
            drawableResId
        )?.mutate() ?: return null

        if (tintColor != null) {
            DrawableCompat.setTint(drawable, tintColor)
            DrawableCompat.setTintMode(drawable, tintMode)
        }

        val clampedTarget = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            targetPx.coerceAtMost(PRE_S_MAX_DIAL_PX)
        } else {
            targetPx
        }
        val size = clampedTarget.coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(
            size,
            size,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)

        if (Color.alpha(backgroundColor) > 0) {
            canvas.drawColor(backgroundColor)
        }

        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)

        return bitmap
    }

    private fun drawHandsOntoBitmap(
        dialBitmap: Bitmap,
        cal: Calendar,
        handColor: Int,
        secondHandColor: Int = 0xFFFF2D2D.toInt(),
        drawSecond: Boolean = false
    ): Bitmap {
        val out = dialBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val cx = out.width / 2f
        val cy = out.height / 2f
        val radius = minOf(cx, cy)

        val hour = cal.get(Calendar.HOUR) % 12
        val minute = cal.get(Calendar.MINUTE)
        val second = cal.get(Calendar.SECOND)

        val hourDeg = (hour + minute / 60f) * 30f
        val minuteDeg = (minute + second / 60f) * 6f
        val secondDeg = second * 6f

        fun drawNeedle(angleDeg: Float, lengthFrac: Float, strokePx: Float, color: Int) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                strokeWidth = strokePx
                strokeCap = Paint.Cap.ROUND
            }
            val rad = Math.toRadians((angleDeg - 90f).toDouble())
            val x2 = cx + (Math.cos(rad) * radius * lengthFrac).toFloat()
            val y2 = cy + (Math.sin(rad) * radius * lengthFrac).toFloat()
            canvas.drawLine(cx, cy, x2, y2, paint)
        }

        drawNeedle(hourDeg, 0.50f, radius * 0.065f, handColor)
        drawNeedle(minuteDeg, 0.72f, radius * 0.045f, handColor)
        if (drawSecond) {
            drawNeedle(secondDeg, 0.80f, radius * 0.02f, secondHandColor)
        }

        val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = handColor }
        canvas.drawCircle(cx, cy, radius * 0.055f, capPaint)
        return out
    }

    private fun buildWidgetHandIcon(
        context: Context,
        drawableResId: Int,
        tintColor: Int?,
        canvasSizePx: Int,
        handInsetFraction: Float = 0.70f
    ): Icon? {
        val drawable =
            ContextCompat.getDrawable(context, drawableResId)
                ?.mutate() ?: return null

        if (tintColor != null) {
            DrawableCompat.setTint(drawable, tintColor)
            DrawableCompat.setTintMode(
                drawable,
                PorterDuff.Mode.SRC_IN
            )
        }

        val size = canvasSizePx.coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(
            size,
            size,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)

        val originalWidth = drawable.intrinsicWidth
            .takeIf { it > 0 } ?: size

        val originalHeight = drawable.intrinsicHeight
            .takeIf { it > 0 } ?: size

        val fittedBoxPx = (size * handInsetFraction).coerceAtLeast(1f)
        val scale = minOf(
            fittedBoxPx / originalWidth,
            fittedBoxPx / originalHeight
        )

        val renderedWidth = (originalWidth * scale).toInt()
        val renderedHeight = (originalHeight * scale).toInt()

        val left = (size - renderedWidth) / 2
        val top = (size - renderedHeight) / 2

        drawable.setBounds(
            left,
            top,
            left + renderedWidth,
            top + renderedHeight
        )

        drawable.draw(canvas)

        return Icon.createWithBitmap(bitmap)
    }

    private fun resolveDynamicHandCanvasPx(
        context: Context,
        clockBoxW: Int,
        clockBoxH: Int,
        dialFraction: Float
    ): Int {
        val density = context.resources.displayMetrics.density
        val minBoxPx = minOf(clockBoxW, clockBoxH).coerceAtLeast(1)
        val scaledBoxPx = minBoxPx * density
        return (scaledBoxPx * dialFraction).toInt().coerceAtLeast(1)
    }

    private fun applyHandsToAnalogView(
        context: Context,
        views: RemoteViews,
        analogId: Int,
        showSecondHand: Boolean,
        handTintColor: Int,
        secondHandTintColor: Int,
        canvasSizePx: Int,
        handInsetFraction: Float = 0.80f
    ) {
        if (analogId == 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

        try {
            val hourIcon = buildWidgetHandIcon(
                context = context,
                drawableResId = COMMON_HOUR_HAND_RES,
                tintColor = handTintColor,
                canvasSizePx = canvasSizePx,
                handInsetFraction = handInsetFraction
            )
            val minuteIcon = buildWidgetHandIcon(
                context = context,
                drawableResId = COMMON_MINUTE_HAND_RES,
                tintColor = handTintColor,
                canvasSizePx = canvasSizePx,
                handInsetFraction = handInsetFraction
            )
            val secondIcon = if (showSecondHand) {
                buildWidgetHandIcon(
                    context = context,
                    drawableResId = COMMON_SECOND_HAND_RES,
                    tintColor = secondHandTintColor,
                    canvasSizePx = canvasSizePx,
                    handInsetFraction = handInsetFraction
                )
            } else {
                null
            }

            views.setIcon(analogId, "setHourHand", hourIcon)
            views.setIcon(analogId, "setMinuteHand", minuteIcon)
            views.setIcon(analogId, "setSecondHand", secondIcon)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to apply hands to AnalogClock", e)
        }
    }

    // -------------------------------------------------------------
    // 4x4 HYBRID DIAL OVERLAY (6 ITEMS: 4 NAMES + 2 TIMINGS)
    // -------------------------------------------------------------

    private data class DialHoraiGowriOverlayData(
        val liveGowriName: String,
        val liveGowriColor: Int,
        val liveHoraiName: String,
        val liveHoraiColor: Int,
        val lowerLeftTime: String,
        val lowerLeftNextName: String,
        val lowerRightNextName: String,
        val lowerRightTime: String
    )

    private fun drawCurvedArcItem(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        radius: Float,
        centerAngleDeg: Float,
        sweepDeg: Float,
        verticalCenterOffset: Float,
        paint: Paint,
        rotate180: Boolean = false
    ) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return

        val arcPath = Path()
        val oval = RectF(
            cx - radius,
            cy - radius,
            cx + radius,
            cy + radius
        )

        val prevAlign = paint.textAlign
        val vOffset = -verticalCenterOffset

        if (!rotate180) {
            val startDeg = centerAngleDeg - (sweepDeg / 2f)
            arcPath.addArc(oval, startDeg, sweepDeg)
            paint.textAlign = Paint.Align.CENTER
            canvas.drawTextOnPath(cleaned, arcPath, 0f, vOffset, paint)
        } else {
            val startDeg = centerAngleDeg + (sweepDeg / 2f)
            arcPath.addArc(oval, startDeg, -sweepDeg)
            paint.textAlign = Paint.Align.CENTER
            canvas.drawTextOnPath(cleaned, arcPath, 0f, vOffset, paint)
        }

        paint.textAlign = prevAlign
    }

    private fun render4x4HybridDialBitmap(
        baseDialBitmap: Bitmap?,
        fallbackSizePx: Int,
        data: DialHoraiGowriOverlayData,
        ringStrokeColor: Int,
        lowerTextColor: Int = Color.parseColor("#FFD54F"),
        liveTextScale: Float = 1.20f,
        lowerTextScale: Float = 1.10f
    ): Bitmap {
        val rawSize = (baseDialBitmap?.width ?: fallbackSizePx).coerceAtLeast(1)
        val targetSize = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            rawSize.coerceAtMost(PRE_S_MAX_DIAL_PX)
        } else {
            rawSize
        }
        val bitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (baseDialBitmap != null) {
            val srcRect = Rect(0, 0, baseDialBitmap.width, baseDialBitmap.height)
            val dstRect = Rect(0, 0, targetSize, targetSize)
            canvas.drawBitmap(baseDialBitmap, srcRect, dstRect, null)
        }

        val cx = targetSize / 2f
        val cy = targetSize / 2f
        val r = targetSize * 0.44f

        val liveTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = (targetSize * 0.048f * liveTextScale).coerceAtLeast(1f)
        }
        val liveVOffset = (liveTextPaint.descent() + liveTextPaint.ascent()) / 2f
        val upperRadius = r * 0.54f

        liveTextPaint.color = data.liveGowriColor
        drawCurvedArcItem(
            canvas = canvas,
            text = data.liveGowriName.trim().ifEmpty { "---" },
            cx = cx,
            cy = cy,
            radius = upperRadius,
            centerAngleDeg = 220f,
            sweepDeg = 54f,
            verticalCenterOffset = liveVOffset,
            paint = liveTextPaint
        )

        liveTextPaint.color = data.liveHoraiColor
        drawCurvedArcItem(
            canvas = canvas,
            text = data.liveHoraiName.trim().ifEmpty { "---" },
            cx = cx,
            cy = cy,
            radius = upperRadius,
            centerAngleDeg = 324f,
            sweepDeg = 52f,
            verticalCenterOffset = liveVOffset,
            paint = liveTextPaint
        )

        val lowerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lowerTextColor
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = (targetSize * 0.036f * lowerTextScale).coerceAtLeast(1f)
        }
        val lowerVOffset = (lowerTextPaint.descent() + lowerTextPaint.ascent()) / 2f
        val lowerRadius = r * 0.57f

        drawCurvedArcItem(
            canvas = canvas,
            text = data.lowerLeftTime,
            cx = cx,
            cy = cy,
            radius = lowerRadius,
            centerAngleDeg = 150f,
            sweepDeg = 30f,
            verticalCenterOffset = lowerVOffset,
            paint = lowerTextPaint,
            rotate180 = true
        )
        drawCurvedArcItem(
            canvas = canvas,
            text = data.lowerLeftNextName,
            cx = cx,
            cy = cy,
            radius = lowerRadius,
            centerAngleDeg = 114f,
            sweepDeg = 38f,
            verticalCenterOffset = lowerVOffset,
            paint = lowerTextPaint,
            rotate180 = true
        )

        drawCurvedArcItem(
            canvas = canvas,
            text = data.lowerRightNextName,
            cx = cx,
            cy = cy,
            radius = lowerRadius,
            centerAngleDeg = 66f,
            sweepDeg = 38f,
            verticalCenterOffset = lowerVOffset,
            paint = lowerTextPaint,
            rotate180 = true
        )
        drawCurvedArcItem(
            canvas = canvas,
            text = data.lowerRightTime,
            cx = cx,
            cy = cy,
            radius = lowerRadius,
            centerAngleDeg = 30f,
            sweepDeg = 30f,
            verticalCenterOffset = lowerVOffset,
            paint = lowerTextPaint,
            rotate180 = true
        )

        return bitmap
    }

    // -------------------------------------------------------------
    // 4x2 WIDGET: CLOCKFACE FITTING + HANDS FITTING
    // -------------------------------------------------------------

    private fun apply4x2ClockFaceAndHands(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int?,
        views: RemoteViews,
        colors: WidgetColorPalette,
        clockBoxW: Int,
        clockBoxH: Int,
        cal: Calendar
    ) {
        val rawClockFace = ThemeManager.getClockFace(context)
        val is24Hr = DateFormat.is24HourFormat(context)
        val amPmVisibility = if (is24Hr) View.GONE else View.VISIBLE

        val density = context.resources.displayMetrics.density
        val minBoxPx4x2 = minOf(clockBoxW, clockBoxH).coerceAtLeast(1)
        val insetFactor4x2 = 0.74f
        val handInset4x2 = 0.84f
        val targetDialPx4x2 = (minBoxPx4x2 * insetFactor4x2).toInt().coerceAtLeast(1)
        val highResDialPx4x2 = (targetDialPx4x2 * 1.5f * density).toInt().coerceAtLeast(1)

        val handCanvasPx4x2 = resolveDynamicHandCanvasPx(
            context = context,
            clockBoxW = clockBoxW,
            clockBoxH = clockBoxH,
            dialFraction = insetFactor4x2
        )

        val analogId = views.findId(context, "analog_clock_view")

        views.safeSetVisibility(context, "analog_clock_view", View.GONE)
        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.GONE)
        views.safeSetVisibility(context, "tc_hybrid_top_digital", View.GONE)
        views.safeSetVisibility(context, "iv_digital_clock_bg", View.GONE)
        views.safeSetVisibility(context, "container_digital_clock", View.GONE)
        views.safeSetVisibility(context, "tv_digital_clock", View.VISIBLE)
        views.safeSetVisibility(context, "tv_digital_clock_ampm", amPmVisibility)

        when (rawClockFace) {
            ThemeManager.CLOCK_DIGITAL_AMOLED_NEON -> {
                views.safeSetVisibility(context, "container_digital_clock", View.VISIBLE)
                views.safeSetVisibility(context, "tv_digital_clock_ampm", amPmVisibility)
                views.safeSetTextColor(context, "tv_digital_clock", NEON_GREEN)
                views.safeSetTextColor(context, "tv_digital_clock_ampm", NEON_GREEN)
            }

            ThemeManager.CLOCK_ANALOG_CLASSIC -> {
                val baseDial = createScaledDrawableBitmap(
                    context = context,
                    drawableResId = R.drawable.classic_clock_dial,
                    targetPx = highResDialPx4x2,
                    tintColor = colors.primaryText
                )

                if (analogId != 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    baseDial?.let {
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", it)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    views.safeSetVisibility(context, "analog_clock_view", View.VISIBLE)
                    applyHandsToAnalogView(
                        context = context,
                        views = views,
                        analogId = analogId,
                        showSecondHand = true,
                        handTintColor = colors.primaryText,
                        secondHandTintColor = 0xFFFF2D2D.toInt(),
                        canvasSizePx = handCanvasPx4x2,
                        handInsetFraction = handInset4x2
                    )
                } else {
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    baseDial?.let {
                        val composited = drawHandsOntoBitmap(it, cal, colors.primaryText)
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", composited)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                }
            }

            ThemeManager.CLOCK_ANALOG_AMOLED_WHITE -> {
                val baseDial = createScaledDrawableBitmap(
                    context = context,
                    drawableResId = R.drawable.clock_face_arabic,
                    targetPx = highResDialPx4x2,
                    tintColor = colors.primaryText
                )

                if (analogId != 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    baseDial?.let {
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", it)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    views.safeSetVisibility(context, "tc_hybrid_top_digital", View.VISIBLE)
                    views.safeSetVisibility(context, "analog_clock_view", View.VISIBLE)
                    applyHandsToAnalogView(
                        context = context,
                        views = views,
                        analogId = analogId,
                        showSecondHand = true,
                        handTintColor = colors.primaryText,
                        secondHandTintColor = 0xFFFF2D2D.toInt(),
                        canvasSizePx = handCanvasPx4x2,
                        handInsetFraction = handInset4x2
                    )
                } else {
                    views.safeSetVisibility(context, "analog_clock_view", View.GONE)
                    views.safeSetVisibility(context, "tc_hybrid_top_digital", View.GONE)
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    baseDial?.let {
                        val composited = drawHandsOntoBitmap(it, cal, colors.primaryText)
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", composited)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                }
            }

            ThemeManager.CLOCK_ANALOG_AMOLED_HYBRID -> {
                val hybridColor = resolveHybridThemeColor(colors)
                if (!ThemeManager.isLiveHoraiGowriEnabled(context)) {
                    val baseDial = createScaledDrawableBitmap(
                        context = context,
                        drawableResId = R.drawable.clock_face_hybrid,
                        targetPx = highResDialPx4x2,
                        tintColor = hybridColor
                    )
                    baseDial?.let { dialBitmap4x2 ->
                        val finalDial = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                            drawHandsOntoBitmap(dialBitmap4x2, cal, hybridColor)
                        } else {
                            dialBitmap4x2
                        }
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", finalDial)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                }

                if (analogId != 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    views.safeSetTextColor(context, "tc_hybrid_top_digital", hybridColor)
                    views.safeSetVisibility(context, "tc_hybrid_top_digital", View.VISIBLE)
                    views.safeSetVisibility(context, "analog_clock_view", View.VISIBLE)
                    applyHandsToAnalogView(
                        context = context,
                        views = views,
                        analogId = analogId,
                        showSecondHand = true,
                        handTintColor = hybridColor,
                        secondHandTintColor = 0xFFFF2D2D.toInt(),
                        canvasSizePx = handCanvasPx4x2,
                        handInsetFraction = handInset4x2
                    )
                } else {
                    views.safeSetVisibility(context, "analog_clock_view", View.GONE)
                    views.safeSetVisibility(context, "tc_hybrid_top_digital", View.GONE)
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                }
            }

            else -> {
                views.safeSetVisibility(context, "container_digital_clock", View.VISIBLE)
                views.safeSetVisibility(context, "tv_digital_clock_ampm", amPmVisibility)
                views.safeSetTextColor(context, "tv_digital_clock", colors.primaryText)
                views.safeSetTextColor(context, "tv_digital_clock_ampm", colors.primaryText)
            }
        }
    }

    // -------------------------------------------------------------
    // 4x4 WIDGET: CLOCKFACE FITTING + HANDS FITTING
    // -------------------------------------------------------------

    private fun apply4x4ClockFaceAndHands(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int?,
        views: RemoteViews,
        colors: WidgetColorPalette,
        clockBoxW: Int,
        clockBoxH: Int,
        cal: Calendar
    ) {
        val rawClockFace = ThemeManager.getClockFace(context)
        val is24Hr = DateFormat.is24HourFormat(context)
        val amPmVisibility = if (is24Hr) View.GONE else View.VISIBLE

        val density = context.resources.displayMetrics.density
        val minBoxPx4x4 = minOf(clockBoxW, clockBoxH).coerceAtLeast(1)
        val insetFactor4x4 = 0.90f
        val handInset4x4 = 0.92f
        val targetDialPx4x4 = (minBoxPx4x4 * insetFactor4x4).toInt().coerceAtLeast(1)
        val highResDialPx4x4 = (targetDialPx4x4 * 1.5f * density).toInt().coerceAtLeast(1)

        val handCanvasPx4x4 = resolveDynamicHandCanvasPx(
            context = context,
            clockBoxW = clockBoxW,
            clockBoxH = clockBoxH,
            dialFraction = insetFactor4x4
        )

        val analogId = views.findId(context, "analog_clock_view")

        views.safeSetVisibility(context, "analog_clock_view", View.GONE)
        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.GONE)
        views.safeSetVisibility(context, "tc_hybrid_top_digital", View.GONE)
        views.safeSetVisibility(context, "iv_digital_clock_bg", View.GONE)
        views.safeSetVisibility(context, "container_digital_clock", View.GONE)
        views.safeSetVisibility(context, "tv_digital_clock", View.VISIBLE)
        views.safeSetVisibility(context, "tv_digital_clock_ampm", amPmVisibility)

        when (rawClockFace) {
            ThemeManager.CLOCK_DIGITAL_AMOLED_NEON -> {
                views.safeSetVisibility(context, "container_digital_clock", View.VISIBLE)
                views.safeSetVisibility(context, "tv_digital_clock_ampm", amPmVisibility)
                views.safeSetTextColor(context, "tv_digital_clock", NEON_GREEN)
                views.safeSetTextColor(context, "tv_digital_clock_ampm", NEON_GREEN)
            }

            ThemeManager.CLOCK_ANALOG_CLASSIC -> {
                val baseDial = createScaledDrawableBitmap(
                    context = context,
                    drawableResId = R.drawable.classic_clock_dial,
                    targetPx = highResDialPx4x4,
                    tintColor = colors.primaryText
                )

                if (analogId != 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    baseDial?.let {
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", it)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    views.safeSetVisibility(context, "analog_clock_view", View.VISIBLE)
                    applyHandsToAnalogView(
                        context = context,
                        views = views,
                        analogId = analogId,
                        showSecondHand = true,
                        handTintColor = colors.primaryText,
                        secondHandTintColor = 0xFFFF2D2D.toInt(),
                        canvasSizePx = handCanvasPx4x4,
                        handInsetFraction = handInset4x4
                    )
                } else {
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    baseDial?.let {
                        val composited = drawHandsOntoBitmap(it, cal, colors.primaryText)
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", composited)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                }
            }

            ThemeManager.CLOCK_ANALOG_AMOLED_WHITE -> {
                val baseDial = createScaledDrawableBitmap(
                    context = context,
                    drawableResId = R.drawable.clock_face_arabic,
                    targetPx = highResDialPx4x4,
                    tintColor = colors.primaryText
                )

                if (analogId != 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    baseDial?.let {
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", it)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    views.safeSetVisibility(context, "tc_hybrid_top_digital", View.GONE)
                    views.safeSetVisibility(context, "analog_clock_view", View.VISIBLE)
                    applyHandsToAnalogView(
                        context = context,
                        views = views,
                        analogId = analogId,
                        showSecondHand = true,
                        handTintColor = colors.primaryText,
                        secondHandTintColor = 0xFFFF2D2D.toInt(),
                        canvasSizePx = handCanvasPx4x4,
                        handInsetFraction = handInset4x4
                    )
                } else {
                    views.safeSetVisibility(context, "analog_clock_view", View.GONE)
                    views.safeSetVisibility(context, "tc_hybrid_top_digital", View.GONE)
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    baseDial?.let {
                        val composited = drawHandsOntoBitmap(it, cal, colors.primaryText)
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", composited)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                }
            }

            ThemeManager.CLOCK_ANALOG_AMOLED_HYBRID -> {
                val hybridColor = resolveHybridThemeColor(colors)
                if (!ThemeManager.isLiveHoraiGowriEnabled(context)) {
                    val baseDial = createScaledDrawableBitmap(
                        context = context,
                        drawableResId = R.drawable.clock_face_hybrid,
                        targetPx = highResDialPx4x4,
                        tintColor = hybridColor
                    )
                    baseDial?.let { dialBitmap4x4 ->
                        val finalDial = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                            drawHandsOntoBitmap(dialBitmap4x4, cal, hybridColor)
                        } else {
                            dialBitmap4x4
                        }
                        views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", finalDial)
                        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
                    }
                }

                if (analogId != 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                    views.safeSetTextColor(context, "tc_hybrid_top_digital", hybridColor)
                    views.safeSetVisibility(context, "tc_hybrid_top_digital", View.VISIBLE)
                    views.safeSetVisibility(context, "analog_clock_view", View.VISIBLE)
                    applyHandsToAnalogView(
                        context = context,
                        views = views,
                        analogId = analogId,
                        showSecondHand = true,
                        handTintColor = hybridColor,
                        secondHandTintColor = 0xFFFF2D2D.toInt(),
                        canvasSizePx = handCanvasPx4x4,
                        handInsetFraction = handInset4x4
                    )
                } else {
                    views.safeSetVisibility(context, "analog_clock_view", View.GONE)
                    views.safeSetVisibility(context, "tc_hybrid_top_digital", View.GONE)
                    views.safeSetVisibility(context, "container_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock", View.GONE)
                    views.safeSetVisibility(context, "tv_digital_clock_ampm", View.GONE)
                }
            }

            else -> {
                views.safeSetVisibility(context, "container_digital_clock", View.VISIBLE)
                views.safeSetVisibility(context, "tv_digital_clock_ampm", amPmVisibility)
                views.safeSetTextColor(context, "tv_digital_clock", colors.primaryText)
                views.safeSetTextColor(context, "tv_digital_clock_ampm", colors.primaryText)
            }
        }
    }

    // -------------------------------------------------------------
    // DIGITAL / FALLBACK CLOCKFACE HELPER (2x1, 4x1, OR NON-ANALOG)
    // -------------------------------------------------------------

    private fun applyClockFaceToViews(
        context: Context,
        views: RemoteViews,
        colors: WidgetColorPalette,
        clockBoxW: Int,
        clockBoxH: Int,
        allowNeonPill: Boolean = true
    ) {
        val is24Hr = DateFormat.is24HourFormat(context)
        val amPmVisibility = if (is24Hr) View.GONE else View.VISIBLE

        val density = context.resources.displayMetrics.density
        val minBoxPx = minOf(clockBoxW, clockBoxH).coerceAtLeast(1)
        val targetDialPx = (minBoxPx * 0.84f * density).toInt().coerceAtLeast(1)

        views.safeSetVisibility(context, "analog_clock_view", View.GONE)
        views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.GONE)
        views.safeSetVisibility(context, "tc_hybrid_top_digital", View.GONE)
        views.safeSetVisibility(context, "iv_digital_clock_bg", View.GONE)
        views.safeSetVisibility(context, "container_digital_clock", View.VISIBLE)
        views.safeSetVisibility(context, "tv_digital_clock", View.VISIBLE)
        views.safeSetVisibility(context, "tv_digital_clock_ampm", amPmVisibility)

        if (ThemeManager.getClockFace(context) == ThemeManager.CLOCK_DIGITAL_AMOLED_NEON) {
            if (allowNeonPill) {
                val pill = createAmoledPillBitmap(targetDialPx, targetDialPx)
                views.safeSetImageBitmap(context, "iv_digital_clock_bg", pill)
                views.safeSetVisibility(context, "iv_digital_clock_bg", View.VISIBLE)
            }
            views.safeSetTextColor(context, "tv_digital_clock", NEON_GREEN)
            views.safeSetTextColor(context, "tv_digital_clock_ampm", NEON_GREEN)
        } else {
            views.safeSetTextColor(context, "tv_digital_clock", colors.primaryText)
            views.safeSetTextColor(context, "tv_digital_clock_ampm", colors.primaryText)
        }
    }

    // -------------------------------------------------------------
    // PAKSHAM CONVERSION
    // -------------------------------------------------------------

    fun convertPakshamName(rawPaksham: String): String {
        val cleaned = cleanDbString(rawPaksham)
        return when {
            cleaned.contains("சுக்ல") ||
                    cleaned.contains("வளர்பிறை") -> "வளர்"

            cleaned.contains("கிருஷ்ண") ||
                    cleaned.contains("தேய்பிறை") -> "தேய்"

            cleaned.isEmpty() -> "---"

            else -> cleaned
        }
    }

    // -------------------------------------------------------------
    // PANCHANG DATA MODEL
    // -------------------------------------------------------------

    data class WidgetPanchangData(
        var tamilYear: String = "பராபவ",
        var tamilMonth: String = "",
        var tamilDate: Int = 0,
        var weekdayTa: String = "",
        var paksham: String = "",
        var thithi: String = "",
        var thithiTime: String = "",
        var nakshatra: String = "",
        var nakshatraTime: String = "",
        var amirthathiYogam: String = "",
        var nithyaYogam: String = "",
        var karnam: String = "",
        var thyajam: String = "",
        var soolam: String = "",
        var parikaram: String = "",
        var nallaNeram: String = "",
        var gowriNallaNeram: String = "",
        var rahuKalam: String = "",
        var emakandam: String = "",
        var kuligai: String = "",
        var sunrise: String = "",
        var sunset: String = "",
        var chandrashtamam: String = "",
        var festival: String = ""
    )

    // -------------------------------------------------------------
    // WEEKDAY FALLBACK FROM REQUESTED DATE
    // -------------------------------------------------------------

    private fun getWeekdayFromDate(queryDate: String): String {
        return try {
            val format = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
            val date = format.parse(queryDate) ?: return ""
            val cal = Calendar.getInstance().apply { time = date }
            when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.SUNDAY -> "ஞாயிறு"
                Calendar.MONDAY -> "திங்கள்"
                Calendar.TUESDAY -> "செவ்வாய்"
                Calendar.WEDNESDAY -> "புதன்"
                Calendar.THURSDAY -> "வியாழன்"
                Calendar.FRIDAY -> "வெள்ளி"
                Calendar.SATURDAY -> "சனி"
                else -> ""
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to calculate weekday", e)
            ""
        }
    }

    // -------------------------------------------------------------
    // LOAD UNIFIED WIDGET DATA USING SHARED HELPER
    // -------------------------------------------------------------

    private fun loadUnifiedWidgetData(
        dbHelper: TamilDatabaseHelper,
        queryDate: String
    ): WidgetPanchangData {
        val result = WidgetPanchangData()

        try {
            val details = dbHelper.getDayDetails(queryDate)
            if (details != null) {
                result.tamilYear = cleanDbString(details.tamilYear).ifEmpty { "பராபவ" }
                result.tamilMonth = cleanDbString(details.tamilMonth)
                result.tamilDate = details.tamilDate
                result.weekdayTa = cleanDbString(details.weekdayTa)
                result.paksham = cleanDbString(details.paksha)
                result.thithi = cleanDbString(details.tithiName)
                result.thithiTime = cleanDbString(details.tithiTime)
                result.nakshatra = cleanDbString(details.nakshatraName)
                result.nakshatraTime = cleanDbString(details.nakshatraTime)
                result.amirthathiYogam = cleanDbString(details.amritadiYoga)
                result.nithyaYogam = cleanDbString(details.yogaName)
                result.karnam = cleanDbString(details.karanaName)
                result.thyajam = cleanDbString(details.tyajyamTime)
                result.soolam = cleanDbString(details.soolam)
                result.parikaram = cleanDbString(details.parikaram)
                result.chandrashtamam = cleanDbString(details.chandrashtamamRasi)
                result.festival = cleanFestivalText(details.festivalsEvents)

                result.nallaNeram = joinNonBlankParts(
                    listOf(details.nallaNeramMorning, details.nallaNeramEvening)
                )
                result.gowriNallaNeram = joinNonBlankParts(
                    listOf(details.gowriMorning, details.gowriNight)
                )
                result.rahuKalam = cleanDbString(details.rahuKaalam)
                result.emakandam = cleanDbString(details.yamagandam)
                result.kuligai = cleanDbString(details.kuligai)
                result.sunrise = cleanDbString(details.sunrise)
                result.sunset = cleanDbString(details.sunset)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Database read via TamilDatabaseHelper failed", e)
        }

        if (result.weekdayTa.isBlank()) {
            result.weekdayTa = getWeekdayFromDate(queryDate)
        }

        return result
    }

    fun loadUnifiedWidgetData(
        context: Context,
        queryDate: String
    ): WidgetPanchangData {
        val dbHelper = TamilDatabaseHelper(context)
        return try {
            loadUnifiedWidgetData(dbHelper, queryDate)
        } finally {
            dbHelper.close()
        }
    }

    // -------------------------------------------------------------
    // HORAI & GOWRI SLOT RESOLUTION (STRICT ACTIVE-SLOT GUARD)
    // -------------------------------------------------------------

    private data class ResolvedLiveSlot(
        val currentTimeLabel: String,
        val currentName: String,
        val currentColor: Int,
        val nextTimeLabel: String,
        val nextName: String
    )

    private fun extractEndTimeLabel(timeRange: String): String {
        val parts = timeRange
            .split("-", "–", "—")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return if (parts.size >= 2) parts.last() else timeRange.trim()
    }

    private fun resolveLiveSlotFromSlots(
        daySlots: List<TamilDatabaseHelper.SolarSlotItem>,
        nightSlots: List<TamilDatabaseHelper.SolarSlotItem>,
        cal: Calendar,
        isDark: Boolean,
        fallbackColor: Int,
        slotKind: String = "SLOT"
    ): ResolvedLiveSlot {
        val allSlots = daySlots + nightSlots
        if (allSlots.isEmpty()) {
            Log.w(TAG, "[$slotKind] No slots available for live resolution")
            return ResolvedLiveSlot("--:--", "---", fallbackColor, "--:--", "---")
        }

        val sortedSlots = allSlots.sortedBy { it.startEpochMins }

        val rawNow = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val riseToday = daySlots.firstOrNull()?.startEpochMins ?: sortedSlots.first().startEpochMins
        val activeMinute = if (rawNow < riseToday) rawNow + 1440 else rawNow

        val matchedIdx = sortedSlots.indexOfFirst { slot ->
            activeMinute >= slot.startEpochMins && activeMinute < slot.endEpochMins
        }

        if (matchedIdx == -1) {
            Log.w(
                TAG,
                "[$slotKind] No active slot found: " +
                    "activeMinute=$activeMinute, " +
                    "firstStart=${sortedSlots.first().startEpochMins}, " +
                    "lastEnd=${sortedSlots.last().endEpochMins}"
            )
            return ResolvedLiveSlot("--:--", "---", fallbackColor, "--:--", "---")
        }

        val currentSlot = sortedSlots[matchedIdx]
        val nextSlot = sortedSlots.getOrNull(matchedIdx + 1) ?: sortedSlots.first()

        val slotColor = if (currentSlot.isAuspicious) {
            if (isDark) SLOT_AUSPICIOUS_DARK else SLOT_AUSPICIOUS_LIGHT
        } else {
            if (isDark) SLOT_CAUTION_DARK else SLOT_CAUTION_LIGHT
        }

        return ResolvedLiveSlot(
            currentTimeLabel = extractEndTimeLabel(currentSlot.timeRange),
            currentName = currentSlot.valueName.trim().ifEmpty { "---" },
            currentColor = slotColor,
            nextTimeLabel = extractEndTimeLabel(nextSlot.timeRange),
            nextName = nextSlot.valueName.trim().ifEmpty { "---" }
        )
    }

    private fun buildSingleRowNextHoraiGowri(
        leftTime: String,
        nextHoraiName: String,
        nextGowriName: String,
        rightTime: String
    ): SpannableString {
        val tLeft = leftTime.trim()
        val hName = nextHoraiName.trim()
        val symbol = "☸️"
        val gName = nextGowriName.trim()
        val tRight = rightTime.trim()

        val sep = "  "
        val leftStart = 0
        val leftEnd = tLeft.length

        val hStart = leftEnd + sep.length
        val hEnd = hStart + hName.length

        val symStart = hEnd + sep.length
        val symEnd = symStart + symbol.length

        val gStart = symEnd + sep.length
        val gEnd = gStart + gName.length

        val rStart = gEnd + sep.length
        val rEnd = rStart + tRight.length

        val fullText = "$tLeft$sep$hName$sep$symbol$sep$gName$sep$tRight"
        val spannable = SpannableString(fullText)

        if (tLeft.isNotEmpty()) {
            spannable.setSpan(
                RelativeSizeSpan(0.85f),
                leftStart,
                leftEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        if (hName.isNotEmpty()) {
            spannable.setSpan(
                RelativeSizeSpan(1.15f),
                hStart,
                hEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        if (gName.isNotEmpty()) {
            spannable.setSpan(
                RelativeSizeSpan(1.15f),
                gStart,
                gEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        if (tRight.isNotEmpty()) {
            spannable.setSpan(
                RelativeSizeSpan(0.85f),
                rStart,
                rEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        return spannable
    }

    private fun applyLiveHoraiGowriToWidget(
        context: Context,
        views: RemoteViews,
        dbHelper: TamilDatabaseHelper,
        todayKey: String,
        tomorrowKey: String,
        resolvedWeekday: String,
        cal: Calendar,
        colors: WidgetColorPalette,
        showDialOverlay: Boolean,
        clockBoxW: Int = 240,
        clockBoxH: Int = 240,
        dialFraction: Float = 0.90f
    ) {
        val liveEnabled = ThemeManager.isLiveHoraiGowriEnabled(context)
        if (!liveEnabled) {
            views.safeSetVisibility(context, "tv_widget_live_horai_time_left", View.GONE)
            views.safeSetVisibility(context, "tv_widget_live_horai_left", View.GONE)
            views.safeSetVisibility(context, "tv_widget_live_gowri_time_right", View.GONE)
            views.safeSetVisibility(context, "tv_widget_live_gowri_right", View.GONE)
            views.safeSetVisibility(context, "tv_widget_horai_gowri_next", View.GONE)
            return
        }

        val horaiSchedule = dbHelper.getDynamicHoraiData(todayKey, tomorrowKey, resolvedWeekday)
        val gowriSchedule = dbHelper.getDynamicGowriData(todayKey, tomorrowKey, resolvedWeekday)
        val isDark = !colors.isLightWidget

        val horaiLive = resolveLiveSlotFromSlots(
            daySlots = horaiSchedule.daySlots,
            nightSlots = horaiSchedule.nightSlots,
            cal = cal,
            isDark = isDark,
            fallbackColor = colors.primaryText,
            slotKind = "HORAI"
        )
        val gowriLive = resolveLiveSlotFromSlots(
            daySlots = gowriSchedule.daySlots,
            nightSlots = gowriSchedule.nightSlots,
            cal = cal,
            isDark = isDark,
            fallbackColor = colors.accentColor,
            slotKind = "GOWRI"
        )

        if (showDialOverlay) {
            views.safeSetVisibility(context, "tv_widget_live_horai_time_left", View.GONE)
            views.safeSetVisibility(context, "tv_widget_live_horai_left", View.GONE)
            views.safeSetVisibility(context, "tv_widget_live_gowri_time_right", View.GONE)
            views.safeSetVisibility(context, "tv_widget_live_gowri_right", View.GONE)
            views.safeSetVisibility(context, "tv_widget_horai_gowri_next", View.GONE)

            val density = context.resources.displayMetrics.density
            val minBoxPx = minOf(clockBoxW, clockBoxH).coerceAtLeast(1)
            val dialTargetPx = (minBoxPx * dialFraction * 1.5f * density).toInt().coerceAtLeast(1)

            val hybridColor = resolveHybridThemeColor(colors)
            val hybridBaseDial = createScaledDrawableBitmap(
                context = context,
                drawableResId = R.drawable.clock_face_hybrid,
                targetPx = dialTargetPx,
                tintColor = hybridColor
            )

            val overlayData = DialHoraiGowriOverlayData(
                liveGowriName = gowriLive.currentName,
                liveGowriColor = gowriLive.currentColor,
                liveHoraiName = horaiLive.currentName,
                liveHoraiColor = horaiLive.currentColor,
                lowerLeftTime = gowriLive.currentTimeLabel,
                lowerLeftNextName = gowriLive.nextName,
                lowerRightNextName = horaiLive.nextName,
                lowerRightTime = horaiLive.currentTimeLabel
            )

            val isCompact4x2Dial = clockBoxW >= 260
            val liveTextScale = if (isCompact4x2Dial) 1.20f else 1.0f
            val lowerTextScale = if (isCompact4x2Dial) 1.10f else 1.0f
            val lowerTextColor = if (colors.isLightWidget) {
                colors.secondaryText
            } else {
                Color.parseColor("#FFD54F")
            }

            val compositedHybridDial = render4x4HybridDialBitmap(
                baseDialBitmap = hybridBaseDial,
                fallbackSizePx = dialTargetPx,
                data = overlayData,
                ringStrokeColor = colors.accentColor,
                lowerTextColor = lowerTextColor,
                liveTextScale = liveTextScale,
                lowerTextScale = lowerTextScale
            )

            val finalDialBitmap = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                drawHandsOntoBitmap(compositedHybridDial, cal, hybridColor)
            } else {
                compositedHybridDial
            }

            views.safeSetImageBitmap(context, "iv_hybrid_dial_bg", finalDialBitmap)
            views.safeSetVisibility(context, "iv_hybrid_dial_bg", View.VISIBLE)
        } else {
            views.safeSetText(context, "tv_widget_live_horai_time_left", horaiLive.currentTimeLabel)
            views.safeSetTextColor(context, "tv_widget_live_horai_time_left", colors.secondaryText)
            views.safeSetVisibility(context, "tv_widget_live_horai_time_left", View.VISIBLE)

            views.safeSetText(context, "tv_widget_live_horai_left", horaiLive.currentName)
            views.safeSetTextColor(context, "tv_widget_live_horai_left", horaiLive.currentColor)
            views.safeSetVisibility(context, "tv_widget_live_horai_left", View.VISIBLE)

            views.safeSetText(context, "tv_widget_live_gowri_time_right", gowriLive.currentTimeLabel)
            views.safeSetTextColor(context, "tv_widget_live_gowri_time_right", colors.secondaryText)
            views.safeSetVisibility(context, "tv_widget_live_gowri_time_right", View.VISIBLE)

            views.safeSetText(context, "tv_widget_live_gowri_right", gowriLive.currentName)
            views.safeSetTextColor(context, "tv_widget_live_gowri_right", gowriLive.currentColor)
            views.safeSetVisibility(context, "tv_widget_live_gowri_right", View.VISIBLE)

            val nextRow = buildSingleRowNextHoraiGowri(
                leftTime = horaiLive.nextTimeLabel,
                nextHoraiName = horaiLive.nextName,
                nextGowriName = gowriLive.nextName,
                rightTime = horaiLive.nextTimeLabel
            )
            views.safeSetText(context, "tv_widget_horai_gowri_next", nextRow)
            views.safeSetTextColor(context, "tv_widget_horai_gowri_next", colors.primaryText)
            views.safeSetVisibility(context, "tv_widget_horai_gowri_next", View.VISIBLE)
        }
    }

    // -------------------------------------------------------------
    // FORMAT 10 SINGLE-ROW OPTIONS FOR 4x4 WIDGET
    // -------------------------------------------------------------

    private fun formatPakshamThithiNakshatra(data: WidgetPanchangData): String {
        val pak = convertPakshamName(data.paksham)
        val thi = data.thithi.ifBlank { "---" }
        val nak = data.nakshatra.ifBlank { "---" }
        return "🌘 $pak  🌙 $thi  ⭐ $nak"
    }

    private fun formatOptionRow(
        optionKey: String,
        data: WidgetPanchangData
    ): String {
        return when (optionKey) {
            ThemeManager.OPT_PAKSHAM_THITHI_NAKSHATRA ->
                formatPakshamThithiNakshatra(data)

            ThemeManager.OPT_NALLA_NERAM ->
                "🌸 ${data.nallaNeram.ifBlank { "---" }}"

            ThemeManager.OPT_GOWRI_NALLA_NERAM ->
                "🪔 ${data.gowriNallaNeram.ifBlank { "---" }}"

            ThemeManager.OPT_AMIRTHATHI_NITHYA_YOGAM -> {
                val amirthathi = data.amirthathiYogam.ifBlank { "---" }
                val nithya = data.nithyaYogam.ifBlank { "---" }
                "⚙️ $amirthathi, 💫 $nithya"
            }

            ThemeManager.OPT_RAHU_YEMAKANDAM -> {
                val rahu = data.rahuKalam.ifBlank { "---" }
                val yema = data.emakandam.ifBlank { "---" }
                "⚠️ $rahu, ⚠️ $yema"
            }

            ThemeManager.OPT_KULIGAI_THYAJAM -> {
                val kul = data.kuligai.ifBlank { "---" }
                val thy = data.thyajam.ifBlank { "---" }
                "⏳ $kul  ⚠️ $thy"
            }

            ThemeManager.OPT_KARNAM_SOOLAM_PARIKARAM -> {
                val kar = data.karnam.ifBlank { "---" }
                val soolamCombined = joinNonBlankParts(
                    listOf(data.soolam, data.parikaram),
                    separator = " / "
                ).ifEmpty { "---" }
                "🧭 $kar, 🚩 $soolamCombined"
            }

            ThemeManager.OPT_SUN_TIMINGS -> {
                val rise = data.sunrise.ifBlank { "--:--" }
                val set = data.sunset.ifBlank { "--:--" }
                "🔆 ↑ $rise - $set ↓"
            }

            ThemeManager.OPT_CHANDRASTAMA -> {
                val chandra = data.chandrashtamam.ifBlank { "இல்லை" }
                "⚠️ சந்திராஷ்டமம் - $chandra"
            }

            ThemeManager.OPT_FESTIVAL -> {
                val fest = data.festival.ifBlank { "சிறப்பு இல்லை" }
                "🎉 $fest"
            }

            else -> formatPakshamThithiNakshatra(data)
        }
    }

    // -------------------------------------------------------------
    // FORMAT COMPACT SYMBOL TEXT FOR 4x2 WIDGET (NO LABELS)
    // -------------------------------------------------------------

    private fun format4x2SymbolText(
        key: String,
        data: WidgetPanchangData
    ): String {
        return when (key) {
            ThemeManager.ELEM_PAKSHAM ->
                "🌘 ${convertPakshamName(data.paksham)}"

            ThemeManager.ELEM_THITHI -> {
                val name = data.thithi.trim()
                if (name.isNotEmpty()) "🌙 $name" else "🌙 —"
            }

            ThemeManager.ELEM_NAKSHATRA -> {
                val name = data.nakshatra.trim()
                if (name.isNotEmpty()) "⭐ $name" else "⭐ —"
            }

            ThemeManager.ELEM_AMIRTHATHI_YOGA -> {
                val yoga = data.amirthathiYogam.trim().ifEmpty { data.nithyaYogam.trim() }
                if (yoga.isNotEmpty()) "⚙️ $yoga" else "⚙️ —"
            }

            ThemeManager.ELEM_NALLA_NERAM -> {
                val compact = compactTimingRange(data.nallaNeram)
                if (compact.isNotEmpty()) "🌸 $compact" else "🌸 —"
            }

            ThemeManager.ELEM_GOWRI_NALLA_NERAM -> {
                val compact = compactTimingRange(data.gowriNallaNeram)
                if (compact.isNotEmpty()) "🪔 $compact" else "🪔 —"
            }

            ThemeManager.ELEM_RAHU_KALAM -> {
                val compact = compactTimingRange(data.rahuKalam)
                if (compact.isNotEmpty()) "⚠️ $compact" else "⚠️ —"
            }

            ThemeManager.ELEM_YEMAKANDAM -> {
                val compact = compactTimingRange(data.emakandam)
                if (compact.isNotEmpty()) "⚠️ $compact" else "⚠️ —"
            }

            ThemeManager.ELEM_KULIGAI -> {
                val compact = compactTimingRange(data.kuligai)
                if (compact.isNotEmpty()) "⏳ $compact" else "⏳ —"
            }

            ThemeManager.ELEM_SUNRISE_SET -> {
                val rise = data.sunrise.trim().ifEmpty { "--:--" }
                val set = data.sunset.trim().ifEmpty { "--:--" }
                "🔆 ↑$rise-$set↓"
            }

            ThemeManager.ELEM_CHANDRASTAMA -> {
                val chandra = data.chandrashtamam.trim().ifEmpty { "இல்லை" }
                "⚠️ $chandra"
            }

            ThemeManager.ELEM_FESTIVAL -> {
                val fest = data.festival.trim().ifEmpty { "சிறப்பு இல்லை" }
                "🎉 $fest"
            }

            else -> "—"
        }
    }

    // -------------------------------------------------------------
    // COMMON WIDGET UPDATE ENGINE (SOLAR-SYNCED)
    // -------------------------------------------------------------

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray?,
        providerClass: Class<out AppWidgetProvider>,
        layoutName: String,
        backgroundWidth: Int,
        backgroundHeight: Int,
        clockWidth: Int,
        clockHeight: Int,
        allowNeonPill: Boolean = true,
        configure: (
            RemoteViews,
            TamilDatabaseHelper,
            SolarDayHelper,
            SolarDayHelper.SolarTamilDateResult,
            WidgetPanchangData,
            Calendar,
            WidgetColorPalette
        ) -> Unit
    ) {
        val layoutId = context.resources.getIdentifier(
            layoutName,
            "layout",
            context.packageName
        )

        if (layoutId == 0) {
            Log.e(TAG, "Widget layout not found: $layoutName")
            return
        }

        val targetIds = if (appWidgetIds != null && appWidgetIds.isNotEmpty()) {
            appWidgetIds
        } else {
            manager.getAppWidgetIds(ComponentName(context, providerClass))
        }

        if (targetIds.isEmpty()) {
            return
        }

        try {
            val views = RemoteViews(context.packageName, layoutId)
            val cal = Calendar.getInstance()
            val themeConfig = ThemeManager.getActiveTheme(context)
            val colors = resolveWidgetColors(themeConfig)
            val primaryWidgetId = targetIds.firstOrNull()

            val background = createWidgetBackgroundBitmap(
                context,
                backgroundWidth,
                backgroundHeight,
                themeConfig
            )
            views.safeSetImageBitmap(context, "widget_bg_image", background)

            when (layoutName) {
                "widget_layout_4x2" -> {
                    apply4x2ClockFaceAndHands(
                        context = context,
                        manager = manager,
                        widgetId = primaryWidgetId,
                        views = views,
                        colors = colors,
                        clockBoxW = clockWidth,
                        clockBoxH = clockHeight,
                        cal = cal
                    )
                }
                "widget_layout_4x4" -> {
                    apply4x4ClockFaceAndHands(
                        context = context,
                        manager = manager,
                        widgetId = primaryWidgetId,
                        views = views,
                        colors = colors,
                        clockBoxW = clockWidth,
                        clockBoxH = clockHeight,
                        cal = cal
                    )
                }
                else -> {
                    applyClockFaceToViews(
                        context = context,
                        views = views,
                        colors = colors,
                        clockBoxW = clockWidth,
                        clockBoxH = clockHeight,
                        allowNeonPill = allowNeonPill
                    )
                }
            }

            val rootId = views.findId(context, "widget_root")
            if (rootId != 0) {
                views.setOnClickPendingIntent(rootId, getPendingIntent(context))
            }

            val dbHelper = TamilDatabaseHelper(context)
            val solarHelper = SolarDayHelper(context)
            try {
                val solarDate = solarHelper.resolveTamilDate(dbHelper, cal)
                val data = loadUnifiedWidgetData(dbHelper, solarDate.effectiveGregorianDate)
                configure(views, dbHelper, solarHelper, solarDate, data, cal, colors)
            } finally {
                dbHelper.close()
            }

            manager.updateAppWidget(targetIds, views)
        } catch (e: Exception) {
            Log.e(TAG, "Failed updating widget layout=$layoutName", e)
        }
    }

    private fun formatTamilMonthDay(
        solarDate: SolarDayHelper.SolarTamilDateResult,
        data: WidgetPanchangData
    ): String {
        val month = solarDate.tamilMonth.ifBlank { data.tamilMonth.ifBlank { "---" } }
        val day = when {
            solarDate.tamilDate > 0 -> solarDate.tamilDate.toString()
            data.tamilDate > 0 -> data.tamilDate.toString()
            else -> "---"
        }
        return "$month $day"
    }

    private fun resolveTamilWeekday(
        solarDate: SolarDayHelper.SolarTamilDateResult,
        data: WidgetPanchangData,
        fallbackDate: String? = null
    ): String {
        val direct = solarDate.weekdayTa.ifBlank { data.weekdayTa }
        if (direct.isNotBlank()) return direct
        if (!fallbackDate.isNullOrBlank()) {
            val calculated = getWeekdayFromDate(fallbackDate)
            if (calculated.isNotBlank()) return calculated
        }
        return "---"
    }

    // -------------------------------------------------------------
    // 2x1 CAPSULE (DIGITAL ONLY)
    // -------------------------------------------------------------

    @JvmOverloads
    fun update2x1(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray? = null
    ) {
        updateWidget(
            context = context,
            manager = manager,
            appWidgetIds = appWidgetIds,
            providerClass = WidgetProvider2x1::class.java,
            layoutName = "widget_layout_2x1",
            backgroundWidth = 320,
            backgroundHeight = 160,
            clockWidth = 145,
            clockHeight = 145,
            allowNeonPill = true
        ) { views, _, _, solarDate, data, cal, colors ->
            val dateFormat = ThemeManager.getWidgetDateFormat(context)
            views.safeSetText(context, "tv_widget_greg_date", ThemeManager.formatDateByPattern(cal, dateFormat))
            views.safeSetTextColor(context, "tv_widget_greg_date", colors.primaryText)

            views.safeSetText(context, "tv_widget_tamil_month_day", formatTamilMonthDay(solarDate, data))
            views.safeSetTextColor(context, "tv_widget_tamil_month_day", colors.accentColor)
        }
    }

    // -------------------------------------------------------------
    // 4x1 RIBBON (DIGITAL ONLY)
    // -------------------------------------------------------------

    @JvmOverloads
    fun update4x1(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray? = null
    ) {
        updateWidget(
            context = context,
            manager = manager,
            appWidgetIds = appWidgetIds,
            providerClass = WidgetProvider4x1::class.java,
            layoutName = "widget_layout_4x1",
            backgroundWidth = 580,
            backgroundHeight = 140,
            clockWidth = 130,
            clockHeight = 130,
            allowNeonPill = true
        ) { views, _, _, solarDate, data, cal, colors ->
            val dateFormat = ThemeManager.getWidgetDateFormat(context)
            views.safeSetText(context, "tv_widget_greg_date", ThemeManager.formatDateByPattern(cal, dateFormat))
            views.safeSetTextColor(context, "tv_widget_greg_date", colors.primaryText)

            views.safeSetText(context, "tv_widget_weekday", resolveTamilWeekday(solarDate, data))
            views.safeSetTextColor(context, "tv_widget_weekday", colors.accentColor)

            views.safeSetText(context, "tv_widget_tamil_date", formatTamilMonthDay(solarDate, data))
            views.safeSetTextColor(context, "tv_widget_tamil_date", colors.accentColor)

            val paksham = convertPakshamName(data.paksham)
            val thithi = data.thithi.ifBlank { "---" }
            views.safeSetText(context, "tv_widget_paksham_thithi", "$paksham • $thithi")
            views.safeSetTextColor(context, "tv_widget_paksham_thithi", colors.secondaryText)
        }
    }

    // -------------------------------------------------------------
    // 4x2 PANORAMIC (SYMBOL-BASED ELEMENTS, NO LABELS)
    // -------------------------------------------------------------

    @JvmOverloads
    fun update4x2(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray? = null
    ) {
        updateWidget(
            context = context,
            manager = manager,
            appWidgetIds = appWidgetIds,
            providerClass = WidgetProvider4x2::class.java,
            layoutName = "widget_layout_4x2",
            backgroundWidth = 580,
            backgroundHeight = 280,
            clockWidth = 260,
            clockHeight = 260,
            allowNeonPill = false
        ) { views, dbHelper, _, solarDate, data, cal, colors ->
            val sdfDb = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
            val todayKey = solarDate.effectiveGregorianDate.ifBlank { sdfDb.format(cal.time) }
            val tomorrowCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
            val tomorrowKey = sdfDb.format(tomorrowCal.time)
            val resolvedWeekday = resolveTamilWeekday(solarDate, data, todayKey)

            val isHybridFace = ThemeManager.getClockFace(context) == ThemeManager.CLOCK_ANALOG_AMOLED_HYBRID

            applyLiveHoraiGowriToWidget(
                context = context,
                views = views,
                dbHelper = dbHelper,
                todayKey = todayKey,
                tomorrowKey = tomorrowKey,
                resolvedWeekday = resolvedWeekday,
                cal = cal,
                colors = colors,
                showDialOverlay = isHybridFace,
                clockBoxW = 260,
                clockBoxH = 260,
                dialFraction = 0.74f
            )

            val dateFormat = ThemeManager.getWidgetDateFormat(context)
            views.safeSetText(context, "tv_widget_greg_date", ThemeManager.formatDateByPattern(cal, dateFormat))
            views.safeSetTextColor(context, "tv_widget_greg_date", colors.primaryText)

            views.safeSetText(context, "tv_widget_weekday", resolvedWeekday)
            views.safeSetTextColor(context, "tv_widget_weekday", colors.accentColor)

            views.safeSetText(context, "tv_widget_tamil_date", formatTamilMonthDay(solarDate, data))
            views.safeSetTextColor(context, "tv_widget_tamil_date", colors.accentColor)

            val selectedKeys = ThemeManager.getElements4x2(context).toList()
            val elementKeys = listOf(
                selectedKeys.getOrNull(0) ?: ThemeManager.ELEM_PAKSHAM,
                selectedKeys.getOrNull(1) ?: ThemeManager.ELEM_THITHI,
                selectedKeys.getOrNull(2) ?: ThemeManager.ELEM_NAKSHATRA
            )

            elementKeys.forEachIndexed { index, key ->
                val number = index + 1
                val symbolLine = format4x2SymbolText(key, data)
                views.safeSetVisibility(context, "tv_widget_elem${number}_label", View.GONE)
                views.safeSetText(context, "tv_widget_elem${number}_val", symbolLine)
                views.safeSetTextColor(context, "tv_widget_elem${number}_val", colors.primaryText)
            }
        }
    }

    // -------------------------------------------------------------
    // 4x4 HERITAGE (UPPER 60% FRAME + LOWER 40% FRAME)
    // -------------------------------------------------------------

    @JvmOverloads
    fun update4x4(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray? = null
    ) {
        updateWidget(
            context = context,
            manager = manager,
            appWidgetIds = appWidgetIds,
            providerClass = WidgetProvider4x4::class.java,
            layoutName = "widget_layout_4x4",
            backgroundWidth = 580,
            backgroundHeight = 580,
            clockWidth = 240,
            clockHeight = 240,
            allowNeonPill = false
        ) { views, dbHelper, _, solarDate, data, cal, colors ->

            val sdfDb = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
            val todayKey = solarDate.effectiveGregorianDate.ifBlank { sdfDb.format(cal.time) }
            val tomorrowCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
            val tomorrowKey = sdfDb.format(tomorrowCal.time)
            val resolvedWeekday = resolveTamilWeekday(solarDate, data, todayKey)

            val isHybridFace = ThemeManager.getClockFace(context) == ThemeManager.CLOCK_ANALOG_AMOLED_HYBRID

            applyLiveHoraiGowriToWidget(
                context = context,
                views = views,
                dbHelper = dbHelper,
                todayKey = todayKey,
                tomorrowKey = tomorrowKey,
                resolvedWeekday = resolvedWeekday,
                cal = cal,
                colors = colors,
                showDialOverlay = isHybridFace,
                clockBoxW = 240,
                clockBoxH = 240,
                dialFraction = 0.90f
            )

            val dateFormat = ThemeManager.getWidgetDateFormat(context)
            val gregDateText = ThemeManager.formatDateByPattern(cal, dateFormat)
            val tamilMonthDay = formatTamilMonthDay(solarDate, data)
            val dateRowText = "$gregDateText • $tamilMonthDay • $resolvedWeekday"

            val chosen3 = ThemeManager.getSelectedOptions4x4(context)
                .distinct()
                .take(3)

            val optionLines = chosen3.map { key -> formatOptionRow(key, data) }

            val bottomSequence = listOf(dateRowText) + optionLines
            val totalRows = 4
            val leadingEmptyCount = (totalRows - bottomSequence.size).coerceAtLeast(0)

            val rowViewIds = listOf(
                "tv_widget_row1_fixed",
                "tv_widget_row2_opt1",
                "tv_widget_row3_opt2",
                "tv_widget_row4_opt3"
            )

            rowViewIds.forEachIndexed { rowIdx, viewIdName ->
                val seqIdx = rowIdx - leadingEmptyCount
                if (seqIdx >= 0 && seqIdx < bottomSequence.size) {
                    val textForRow = bottomSequence[seqIdx]
                    val isDateRow = seqIdx == 0
                    views.safeSetVisibility(context, viewIdName, View.VISIBLE)
                    views.safeSetText(context, viewIdName, textForRow)
                    views.safeSetTextColor(
                        context,
                        viewIdName,
                        if (isDateRow) colors.accentColor else colors.primaryText
                    )
                } else {
                    views.safeSetText(context, viewIdName, "")
                    views.safeSetVisibility(context, viewIdName, View.GONE)
                }
            }
        }
    }

    // -------------------------------------------------------------
    // NEXT SLOT / SOLAR TRANSITION ALARM SCHEDULER
    // -------------------------------------------------------------

    fun cancelTransitionAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(getTransitionPendingIntent(context))
    }

    fun scheduleNextTransitionAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = Calendar.getInstance()
        val nowMinsOfDay = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

        val dbHelper = TamilDatabaseHelper(context)
        val solarHelper = SolarDayHelper(context)
        var nextTriggerMillis: Long? = null
        var logWeekday = ""
        var logActiveEpochNow = nowMinsOfDay
        var logNextEpochTarget: Int? = null
        var logTargetMins = -1

        try {
            val solarDate = solarHelper.resolveTamilDate(dbHelper, now)
            val sdfDb = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
            val todayKey = solarDate.effectiveGregorianDate.ifBlank { sdfDb.format(now.time) }
            val tomorrowCal = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
            val tomorrowKey = sdfDb.format(tomorrowCal.time)
            val weekdayTa = resolveTamilWeekday(solarDate, WidgetPanchangData(), todayKey)
            logWeekday = weekdayTa

            val horai = dbHelper.getDynamicHoraiData(todayKey, tomorrowKey, weekdayTa)
            val gowri = dbHelper.getDynamicGowriData(todayKey, tomorrowKey, weekdayTa)

            val candidateEpochMins = (horai.daySlots + horai.nightSlots + gowri.daySlots + gowri.nightSlots)
                .flatMap { listOf(it.startEpochMins, it.endEpochMins) }
                .filter { it > 0 }
                .distinct()

            val riseTodayMins = horai.daySlots.firstOrNull()?.startEpochMins ?: 360
            val activeEpochNow = if (nowMinsOfDay < riseTodayMins) nowMinsOfDay + 1440 else nowMinsOfDay
            logActiveEpochNow = activeEpochNow

            val nextEpochTarget = candidateEpochMins
                .filter { it > activeEpochNow }
                .minOrNull()
            logNextEpochTarget = nextEpochTarget

            val targetMins = nextEpochTarget ?: riseTodayMins
            val normalizedMins = targetMins % 1440
            logTargetMins = normalizedMins

            val targetCal = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, normalizedMins / 60)
                set(Calendar.MINUTE, normalizedMins % 60)
                set(Calendar.SECOND, 1)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now.timeInMillis) {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            nextTriggerMillis = targetCal.timeInMillis
        } catch (e: Exception) {
            Log.w(TAG, "Failed calculating next slot transition alarm", e)
        } finally {
            dbHelper.close()
        }

        val triggerAt = nextTriggerMillis ?: (now.timeInMillis + 30 * 60_000L)
        val istFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.ENGLISH).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        Log.d(
            TAG,
            "Next transition alarm: weekday=$logWeekday, activeEpochNow=$logActiveEpochNow, " +
                "nextEpochTarget=$logNextEpochTarget, targetMins=$logTargetMins, " +
                "triggerAtIST=${istFormat.format(Date(triggerAt))}"
        )

        val pendingIntent = getTransitionPendingIntent(context)
        try {
            alarmManager.cancel(pendingIntent)

            val canExact =
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    alarmManager.canScheduleExactAlarms()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (canExact) {
                    try {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerAt,
                            pendingIntent
                        )
                    } catch (e: SecurityException) {
                        Log.w(
                            TAG,
                            "Exact alarm permission unavailable; using inexact alarm",
                            e
                        )

                        alarmManager.setAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerAt,
                            pendingIntent
                        )
                    }
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                }
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Unable to schedule widget transition alarm",
                e
            )
        }
    }

    // -------------------------------------------------------------
    // UPDATE ALL WIDGETS
    // -------------------------------------------------------------

    fun updateAllWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        update2x1(context, manager)
        update4x1(context, manager)
        update4x2(context, manager)
        update4x4(context, manager)
        scheduleNextTransitionAlarm(context)
    }
}

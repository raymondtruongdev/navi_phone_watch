package dev.gpsmock.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** A small arrow pointing along +x, which the map turns to the direction of a one-way street. */
fun onewayBitmap(density: Float): Bitmap {
    val bitmap = Bitmap.createBitmap((18 * density).toInt(), (10 * density).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(density, density)
    val arrow = Path().apply {
        moveTo(2f, 4f)
        lineTo(10f, 4f)
        lineTo(10f, 1f)
        lineTo(17f, 5f)
        lineTo(10f, 9f)
        lineTo(10f, 6f)
        lineTo(2f, 6f)
        close()
    }
    canvas.drawPath(arrow, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4A5058.toInt() })
    return bitmap
}

/** A location dot, optionally with an arrow pointing north that the map rotates to the heading. */
fun markerBitmap(density: Float, color: Int, arrow: Boolean): Bitmap {
    val size = (48 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(density, density)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    if (arrow) {
        val head = Path().apply {
            moveTo(24f, 1f)
            lineTo(34f, 17f)
            lineTo(24f, 13f)
            lineTo(14f, 17f)
            close()
        }
        paint.color = android.graphics.Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        canvas.drawPath(head, paint)
        paint.color = color
        paint.style = Paint.Style.FILL
        canvas.drawPath(head, paint)
    }
    paint.style = Paint.Style.FILL
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(24f, 24f, 11f, paint)
    paint.color = color
    canvas.drawCircle(24f, 24f, 8f, paint)
    return bitmap
}

/** The pin on a search result. Its tip is at the bottom centre of the image. */
fun pinBitmap(density: Float, number: Int? = null): Bitmap {
    val bitmap = Bitmap.createBitmap((32 * density).toInt(), (42 * density).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(density, density)
    val pin = Path().apply {
        moveTo(16f, 41f)
        cubicTo(12f, 32f, 2f, 25f, 2f, 16f)
        cubicTo(2f, 8f, 8f, 2f, 16f, 2f)
        cubicTo(24f, 2f, 30f, 8f, 30f, 16f)
        cubicTo(30f, 25f, 20f, 32f, 16f, 41f)
        close()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD93025.toInt() }
    canvas.drawPath(pin, paint)
    paint.color = android.graphics.Color.WHITE
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2f
    canvas.drawPath(pin, paint)
    paint.style = Paint.Style.FILL
    canvas.drawCircle(16f, 16f, if (number == null) 5f else 9f, paint)
    // Drawn into the image, so that overlapping pins cover each other's numbers.
    if (number != null) {
        paint.color = 0xFFB3261E.toInt()
        paint.textSize = 12f
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        canvas.drawText("$number", 16f, 20.3f, paint)
    }
    return bitmap
}

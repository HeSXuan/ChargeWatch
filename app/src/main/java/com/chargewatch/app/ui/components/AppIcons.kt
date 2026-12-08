package com.chargewatch.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** 少量自绘图标，避免引入体积很大的 material-icons-extended。 */
object AppIcons {

    val Bolt: ImageVector by lazy {
        ImageVector.Builder(
            name = "Bolt",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(13.2f, 2.2f)
                lineTo(4.6f, 13.6f)
                curveTo(4.3f, 14.1f, 4.6f, 14.7f, 5.2f, 14.7f)
                lineTo(10.3f, 14.7f)
                lineTo(9.0f, 21.5f)
                curveTo(8.9f, 22.1f, 9.7f, 22.4f, 10.1f, 21.9f)
                lineTo(18.9f, 10.4f)
                curveTo(19.2f, 9.9f, 18.9f, 9.3f, 18.3f, 9.3f)
                lineTo(13.1f, 9.3f)
                lineTo(14.4f, 2.7f)
                curveTo(14.5f, 2.1f, 13.6f, 1.8f, 13.2f, 2.2f)
                close()
            }
        }.build()
    }

    val Battery: ImageVector by lazy {
        ImageVector.Builder(
            name = "Battery",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 7.5f)
                lineTo(17f, 7.5f)
                curveTo(17.8f, 7.5f, 18.5f, 8.2f, 18.5f, 9f)
                lineTo(18.5f, 15f)
                curveTo(18.5f, 15.8f, 17.8f, 16.5f, 17f, 16.5f)
                lineTo(4f, 16.5f)
                curveTo(3.2f, 16.5f, 2.5f, 15.8f, 2.5f, 15f)
                lineTo(2.5f, 9f)
                curveTo(2.5f, 8.2f, 3.2f, 7.5f, 4f, 7.5f)
                close()
                moveTo(20.5f, 10f)
                lineTo(21.5f, 10f)
                lineTo(21.5f, 14f)
                lineTo(20.5f, 14f)
                close()
            }
        }.build()
    }

    val Thermometer: ImageVector by lazy {
        ImageVector.Builder(
            name = "Thermometer",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(10f, 14.2f)
                lineTo(10f, 5f)
                curveTo(10f, 3.9f, 10.9f, 3f, 12f, 3f)
                curveTo(13.1f, 3f, 14f, 3.9f, 14f, 5f)
                lineTo(14f, 14.2f)
                curveTo(16.2f, 15.2f, 17.2f, 17.7f, 16.4f, 20f)
                curveTo(15.6f, 22.3f, 13.2f, 23.4f, 10.9f, 22.6f)
                curveTo(8.6f, 21.8f, 7.4f, 19.4f, 8.2f, 17.1f)
                curveTo(8.5f, 16.1f, 9.1f, 15.3f, 10f, 14.7f)
                close()
                moveTo(12f, 16.2f)
                curveTo(10.9f, 16.2f, 10f, 17.1f, 10f, 18.2f)
                curveTo(10f, 19.3f, 10.9f, 20.2f, 12f, 20.2f)
                curveTo(13.1f, 20.2f, 14f, 19.3f, 14f, 18.2f)
                curveTo(14f, 17.1f, 13.1f, 16.2f, 12f, 16.2f)
                close()
            }
        }.build()
    }

    val Chart: ImageVector by lazy {
        ImageVector.Builder(
            name = "Chart",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 4f)
                lineTo(4f, 20f)
                lineTo(20f, 20f)
                moveTo(7f, 15f)
                lineTo(11f, 10.5f)
                lineTo(14f, 13f)
                lineTo(19f, 6.5f)
            }
        }.build()
    }

    val Timer: ImageVector by lazy {
        ImageVector.Builder(
            name = "Timer",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4f)
                curveTo(7.6f, 4f, 4f, 7.6f, 4f, 12f)
                curveTo(4f, 16.4f, 7.6f, 20f, 12f, 20f)
                curveTo(16.4f, 20f, 20f, 16.4f, 20f, 12f)
                curveTo(20f, 7.6f, 16.4f, 4f, 12f, 4f)
                close()
                moveTo(12f, 7.5f)
                lineTo(12f, 12f)
                lineTo(15f, 14f)
                moveTo(9f, 2.5f)
                lineTo(15f, 2.5f)
            }
        }.build()
    }
}

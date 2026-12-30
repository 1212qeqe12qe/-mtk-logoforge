package com.logoforge.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** material-icons-core 里没有的图标，手写路径，避免引入 30 MB 的 extended 图标包。 */
object FiIcons {

    val Folder: ImageVector by lazy {
        ImageVector.Builder(
            name = "Folder",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(10f, 4f)
            horizontalLineTo(4f)
            curveTo(2.9f, 4f, 2.01f, 4.9f, 2.01f, 6f)
            lineTo(2f, 18f)
            curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f)
            horizontalLineTo(20f)
            curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
            verticalLineTo(8f)
            curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f)
            horizontalLineTo(12f)
            lineTo(10f, 4f)
            close()
        }.build()
    }

    val Image: ImageVector by lazy {
        ImageVector.Builder(
            name = "Image",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(21f, 19f)
            verticalLineTo(5f)
            curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f)
            horizontalLineTo(5f)
            curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f)
            verticalLineTo(19f)
            curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f)
            horizontalLineTo(19f)
            curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f)
            close()
            moveTo(8.5f, 13.5f)
            lineTo(11f, 16.51f)
            lineTo(14.5f, 12f)
            lineTo(19f, 18f)
            horizontalLineTo(5f)
            lineTo(8.5f, 13.5f)
            close()
        }.build()
    }

    val Save: ImageVector by lazy {
        ImageVector.Builder(
            name = "Save",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(19f, 9f)
            horizontalLineTo(15f)
            verticalLineTo(3f)
            horizontalLineTo(9f)
            verticalLineTo(9f)
            horizontalLineTo(5f)
            lineTo(12f, 16f)
            lineTo(19f, 9f)
            close()
            moveTo(5f, 18f)
            verticalLineTo(20f)
            horizontalLineTo(19f)
            verticalLineTo(18f)
            horizontalLineTo(5f)
            close()
        }.build()
    }

    val Flame: ImageVector by lazy {
        ImageVector.Builder(
            name = "Flame",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(12f, 2f)
            curveTo(12f, 2f, 15.5f, 6.2f, 15.5f, 9.6f)
            curveTo(15.5f, 11.4f, 17f, 12.3f, 17f, 14.2f)
            curveTo(17f, 17.9f, 14.8f, 21f, 12f, 21f)
            curveTo(9.2f, 21f, 7f, 17.9f, 7f, 14.2f)
            curveTo(7f, 11.6f, 8.8f, 9.3f, 9.4f, 7f)
            curveTo(10.8f, 8.4f, 11.4f, 9.6f, 11.9f, 10.4f)
            curveTo(11.9f, 7.2f, 12f, 4f, 12f, 2f)
            close()
            moveTo(12f, 13f)
            curveTo(12f, 13f, 10.2f, 15f, 10.2f, 17f)
            curveTo(10.2f, 18.7f, 11f, 19.8f, 12f, 19.8f)
            curveTo(13f, 19.8f, 13.8f, 18.7f, 13.8f, 17f)
            curveTo(13.8f, 15f, 12f, 13f, 12f, 13f)
            close()
        }.build()
    }

    val Layers: ImageVector by lazy {
        ImageVector.Builder(
            name = "Layers",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(12f, 2f)
            lineTo(2f, 7.5f)
            lineTo(12f, 13f)
            lineTo(22f, 7.5f)
            lineTo(12f, 2f)
            close()
            moveTo(2f, 12.5f)
            lineTo(12f, 18f)
            lineTo(22f, 12.5f)
            lineTo(19.5f, 11.2f)
            lineTo(12f, 15.3f)
            lineTo(4.5f, 11.2f)
            lineTo(2f, 12.5f)
            close()
            moveTo(2f, 17.5f)
            lineTo(12f, 23f)
            lineTo(22f, 17.5f)
            lineTo(19.5f, 16.2f)
            lineTo(12f, 20.3f)
            lineTo(4.5f, 16.2f)
            lineTo(2f, 17.5f)
            close()
        }.build()
    }
}

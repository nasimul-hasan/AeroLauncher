package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight, zero-bloat Material vector icons so we do NOT need the 15MB
 * `androidx.compose.material:material-icons-extended` dependency!
 * Keeps the AeroLauncher APK under 5MB just like Fossify Launcher and forkyhome-launcher.
 */
object AeroIcons {

    private inline fun buildIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }

    val Tune: ImageVector by lazy {
        buildIcon("Tune") {
            path(fill = SolidColor(Color.White)) {
                moveTo(3f, 17f); verticalLineTo(19f); horizontalLineTo(9f); verticalLineTo(17f); close()
                moveTo(3f, 5f); verticalLineTo(7f); horizontalLineTo(13f); verticalLineTo(5f); close()
                moveTo(13f, 21f); verticalLineTo(19f); horizontalLineTo(21f); verticalLineTo(17f); horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(21f); close()
                moveTo(7f, 9f); verticalLineTo(11f); horizontalLineTo(3f); verticalLineTo(13f); horizontalLineTo(7f); verticalLineTo(15f); horizontalLineTo(9f); verticalLineTo(9f); close()
                moveTo(21f, 13f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(13f); close()
                moveTo(15f, 9f); horizontalLineTo(17f); verticalLineTo(7f); horizontalLineTo(21f); verticalLineTo(5f); horizontalLineTo(17f); verticalLineTo(3f); horizontalLineTo(15f); close()
            }
        }
    }

    val PictureInPictureAlt: ImageVector by lazy {
        buildIcon("PictureInPictureAlt") {
            path(fill = SolidColor(Color.White)) {
                moveTo(19f, 11f); horizontalLineTo(11f); verticalLineTo(17f); horizontalLineTo(19f); verticalLineTo(11f); close()
                moveTo(23f, 19f); verticalLineTo(4.98f); curveTo(23f, 3.88f, 22.1f, 3f, 21f, 3f); horizontalLineTo(3f); curveTo(1.9f, 3f, 1f, 3.88f, 1f, 4.98f); verticalLineTo(19f); curveTo(1f, 20.1f, 1.9f, 21f, 3f, 21f); horizontalLineTo(21f); curveTo(22.1f, 21f, 23f, 20.1f, 23f, 19f); close()
                moveTo(21f, 19.02f); horizontalLineTo(3f); verticalLineTo(4.97f); horizontalLineTo(21f); verticalLineTo(19.02f); close()
            }
        }
    }

    val CreateNewFolder: ImageVector by lazy {
        buildIcon("CreateNewFolder") {
            path(fill = SolidColor(Color.White)) {
                moveTo(20f, 6f); horizontalLineTo(12f); lineTo(10f, 4f); horizontalLineTo(4f); curveTo(2.89f, 4f, 2.01f, 4.89f, 2.01f, 6f); lineTo(2f, 18f); curveTo(2f, 19.11f, 2.89f, 20f, 4f, 20f); horizontalLineTo(20f); curveTo(21.11f, 20f, 22f, 19.11f, 22f, 18f); verticalLineTo(8f); curveTo(22f, 6.89f, 21.11f, 6f, 20f, 6f); close()
                moveTo(19f, 14f); horizontalLineTo(16f); verticalLineTo(17f); horizontalLineTo(14f); verticalLineTo(14f); horizontalLineTo(11f); verticalLineTo(12f); horizontalLineTo(14f); verticalLineTo(9f); horizontalLineTo(16f); verticalLineTo(12f); horizontalLineTo(19f); verticalLineTo(14f); close()
            }
        }
    }

    val PushPin: ImageVector by lazy {
        buildIcon("PushPin") {
            path(fill = SolidColor(Color.White)) {
                moveTo(16f, 9f); verticalLineTo(4f); lineTo(17f, 4f); curveTo(17.55f, 4f, 18f, 3.55f, 18f, 3f); curveTo(18f, 2.45f, 17.55f, 2f, 17f, 2f); horizontalLineTo(7f); curveTo(6.45f, 2f, 6f, 2.45f, 6f, 3f); curveTo(6f, 3.55f, 6.45f, 4f, 7f, 4f); lineTo(8f, 4f); verticalLineTo(9f); curveTo(8f, 10.66f, 6.66f, 12f, 5f, 12f); verticalLineTo(14f); horizontalLineTo(10.97f); verticalLineTo(21f); lineTo(11.97f, 22f); lineTo(12.97f, 21f); verticalLineTo(14f); horizontalLineTo(19f); verticalLineTo(12f); curveTo(17.34f, 12f, 16f, 10.66f, 16f, 9f); close()
            }
        }
    }

    val AddToHomeScreen: ImageVector by lazy {
        buildIcon("AddToHomeScreen") {
            path(fill = SolidColor(Color.White)) {
                moveTo(18f, 1.01f); lineTo(8f, 1f); curveTo(6.9f, 1f, 6f, 1.9f, 6f, 3f); verticalLineTo(6f); horizontalLineTo(8f); verticalLineTo(5f); horizontalLineTo(18f); verticalLineTo(19f); horizontalLineTo(8f); verticalLineTo(18f); horizontalLineTo(6f); verticalLineTo(21f); curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f); horizontalLineTo(18f); curveTo(19.1f, 23f, 20f, 22.1f, 20f, 21f); verticalLineTo(3f); curveTo(20f, 1.9f, 19.1f, 1.01f, 18f, 1.01f); close()
                moveTo(10f, 15f); horizontalLineTo(12f); verticalLineTo(8f); horizontalLineTo(5f); verticalLineTo(10f); horizontalLineTo(8.59f); lineTo(3f, 15.59f); lineTo(4.41f, 17f); lineTo(10f, 11.41f); verticalLineTo(15f); close()
            }
        }
    }

    val DriveFileMove: ImageVector by lazy {
        buildIcon("DriveFileMove") {
            path(fill = SolidColor(Color.White)) {
                moveTo(20f, 6f); horizontalLineTo(12f); lineTo(10f, 4f); horizontalLineTo(4f); curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f); verticalLineTo(18f); curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f); horizontalLineTo(20f); curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f); verticalLineTo(8f); curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f); close()
                moveTo(12f, 17f); verticalLineTo(14f); horizontalLineTo(8f); verticalLineTo(12f); horizontalLineTo(12f); verticalLineTo(9f); lineTo(16f, 13f); lineTo(12f, 17f); close()
            }
        }
    }

    val OpenInFull: ImageVector by lazy {
        buildIcon("OpenInFull") {
            path(fill = SolidColor(Color.White)) {
                moveTo(21f, 11f); verticalLineTo(3f); horizontalLineTo(13f); lineTo(16.29f, 6.29f); lineTo(6.29f, 16.29f); lineTo(3f, 13f); verticalLineTo(21f); horizontalLineTo(11f); lineTo(7.71f, 17.71f); lineTo(17.71f, 7.71f); close()
            }
        }
    }

    val CloseFullscreen: ImageVector by lazy {
        buildIcon("CloseFullscreen") {
            path(fill = SolidColor(Color.White)) {
                moveTo(22f, 3.41f); lineTo(16.71f, 8.7f); lineTo(20f, 12f); horizontalLineTo(12f); verticalLineTo(4f); lineTo(15.3f, 7.29f); lineTo(20.59f, 2f); lineTo(22f, 3.41f); close()
                moveTo(3.41f, 22f); lineTo(8.7f, 16.71f); lineTo(12f, 20f); verticalLineTo(12f); horizontalLineTo(4f); lineTo(7.29f, 15.3f); lineTo(2f, 20.59f); lineTo(3.41f, 22f); close()
            }
        }
    }

    val Apps: ImageVector by lazy {
        buildIcon("Apps") {
            path(fill = SolidColor(Color.White)) {
                moveTo(4f, 8f); horizontalLineTo(8f); verticalLineTo(4f); horizontalLineTo(4f); verticalLineTo(8f); close()
                moveTo(10f, 20f); horizontalLineTo(14f); verticalLineTo(16f); horizontalLineTo(10f); verticalLineTo(20f); close()
                moveTo(4f, 20f); horizontalLineTo(8f); verticalLineTo(16f); horizontalLineTo(4f); verticalLineTo(20f); close()
                moveTo(4f, 14f); horizontalLineTo(8f); verticalLineTo(10f); horizontalLineTo(4f); verticalLineTo(14f); close()
                moveTo(10f, 14f); horizontalLineTo(14f); verticalLineTo(10f); horizontalLineTo(10f); verticalLineTo(14f); close()
                moveTo(16f, 4f); verticalLineTo(8f); horizontalLineTo(20f); verticalLineTo(4f); horizontalLineTo(16f); close()
                moveTo(10f, 8f); horizontalLineTo(14f); verticalLineTo(4f); horizontalLineTo(10f); verticalLineTo(8f); close()
                moveTo(16f, 14f); horizontalLineTo(20f); verticalLineTo(10f); horizontalLineTo(16f); verticalLineTo(14f); close()
                moveTo(16f, 20f); horizontalLineTo(20f); verticalLineTo(16f); horizontalLineTo(16f); verticalLineTo(20f); close()
            }
        }
    }

    val Widgets: ImageVector by lazy {
        buildIcon("Widgets") {
            path(fill = SolidColor(Color.White)) {
                moveTo(13f, 13f); verticalLineTo(21f); horizontalLineTo(21f); verticalLineTo(13f); horizontalLineTo(13f); close()
                moveTo(3f, 21f); horizontalLineTo(11f); verticalLineTo(13f); horizontalLineTo(3f); verticalLineTo(21f); close()
                moveTo(3f, 3f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(3f); horizontalLineTo(3f); close()
                moveTo(16.66f, 1.69f); lineTo(11f, 7.34f); lineTo(16.66f, 13f); lineTo(22.32f, 7.34f); lineTo(16.66f, 1.69f); close()
            }
        }
    }

    val Visibility: ImageVector by lazy {
        buildIcon("Visibility") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 4.5f); curveTo(7f, 4.5f, 2.73f, 7.61f, 1f, 12f); curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f); curveTo(17f, 19.5f, 21.27f, 16.39f, 23f, 12f); curveTo(21.27f, 7.61f, 17f, 4.5f, 12f, 4.5f); close()
                moveTo(12f, 17f); curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f); curveTo(7f, 9.24f, 9.24f, 7f, 12f, 7f); curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f); curveTo(17f, 14.76f, 14.76f, 17f, 12f, 17f); close()
                moveTo(12f, 9f); curveTo(10.34f, 9f, 9f, 10.34f, 9f, 12f); curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f); curveTo(13.66f, 15f, 15f, 13.66f, 15f, 12f); curveTo(15f, 10.34f, 13.66f, 9f, 12f, 9f); close()
            }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        buildIcon("VisibilityOff") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 7f); curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f); curveTo(17f, 12.65f, 16.87f, 13.26f, 16.64f, 13.83f); lineTo(19.56f, 16.75f); curveTo(21.07f, 15.49f, 22.26f, 13.86f, 22.99f, 12f); curveTo(21.26f, 7.61f, 16.99f, 4.5f, 11.99f, 4.5f); curveTo(10.59f, 4.5f, 9.25f, 4.75f, 8.01f, 5.2f); lineTo(10.17f, 7.36f); curveTo(10.74f, 7.13f, 11.35f, 7f, 12f, 7f); close()
                moveTo(2f, 4.27f); lineTo(4.28f, 6.55f); lineTo(4.74f, 7.01f); curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1f, 12f); curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f); curveTo(13.55f, 19.5f, 15.03f, 19.2f, 16.38f, 18.66f); lineTo(16.8f, 19.08f); lineTo(19.73f, 22f); lineTo(21f, 20.73f); lineTo(3.27f, 3f); lineTo(2f, 4.27f); close()
            }
        }
    }

    val Layers: ImageVector by lazy {
        buildIcon("Layers") {
            path(fill = SolidColor(Color.White)) {
                moveTo(11.99f, 18.54f); lineTo(4.62f, 12.81f); lineTo(3f, 14.07f); lineTo(12f, 21.07f); lineTo(21f, 14.07f); lineTo(19.37f, 12.8f); lineTo(11.99f, 18.54f); close()
                moveTo(12f, 16f); lineTo(19.36f, 10.27f); lineTo(21f, 9f); lineTo(12f, 2f); lineTo(3f, 9f); lineTo(4.63f, 10.27f); lineTo(12f, 16f); close()
            }
        }
    }

    val AccessibilityNew: ImageVector by lazy {
        buildIcon("AccessibilityNew") {
            path(fill = SolidColor(Color.White)) {
                moveTo(20.5f, 6f); curveTo(17.89f, 6.7f, 14.83f, 7f, 12f, 7f); curveTo(9.17f, 7f, 6.11f, 6.7f, 3.5f, 6f); lineTo(3f, 8f); curveTo(4.86f, 8.5f, 7f, 8.83f, 9f, 9f); verticalLineTo(22f); horizontalLineTo(11f); verticalLineTo(16f); horizontalLineTo(13f); verticalLineTo(22f); horizontalLineTo(15f); verticalLineTo(9f); curveTo(17f, 8.83f, 19.14f, 8.5f, 21f, 8f); lineTo(20.5f, 6f); close()
                moveTo(12f, 6f); curveTo(13.1f, 6f, 14f, 5.1f, 14f, 4f); curveTo(14f, 2.9f, 13.1f, 2f, 12f, 2f); curveTo(10.9f, 2f, 10f, 2.9f, 10f, 4f); curveTo(10f, 5.1f, 10.9f, 6f, 12f, 6f); close()
            }
        }
    }

    val MyLocation: ImageVector by lazy {
        buildIcon("MyLocation") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 8f); curveTo(9.79f, 8f, 8f, 9.79f, 8f, 12f); curveTo(8f, 14.21f, 9.79f, 16f, 12f, 16f); curveTo(14.21f, 16f, 16f, 14.21f, 16f, 12f); curveTo(16f, 9.79f, 14.21f, 8f, 12f, 8f); close()
                moveTo(20.94f, 11f); curveTo(20.48f, 6.83f, 17.17f, 3.52f, 13f, 3.06f); verticalLineTo(1f); horizontalLineTo(11f); verticalLineTo(3.06f); curveTo(6.83f, 3.52f, 3.52f, 6.83f, 3.06f, 11f); horizontalLineTo(1f); verticalLineTo(13f); horizontalLineTo(3.06f); curveTo(3.52f, 17.17f, 6.83f, 20.48f, 11f, 20.94f); verticalLineTo(23f); horizontalLineTo(13f); verticalLineTo(20.94f); curveTo(17.17f, 20.48f, 20.48f, 17.17f, 20.94f, 13f); horizontalLineTo(23f); verticalLineTo(11f); horizontalLineTo(20.94f); close()
                moveTo(12f, 19f); curveTo(8.13f, 19f, 5f, 15.87f, 5f, 12f); curveTo(5f, 8.13f, 8.13f, 5f, 12f, 5f); curveTo(15.87f, 5f, 19f, 8.13f, 19f, 12f); curveTo(19f, 15.87f, 15.87f, 19f, 12f, 19f); close()
            }
        }
    }

    val RestartAlt: ImageVector by lazy {
        buildIcon("RestartAlt") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 5f); verticalLineTo(2f); lineTo(8f, 6f); lineTo(12f, 10f); verticalLineTo(7f); curveTo(15.31f, 7f, 18f, 9.69f, 18f, 13f); curveTo(18f, 15.97f, 15.84f, 18.43f, 13f, 18.91f); verticalLineTo(20.93f); curveTo(16.95f, 20.44f, 20f, 17.07f, 20f, 13f); curveTo(20f, 8.58f, 16.42f, 5f, 12f, 5f); close()
                moveTo(6f, 13f); curveTo(6f, 11.35f, 6.67f, 9.85f, 7.76f, 8.76f); lineTo(6.34f, 7.34f); curveTo(4.9f, 8.79f, 4f, 10.79f, 4f, 13f); curveTo(4f, 17.07f, 7.06f, 20.44f, 11f, 20.93f); verticalLineTo(18.91f); curveTo(8.17f, 18.43f, 6f, 15.97f, 6f, 13f); close()
            }
        }
    }

    val RadioButtonChecked: ImageVector by lazy {
        buildIcon("RadioButtonChecked") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 7f); curveTo(9.24f, 7f, 7f, 9.24f, 7f, 12f); curveTo(7f, 14.76f, 9.24f, 17f, 12f, 17f); curveTo(14.76f, 17f, 17f, 14.76f, 17f, 12f); curveTo(17f, 9.24f, 14.76f, 7f, 12f, 7f); close()
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f); curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 20f); curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f); curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f); curveTo(16.42f, 4f, 20f, 7.58f, 20f, 12f); curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f); close()
            }
        }
    }

    val RadioButtonUnchecked: ImageVector by lazy {
        buildIcon("RadioButtonUnchecked") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f); curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 20f); curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f); curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f); curveTo(16.42f, 4f, 20f, 7.58f, 20f, 12f); curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f); close()
            }
        }
    }

    val Wallpaper: ImageVector by lazy {
        buildIcon("Wallpaper") {
            path(fill = SolidColor(Color.White)) {
                moveTo(4f, 4f); horizontalLineTo(11f); verticalLineTo(2f); horizontalLineTo(4f); curveTo(2.9f, 2f, 2f, 2.9f, 2f, 4f); verticalLineTo(11f); horizontalLineTo(4f); verticalLineTo(4f); close()
                moveTo(10f, 13f); lineTo(6f, 18f); horizontalLineTo(18f); lineTo(15f, 14f); lineTo(12.97f, 16.71f); lineTo(10f, 13f); close()
                moveTo(17f, 8.5f); curveTo(17f, 7.67f, 16.33f, 7f, 15.5f, 7f); curveTo(14.67f, 7f, 14f, 7.67f, 14f, 8.5f); curveTo(14f, 9.33f, 14.67f, 10f, 15.5f, 10f); curveTo(16.33f, 10f, 17f, 9.33f, 17f, 8.5f); close()
                moveTo(20f, 2f); horizontalLineTo(13f); verticalLineTo(4f); horizontalLineTo(20f); verticalLineTo(11f); horizontalLineTo(22f); verticalLineTo(4f); curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); close()
                moveTo(20f, 20f); horizontalLineTo(13f); verticalLineTo(22f); horizontalLineTo(20f); curveTo(21.1f, 22f, 22f, 21.1f, 22f, 20f); verticalLineTo(13f); horizontalLineTo(20f); verticalLineTo(20f); close()
                moveTo(4f, 13f); horizontalLineTo(2f); verticalLineTo(20f); curveTo(2f, 21.1f, 2.9f, 22f, 4f, 22f); horizontalLineTo(11f); verticalLineTo(20f); horizontalLineTo(4f); verticalLineTo(13f); close()
            }
        }
    }

    val Android: ImageVector by lazy {
        buildIcon("Android") {
            path(fill = SolidColor(Color.White)) {
                moveTo(17.6f, 11.48f); lineTo(19.44f, 8.3f); curveTo(19.56f, 8.09f, 19.48f, 7.82f, 19.27f, 7.7f); curveTo(19.06f, 7.58f, 18.79f, 7.66f, 18.67f, 7.87f); lineTo(16.8f, 11.11f); curveTo(15.4f, 10.48f, 13.78f, 10.12f, 12f, 10.12f); curveTo(10.22f, 10.12f, 8.6f, 10.48f, 7.2f, 11.11f); lineTo(5.33f, 7.87f); curveTo(5.21f, 7.66f, 4.94f, 7.58f, 4.73f, 7.7f); curveTo(4.52f, 7.82f, 4.44f, 8.09f, 4.56f, 8.3f); lineTo(6.4f, 11.48f); curveTo(3.3f, 13.25f, 1.21f, 16.36f, 1f, 20f); horizontalLineTo(23f); curveTo(22.79f, 16.36f, 20.7f, 13.25f, 17.6f, 11.48f); close()
                moveTo(7f, 17.25f); curveTo(6.31f, 17.25f, 5.75f, 16.69f, 5.75f, 16f); curveTo(5.75f, 15.31f, 6.31f, 14.75f, 7f, 14.75f); curveTo(7.69f, 14.75f, 8.25f, 15.31f, 8.25f, 16f); curveTo(8.25f, 16.69f, 7.69f, 17.25f, 7f, 17.25f); close()
                moveTo(17f, 17.25f); curveTo(16.31f, 17.25f, 15.75f, 16.69f, 15.75f, 16f); curveTo(15.75f, 15.31f, 16.31f, 14.75f, 17f, 14.75f); curveTo(17.69f, 14.75f, 18.25f, 15.31f, 18.25f, 16f); curveTo(18.25f, 16.69f, 17.69f, 17.25f, 17f, 17.25f); close()
            }
        }
    }

    val FolderDelete: ImageVector by lazy {
        buildIcon("FolderDelete") {
            path(fill = SolidColor(Color.White)) {
                moveTo(22f, 8f); verticalLineTo(18f); curveTo(22f, 19.1f, 21.1f, 20f, 20f, 20f); horizontalLineTo(4f); curveTo(2.9f, 20f, 2f, 19.1f, 2f, 18f); lineTo(2.01f, 6f); curveTo(2.01f, 4.9f, 2.9f, 4f, 4f, 4f); horizontalLineTo(10f); lineTo(12f, 6f); horizontalLineTo(20f); curveTo(21.1f, 6f, 22f, 6.9f, 22f, 8f); close()
                moveTo(16.5f, 10f); verticalLineTo(9f); horizontalLineTo(14.5f); verticalLineTo(10f); horizontalLineTo(12f); verticalLineTo(11.5f); horizontalLineTo(13f); verticalLineTo(15.5f); curveTo(13f, 16.33f, 13.67f, 17f, 14.5f, 17f); horizontalLineTo(16.5f); curveTo(17.33f, 17f, 18f, 16.33f, 18f, 15.5f); verticalLineTo(11.5f); horizontalLineTo(19f); verticalLineTo(10f); horizontalLineTo(16.5f); close()
                moveTo(16.5f, 15.5f); horizontalLineTo(14.5f); verticalLineTo(11.5f); horizontalLineTo(16.5f); verticalLineTo(15.5f); close()
            }
        }
    }

    val Upload: ImageVector by lazy {
        buildIcon("Upload") {
            path(fill = SolidColor(Color.White)) {
                moveTo(5f, 20f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(5f); verticalLineTo(20f); close()
                moveTo(5f, 10f); horizontalLineTo(9f); verticalLineTo(16f); horizontalLineTo(15f); verticalLineTo(10f); horizontalLineTo(19f); lineTo(12f, 3f); lineTo(5f, 10f); close()
            }
        }
    }

    val Download: ImageVector by lazy {
        buildIcon("Download") {
            path(fill = SolidColor(Color.White)) {
                moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(9f); verticalLineTo(9f); horizontalLineTo(5f); lineTo(12f, 16f); lineTo(19f, 9f); close()
                moveTo(5f, 18f); verticalLineTo(20f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(5f); close()
            }
        }
    }

    val InfoOutlined: ImageVector by lazy {
        buildIcon("InfoOutlined") {
            path(fill = SolidColor(Color.White)) {
                moveTo(11f, 7f); horizontalLineTo(13f); verticalLineTo(9f); horizontalLineTo(11f); close()
                moveTo(11f, 11f); horizontalLineTo(13f); verticalLineTo(17f); horizontalLineTo(11f); close()
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f); curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 20f); curveTo(7.59f, 20f, 4f, 16.41f, 4f, 12f); curveTo(4f, 7.59f, 7.59f, 4f, 12f, 4f); curveTo(16.41f, 4f, 20f, 7.59f, 20f, 12f); curveTo(20f, 16.41f, 16.41f, 20f, 12f, 20f); close()
            }
        }
    }

    val EditSquare: ImageVector by lazy {
        buildIcon("EditSquare") {
            path(fill = SolidColor(Color.White)) {
                moveTo(19f, 19f); horizontalLineTo(5f); verticalLineTo(5f); horizontalLineTo(12f); verticalLineTo(3f); horizontalLineTo(5f); curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f); verticalLineTo(19f); curveTo(3f, 20.1f, 3.89f, 21f, 5f, 21f); horizontalLineTo(19f); curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(12f); horizontalLineTo(19f); verticalLineTo(19f); close()
                moveTo(14f, 3f); verticalLineTo(5f); horizontalLineTo(17.59f); lineTo(9.76f, 12.83f); lineTo(11.17f, 14.24f); lineTo(19f, 6.41f); verticalLineTo(10f); horizontalLineTo(21f); verticalLineTo(3f); horizontalLineTo(14f); close()
            }
        }
    }

    val DragHandle: ImageVector by lazy {
        buildIcon("DragHandle") {
            path(fill = SolidColor(Color.White)) {
                moveTo(20f, 9f); horizontalLineTo(4f); verticalLineTo(11f); horizontalLineTo(20f); verticalLineTo(9f); close()
                moveTo(4f, 15f); horizontalLineTo(20f); verticalLineTo(13f); horizontalLineTo(4f); verticalLineTo(15f); close()
            }
        }
    }
}

package sondy.fasite.bluebridge.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Complete custom 24dp Resonance linear icon set ported 1:1 from Prototype 0.10.0 js/ui.js.
 */
enum class SondyIconName(
    val pathData: String,
    val filled: Boolean = false,
) {
    Back("M19 12H5M11 18l-6-6 6-6"),
    Close("M6 6l12 12M18 6L6 18"),
    Home("M4 10.4 12 4l8 6.4V20a1 1 0 0 1-1 1h-4.6v-6H9.6v6H5a1 1 0 0 1-1-1z"),
    Library("M4 4.8h4.2V20H4zM10.6 4h4.2v16h-4.2zM16.4 5.6l3.4.9-3.8 14-3.3-1z"),
    User("M12 12.2a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.6 20.2c.7-3.6 3.7-5.6 7.4-5.6s6.7 2 7.4 5.6"),
    Plus("M12 5v14M5 12h14"),
    Minus("M5 12h14"),
    Chevron("M9 6l6 6-6 6"),
    ChevronLeft("M15 6l-6 6 6 6"),
    ChevronDown("M6 9l6 6 6-6"),
    Check("M5 12.5l4.6 4.6L19.2 7.6"),
    Search("M11 17.5a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13zM16 16l4 4"),
    Grid("M4 5h6v6H4zM14 5h6v6h-6zM4 15h6v6H4zM14 15h6v6h-6z"),
    ListIcon("M4 6.5h11M4 12h16M4 17.5h8"),
    Upload("M12 4v11M8 8l4-4 4 4M5 16v3.5h14V16"),
    Download("M12 4v11M8 11l4 4 4-4M5 19.5h14"),
    Edit("M4 20h4.2L19.6 8.6a2 2 0 0 0 0-2.8l-1.4-1.4a2 2 0 0 0-2.8 0L4 15.8zM13.6 6.4l4 4"),
    Trash("M5 7h14M9.5 7V4.6h5V7M7 7l1 13h8l1-13M10.2 11v5.4M13.8 11v5.4"),
    Refresh("M19.4 12a7.4 7.4 0 1 1-2.7-5.7M19.6 4v4.4h-4.4"),
    Settings("M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4zM19.2 14.6a1.6 1.6 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.6 1.6 0 0 0-1.8-.3 1.6 1.6 0 0 0-1 1.5v.2a2 2 0 0 1-4 0v-.1a1.6 1.6 0 0 0-1-1.5 1.6 1.6 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.6 1.6 0 0 0 .3-1.8 1.6 1.6 0 0 0-1.5-1H3.9a2 2 0 0 1 0-4h.1a1.6 1.6 0 0 0 1.5-1 1.6 1.6 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.6 1.6 0 0 0 1.8.3h.1a1.6 1.6 0 0 0 1-1.5V3.9a2 2 0 0 1 4 0v.1a1.6 1.6 0 0 0 1 1.5 1.6 1.6 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.6 1.6 0 0 0-.3 1.8v.1a1.6 1.6 0 0 0 1.5 1h.2a2 2 0 0 1 0 4h-.1a1.6 1.6 0 0 0-1.5 1z"),
    Lock("M5.6 10.4h12.8v9.2H5.6zM8.4 10.4V7.8a3.6 3.6 0 1 1 7.2 0v2.6"),
    Alert("M12 4.2 21 19.8H3zM12 9.6v4.4M12 17.2h.01"),
    Info("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v5.2M12 7.8h.01"),
    Mic("M12 3.6a2.6 2.6 0 0 1 2.6 2.6v4.6a2.6 2.6 0 1 1-5.2 0V6.2A2.6 2.6 0 0 1 12 3.6zM5.8 11.4a6.2 6.2 0 0 0 12.4 0M12 17.6v3"),
    Book("M5 5.2A2.2 2.2 0 0 1 7.2 3H20v14.6H7.2A2.2 2.2 0 0 0 5 19.8zM5 19.8V5.2M8.4 7.2h7.2"),
    Users("M9.2 11.4a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.8 19.4c.6-3.2 3.2-5 6.4-5s5.8 1.8 6.4 5M15.6 4.8a3.4 3.4 0 0 1 0 6.4M17.4 14.6c2 .5 3.4 2.1 3.8 4.4"),
    Layers("M12 3.6 3.6 8.2 12 12.8l8.4-4.6zM3.6 12.2 12 16.8l8.4-4.6M3.6 16.2 12 20.8l8.4-4.6"),
    Timer("M12 21a8.2 8.2 0 1 0 0-16.4A8.2 8.2 0 0 0 12 21zM12 8.6v4.2l2.8 2M9.4 2.8h5.2"),
    Speed("M4.2 17.6a8.6 8.6 0 1 1 15.6 0M12 12l3.8-2.8M12 17.6h.01"),
    Queue("M4 6.4h11M4 12h11M4 17.6h6.5M16.4 15.6v5l4-2.5z"),
    FileIcon("M6.4 3.4h7.2L18 7.8v12.8H6.4zM13.6 3.4v4.4H18M9 12h6M9 16h4.5"),
    ImageIcon("M4.4 5h15.2v14H4.4zM4.4 15.4l4.2-4 3.4 3.2 2.8-2.6 4.2 3.8M15.4 8.6h.01"),
    Shield("M12 3.4 19.2 6v6.2c0 4-3 7.2-7.2 8.4-4.2-1.2-7.2-4.4-7.2-8.4V6zM9 11.8l2.2 2.2 4-4.4"),
    Gift("M4 9.6h16V20H4zM4 9.6 5.4 5.4h13.2L20 9.6M12 5.4V20M8.2 5.4a2.1 2.1 0 1 1 3.8-1.8M15.8 5.4a2.1 2.1 0 1 0-3.8-1.8"),
    Model("M7 7h10v10H7zM10 4v3M14 4v3M10 17v3M14 17v3M4 10h3M4 14h3M17 10h3M17 14h3M10.6 13.6l1.4-2 1.4 2z"),
    Sun("M12 16.6a4.6 4.6 0 1 0 0-9.2 4.6 4.6 0 0 0 0 9.2zM12 2.8v2.4M12 18.8v2.4M2.8 12h2.4M18.8 12h2.4M5.5 5.5l1.7 1.7M16.8 16.8l1.7 1.7M5.5 18.5l1.7-1.7M16.8 7.2l1.7-1.7"),
    Moon("M20 13.4A8.2 8.2 0 0 1 10.6 4 8.2 8.2 0 1 0 20 13.4z"),
    System("M4 5h16v11H4zM9 20h6M12 16v4"),
    ArrowRight("M5 12h13.4M13 6.4l5.6 5.6-5.6 5.6"),
    Copy("M8.6 8.4h10v10h-10zM5.4 15.6h-1v-10h10v1"),
    Eye("M12 5.4c5 0 9 6.6 9 6.6s-4 6.6-9 6.6S3 12 3 12s4-6.6 9-6.6zM12 14.6a2.6 2.6 0 1 0 0-5.2 2.6 2.6 0 0 0 0 5.2z"),
    EyeOff("M5 5l14 14M9.4 9.5A8.8 8.8 0 0 1 12 9.2c5 0 9 6.6 9 6.6a15 15 0 0 1-2.6 3.2M6.4 6.8C4.2 8.5 3 10.6 3 12s4 6.6 9 6.6c1.3 0 2.5-.4 3.6-.9"),
    Clock("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7.6V12l3 2"),
    Headphones("M4.4 15.4v-2.6a7.6 7.6 0 0 1 15.2 0v2.6M4.4 14.2h2.2v5.4H5.4a1 1 0 0 1-1-1zM19.6 14.2h-2.2v5.4h1.2a1 1 0 0 0 1-1z"),
    Stop("M6.4 6.4h11.2v11.2H6.4z"),
    Star("M12 3.8l2.4 5 5.4.8-3.9 3.8.9 5.4-4.8-2.5-4.8 2.5.9-5.4L4.2 9.6l5.4-.8z"),
    WifiOff("M3 3l18 18M8.6 8.6A11.5 11.5 0 0 1 20.4 9.4M5 12.2a10 10 0 0 1 2.6-1.5M2.6 15.6a14 14 0 0 1 3.2-2M12 19.4h.01M15.4 12.9a7.7 7.7 0 0 1 3.4 1.9"),
    Volume("M4.4 9.2h3.4l4.4-3.8v13.2l-4.4-3.8H4.4zM16 9a4.2 4.2 0 0 1 0 6M18.4 6.6a7.4 7.4 0 0 1 0 10.8"),
    Play("M8 5.4v13.2L19 12z", filled = true),
    Pause("M8 5h3v14H8zM13 5h3v14h-3z", filled = true),
    Prev("M7.2 5v14M19 5.4v13.2L9.6 12z"),
    Next("M16.8 5v14M5 5.4v13.2L14.4 12z"),
    Rewind("M11.6 5.4A7.4 7.4 0 1 1 5.4 14M11.6 2.6 8.4 5.4l3.2 2.8"),
    Forward("M12.4 5.4A7.4 7.4 0 1 0 18.6 14M12.4 2.6l3.2 2.8-3.2 2.8"),
    Github(
        "M12 .5C5.73.5.5 5.73.5 12c0 5.08 3.29 9.39 7.86 10.91.58.11.79-.25.79-.56v-2.17c-3.2.7-3.87-1.37-3.87-1.37-.53-1.34-1.29-1.7-1.29-1.7-1.05-.72.08-.71.08-.71 1.16.08 1.77 1.19 1.77 1.19 1.03 1.78 2.71 1.27 3.37.97.1-.75.4-1.27.73-1.56-2.55-.29-5.24-1.28-5.24-5.69 0-1.26.45-2.29 1.19-3.1-.12-.29-.52-1.46.11-3.05 0 0 .97-.31 3.18 1.18a11.1 11.1 0 0 1 5.8 0c2.21-1.49 3.18-1.18 3.18-1.18.63 1.59.23 2.76.11 3.05.74.81 1.19 1.84 1.19 3.1 0 4.42-2.7 5.39-5.26 5.68.41.35.78 1.04.78 2.1v3.11c0 .31.21.67.8.56A11.51 11.51 0 0 0 23.5 12C23.5 5.73 18.27.5 12 .5z",
        filled = true,
    ),
    More(""),
    Bell("M6 10a6 6 0 1 1 12 0c0 4 1.6 5.8 2 6.4H4c.4-.6 2-2.4 2-6.4zM9.8 19.6a2.4 2.4 0 0 0 4.4 0"),
    Sliders("M4 7h10M18 7h2M14 5v4M4 12h4M12 12h8M8 10v4M4 17h12M20 17h0M16 15v4"),
    Share("M18 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8.6 13.5l6.8 4M15.4 6.5l-6.8 4"),
}

@Composable
fun SondyIcon(
    name: SondyIconName,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = SondyTheme.colors.ink,
    strokeWidth: Float = 1.65f,
) {
    if (name == SondyIconName.More) {
        Canvas(modifier = modifier.size(size)) {
            val scale = this.size.minDimension / 24f
            val r = 1.5f * scale
            drawCircle(tint, radius = r, center = Offset(5.4f * scale, 12f * scale))
            drawCircle(tint, radius = r, center = Offset(12f * scale, 12f * scale))
            drawCircle(tint, radius = r, center = Offset(18.6f * scale, 12f * scale))
        }
        return
    }

    val vector = remember(name, strokeWidth) {
        ImageVector.Builder(
            name = name.name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            val nodes = PathParser().parsePathString(name.pathData).toNodes()
            if (name.filled) {
                addPath(pathData = nodes, fill = SolidColor(Color.White))
            } else {
                addPath(
                    pathData = nodes,
                    stroke = SolidColor(Color.White),
                    strokeLineWidth = strokeWidth,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(
            imageVector = vector,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size),
        )
        if (name == SondyIconName.Rewind || name == SondyIconName.Forward) {
            Text(
                text = if (name == SondyIconName.Rewind) "15" else "30",
                color = tint,
                fontSize = (size.value * 0.31f).sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = (size.value * 0.34f).sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

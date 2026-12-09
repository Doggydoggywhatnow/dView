package app.dview.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dview.Site
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A loaded logo, and whether it is a full square picture (drawn edge to edge) or a small mark. */
private class Logo(val image: ImageBitmap, val fullBleed: Boolean)

private val LETTER_COLORS = listOf(
    Color(0xFF2D5F8F), Color(0xFF8F2D56), Color(0xFF2D8F6B), Color(0xFF8F6A2D),
    Color(0xFF5B2D8F), Color(0xFF2D7F8F), Color(0xFF8F3A2D), Color(0xFF4A5A6A),
)

/** Background behind logos that are not full square pictures: light, so dark marks stay visible. */
private val LOGO_BACKGROUND = Color(0xFFF4F5F7)

fun tileShape(size: Dp) = RoundedCornerShape(size * 0.27f)

@Composable
private fun rememberLogo(site: Site, iconFile: (String) -> File): Logo? {
    val logo by produceState<Logo?>(initialValue = null, site.id, site.iconStamp) {
        value = if (site.iconStamp == 0L) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(iconFile(site.id).path) }.getOrNull()
                    ?.let { Logo(it.asImageBitmap(), isFullBleed(it)) }
            }
        }
    }
    return logo
}

/** True for opaque, roughly square images (app-style icons) that should fill the whole tile. */
private fun isFullBleed(bitmap: Bitmap): Boolean {
    val ratio = bitmap.width.toFloat() / bitmap.height
    if (ratio !in 0.9f..1.1f) return false
    val w = bitmap.width - 1
    val h = bitmap.height - 1
    val inset = (minOf(w, h) * 0.08f).toInt()
    val points = listOf(inset to inset, w - inset to inset, inset to h - inset, w - inset to h - inset)
    return points.all { (x, y) -> (bitmap.getPixel(x, y) ushr 24) == 0xFF }
}

/** The rounded square for one site: its logo (or first letter), with its name underneath. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SiteTile(
    site: Site,
    size: Dp,
    iconFile: (String) -> File,
    loading: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .width(size + 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                role = Role.Button,
                onClickLabel = "Open",
                onLongClickLabel = "Edit",
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .semantics { contentDescription = site.name }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SiteLogo(site, size, iconFile, loading)
        Spacer(Modifier.height(8.dp))
        Text(
            text = site.name,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
fun SiteLogo(site: Site, size: Dp, iconFile: (String) -> File, loading: Boolean = false) {
    val logo = rememberLogo(site, iconFile)
    val shape = tileShape(size)
    Surface(
        modifier = Modifier.size(size),
        shape = shape,
        shadowElevation = 2.dp,
        color = when {
            logo == null -> LETTER_COLORS[Math.floorMod(site.url.hashCode(), LETTER_COLORS.size)]
            else -> LOGO_BACKGROUND
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                logo == null -> Text(
                    text = site.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
                    color = Color.White,
                    fontSize = (size.value * 0.42f).sp,
                    fontWeight = FontWeight.SemiBold,
                )
                logo.fullBleed -> Image(
                    bitmap = logo.image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> Image(
                    bitmap = logo.image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(size * 0.18f),
                )
            }
            if (loading) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(size * 0.35f), color = Color.White, strokeWidth = 3.dp)
                }
            }
        }
    }
}

/** The "+" tile shown while fewer than five sites are saved. */
@Composable
fun AddTile(size: Dp, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(size + 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(role = Role.Button, onClickLabel = "Add a website", onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.size(size),
            shape = tileShape(size),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.4f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Add site", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

package com.stremio.mobile.presentation.tv

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stremio.mobile.core.theme.AccentPurple
import com.stremio.mobile.core.theme.MutedText

/**
 * Opens [url] with an ACTION_VIEW intent. Returns false (after showing a Toast) instead of
 * crashing with ActivityNotFoundException when no app can handle it — e.g. on a Fire TV Stick
 * without a browser installed.
 */
fun Context.openUrlSafely(url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    if (findActivityOrNull() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "No app available to open this link", Toast.LENGTH_LONG).show()
        false
    } catch (e: SecurityException) {
        Toast.makeText(this, "Unable to open this link", Toast.LENGTH_LONG).show()
        false
    }
}

internal data class PendingExternalLink(val title: String, val url: String)

/** See [rememberExternalLinkLauncher]. */
@Stable
class ExternalLinkLauncher internal constructor(
    private val context: Context,
    private val isTv: Boolean,
) {
    internal var pending by mutableStateOf<PendingExternalLink?>(null)

    /**
     * Phones/tablets: opens the browser (guarded, Toast on failure).
     * TV: shows the address in a dialog so it can be opened on a phone or computer, since a TV
     * usually has no browser (Silk is not preinstalled on the Fire TV Stick Lite).
     */
    fun open(title: String, url: String) {
        if (isTv) {
            pending = PendingExternalLink(title, url)
        } else {
            context.openUrlSafely(url)
        }
    }

    internal fun openHere(url: String) {
        context.openUrlSafely(url)
    }
}

/**
 * Returns a launcher for external web links. On TV it also hosts the "open this address on
 * another device" dialog, so call it from the composable that owns the link.
 */
@Composable
fun rememberExternalLinkLauncher(): ExternalLinkLauncher {
    val context = LocalContext.current
    val isTv = LocalIsTvDevice.current
    val launcher = remember(context, isTv) { ExternalLinkLauncher(context, isTv) }
    launcher.pending?.let { link ->
        ExternalLinkDialog(
            title = link.title,
            url = link.url,
            onOpenHere = {
                launcher.pending = null
                launcher.openHere(link.url)
            },
            onDismiss = { launcher.pending = null },
        )
    }
    return launcher
}

@Composable
fun ExternalLinkDialog(
    title: String,
    url: String,
    onOpenHere: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Open this address on your phone or computer:",
                    color = MutedText,
                    fontSize = 14.sp,
                )
                // Long URLs (e.g. configured addons) scroll; on TV with Up/Down.
                val urlScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .heightIn(max = 180.dp)
                        .tvDpadScroll(urlScroll)
                        .verticalScroll(urlScroll),
                ) {
                    Text(
                        text = url,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier
                    .tvFocusRing(RoundedCornerShape(999.dp))
                    .tvInitialFocus(),
                onClick = onDismiss,
            ) {
                Text(text = "Close", color = AccentPurple, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                onClick = onOpenHere,
            ) {
                Text(text = "Open on this device", color = MutedText)
            }
        },
        containerColor = Color(0xFF2A2935),
        shape = RoundedCornerShape(20.dp),
    )
}
